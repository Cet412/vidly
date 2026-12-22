package com.vidly.app.data.repository

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.vidly.app.BuildConfig
import com.vidly.app.R
import com.vidly.app.data.api.ApiClient
import com.vidly.app.data.local.HistoryEntity
import com.vidly.app.data.manager.DownloadManager
import com.vidly.app.data.repository.HistoryRepository
import com.vidly.app.notification.NotificationHelper
import com.vidly.app.settings.AppLocale
import com.vidly.app.settings.AppSettings
import com.vidly.app.util.NetworkUtils
import com.vidly.app.util.ThumbnailUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.zip.ZipFile

sealed interface DownloadResult {
    data class Success(val uri: Uri, val bytes: Long) : DownloadResult
    data class Failure(val error: DownloadError) : DownloadResult
}

class DownloadRepository {

    suspend fun downloadVideo(context: Context, url: String): DownloadResult = withContext(Dispatchers.IO) {
        val localizedContext = AppLocale.wrap(context, AppSettings.language(context))
        if (BuildConfig.DEBUG) Log.d(TAG, "mulai download url=$url")
        val notif = NotificationHelper(localizedContext)
        val downloadManager = DownloadManager.getInstance()
        val downloadId = downloadManager.addDownload(url, url)

        if (!NetworkUtils.isOnline(localizedContext)) {
            val message = localizedContext.getString(R.string.error_network)
            notif.showErrorNotification(
                localizedContext.getString(R.string.notification_no_connection),
                localizedContext.getString(R.string.notification_check_connection)
            )
            downloadManager.markFailed(downloadId, message)
            return@withContext DownloadResult.Failure(DownloadError.Network("offline"))
        }

        notif.showProgressNotification(localizedContext.getString(R.string.notification_downloading), 0)

        var lastError: DownloadError = DownloadError.Unknown("unknown")
        var attempt = 0
        val maxAttempts = 3

        while (attempt < maxAttempts) {
            attempt++
            Log.d(TAG, "percobaan $attempt/$maxAttempts")

            val result = try {
                fetch(localizedContext, url, notif, downloadId, downloadManager)
            } catch (e: UnknownHostException) {
                Log.e(TAG, "host tidak ditemukan", e)
                DownloadResult.Failure(DownloadError.Network(e.message ?: "unknown host"))
            } catch (e: SocketTimeoutException) {
                Log.e(TAG, "timeout", e)
                DownloadResult.Failure(DownloadError.Timeout(e.message ?: "timeout"))
            } catch (e: IOException) {
                Log.e(TAG, "io error", e)
                DownloadResult.Failure(DownloadError.Network(e.message ?: "io error"))
            } catch (e: Exception) {
                Log.e(TAG, "unexpected error", e)
                DownloadResult.Failure(DownloadError.Unknown(e.message ?: "unknown"))
            }

            when (result) {
                is DownloadResult.Success -> {
                    notif.cancelNotification()
                    downloadManager.markCompleted(downloadId)
                    return@withContext result
                }
                is DownloadResult.Failure -> {
                    lastError = result.error
                    val shouldRetry = when (result.error) {
                        is DownloadError.Network -> true
                        is DownloadError.Timeout -> true
                        is DownloadError.Backend -> result.error.code in 500..599
                        else -> false
                    }

                    if (shouldRetry && attempt < maxAttempts) {
                        val delayMs = (1000L * (1 shl (attempt - 1))) // 1s, 2s, 4s
                        Log.d(TAG, "retry dalam ${delayMs}ms")
                        delay(delayMs)
                        continue
                    }

                    // Tidak retry — tampilkan error
                    val message = result.error.userMessage(localizedContext)
                    notif.showErrorNotification(localizedContext.getString(R.string.notification_download_failed), message)
                    downloadManager.markFailed(downloadId, message)
                    notif.cancelNotification()
                    return@withContext result
                }
            }
        }

        // Semua percobaan gagal
        val message = lastError.userMessage(localizedContext)
        notif.showErrorNotification(localizedContext.getString(R.string.notification_download_failed), message)
        notif.cancelNotification()
        downloadManager.markFailed(downloadId, message)
        return@withContext DownloadResult.Failure(lastError)
    }

    private suspend fun fetch(context: Context, url: String, notif: NotificationHelper, downloadId: String, downloadManager: DownloadManager): DownloadResult {
        val endpoint = "${BuildConfig.API_BASE_URL.trimEnd('/')}/api/v1/download"
        val payload = JSONObject().put("url", url).toString()
        val request = Request.Builder()
            .url(endpoint)
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()

        Log.d(TAG, "POST $endpoint")
        ApiClient.httpClient.newCall(request).execute().use { response ->
            if (BuildConfig.DEBUG) Log.d(TAG, "response code=${response.code} contentType=${response.header("Content-Type")} length=${response.header("Content-Length")}")

            if (response.code == 429) {
                val retryAfter = response.header("Retry-After")?.toIntOrNull() ?: 3600
                Log.w(TAG, "rate limited, retry after $retryAfter s")
                return DownloadResult.Failure(DownloadError.RateLimited(retryAfter))
            }

            if (!response.isSuccessful) {
                val body = response.body?.string()?.take(300).orEmpty()
                Log.w(TAG, "backend menolak: ${response.code} $body")
                return DownloadResult.Failure(DownloadError.Backend(response.code, body))
            }

            val body = response.body
            if (body == null) {
                Log.e(TAG, "response body null")
                return DownloadResult.Failure(DownloadError.Unknown("Response kosong"))
            }

            val displayName = fileName(response.header("Content-Disposition"))
            val mimeType = guessMimeType(displayName, response.header("Content-Type"))
            val isImage = mimeType.startsWith("image/")
            val contentLength = response.header("Content-Length")?.toLongOrNull() ?: 0L
            Log.d(TAG, "nama file=$displayName size=$contentLength mime=$mimeType isImage=$isImage")
            downloadManager.updateTitle(downloadId, displayName)

            // Photo carousels arrive as one ZIP; unpack each entry into MediaStore.
            if (mimeType == "application/zip" || displayName.endsWith(".zip", ignoreCase = true)) {
                return saveZip(context, body.byteStream(), contentLength, notif, downloadId, downloadManager, url)
            }

            val uri = createMediaStoreEntry(context, displayName, mimeType, isImage)
                ?: return DownloadResult.Failure(DownloadError.Storage("Gagal membuat entri MediaStore"))

            val written = runCatching {
                context.contentResolver.openOutputStream(uri)!!.use { out ->
                    var totalWritten = 0L
                    val buffer = ByteArray(8192)
                    val input = body.byteStream()
                    var bytesRead: Int
                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        out.write(buffer, 0, bytesRead)
                        totalWritten += bytesRead
                        val progressPercent = (totalWritten * 100 / maxOf(contentLength, 1L)).toInt()
                        notif.showProgressNotification(
                            context.getString(R.string.notification_downloading) + " ${displayName.take(30)}",
                            progressPercent
                        )
                        downloadManager.updateProgress(downloadId, totalWritten, contentLength)
                    }
                    totalWritten
                }
            }.getOrElse { e ->
                Log.e(TAG, "gagal menulis ke MediaStore, hapus entri", e)
                context.contentResolver.delete(uri, null, null)
                return DownloadResult.Failure(DownloadError.Storage(e.message ?: "storage error"))
            }

            context.contentResolver.update(
                uri,
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                null,
                null
            )
            Log.d(TAG, "selesai: $written byte -> $uri")
            notif.showCompletionNotification(context.getString(R.string.notification_download_complete), displayName)
            notif.cancelNotification()

            // Foto memakai dirinya sendiri sebagai preview; video butuh frame.
            val thumbnailPath = if (isImage) uri.toString() else ThumbnailUtil.create(context, uri)
            downloadManager.setThumbnail(downloadId, thumbnailPath)

            // Simpan ke history DB
            try {
                HistoryRepository(context).insert(
                    HistoryEntity(
                        url = url,
                        title = displayName,
                        platform = when {
    url.contains("instagram", ignoreCase = true) -> "Instagram"
    url.contains("tiktok", ignoreCase = true) -> "TikTok"
    url.contains("youtube", ignoreCase = true) || url.contains("youtu.be", ignoreCase = true) -> "YouTube"
    else -> "Unknown"
},
                        filePath = uri.toString(),
                        fileSize = written,
                        mimeType = mimeType,
                        thumbnailPath = thumbnailPath
                    )
                )
            } catch (e: Exception) {
                Log.e(TAG, "gagal simpan history", e)
            }

            return DownloadResult.Success(uri, written)
        }
    }

    /**
     * Saves a ZIP of photos: each image entry becomes its own MediaStore item
     * and history row, so the gallery and history both show real photos.
     */
    private suspend fun saveZip(
        context: Context,
        input: InputStream,
        contentLength: Long,
        notif: NotificationHelper,
        downloadId: String,
        downloadManager: DownloadManager,
        url: String
    ): DownloadResult {
        val zipFile = File(context.cacheDir, "vidly_${System.currentTimeMillis()}.zip")
        return try {
            zipFile.outputStream().use { out ->
                copyWithProgress(context, input, out, contentLength, notif, downloadId, downloadManager)
            }

            val historyRepository = HistoryRepository(context)
            var firstUri: Uri? = null
            var savedCount = 0
            var totalBytes = 0L

            val zip = ZipFile(zipFile)
            try {
                val entries = zip.entries().asSequence()
                    .filter { !it.isDirectory }
                    .take(MAX_ZIP_ENTRIES)
                    .toList()

                if (entries.isEmpty()) {
                    return DownloadResult.Failure(DownloadError.Unknown("ZIP kosong"))
                }

                for (entry in entries) {
                    val name = entry.name.substringAfterLast('/')
                    val mime = guessMimeType(name, null)
                    val isImage = mime.startsWith("image/")
                    if (!isImage && !mime.startsWith("video/")) {
                        Log.w(TAG, "lewati entri non-media: ${entry.name}")
                        continue
                    }

                    val display = "Vidly_$name"
                    val uri = createMediaStoreEntry(context, display, mime, isImage) ?: continue
                    val written = try {
                        zip.getInputStream(entry).use { ins ->
                            context.contentResolver.openOutputStream(uri)!!.use { ins.copyTo(it) }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "gagal mengekstrak $name", e)
                        context.contentResolver.delete(uri, null, null)
                        continue
                    }

                    context.contentResolver.update(
                        uri,
                        ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                        null,
                        null
                    )

                    historyRepository.insert(
                        HistoryEntity(
                            url = url,
                            title = display,
                            platform = extractPlatform(url),
                            filePath = uri.toString(),
                            fileSize = written,
                            mimeType = mime,
                            thumbnailPath = if (isImage) uri.toString() else ThumbnailUtil.create(context, uri)
                        )
                    )

                    if (firstUri == null) firstUri = uri
                    savedCount++
                    totalBytes += written
                }
            } finally {
                zip.close()
            }

            val uri = firstUri
            if (uri == null || savedCount == 0) {
                DownloadResult.Failure(DownloadError.Unknown("Tidak ada foto yang bisa disimpan"))
            } else {
                downloadManager.setThumbnail(downloadId, uri.toString())
                notif.showCompletionNotification(
                    context.getString(R.string.notification_download_complete),
                    context.getString(R.string.notification_saved_files, savedCount)
                )
                notif.cancelNotification()
                DownloadResult.Success(uri, totalBytes)
            }
        } catch (e: Exception) {
            Log.e(TAG, "gagal memproses ZIP", e)
            DownloadResult.Failure(DownloadError.Storage(e.message ?: "storage error"))
        } finally {
            zipFile.delete()
        }
    }

    private fun copyWithProgress(
        context: Context,
        input: InputStream,
        out: OutputStream,
        total: Long,
        notif: NotificationHelper,
        downloadId: String,
        downloadManager: DownloadManager
    ): Long {
        var totalWritten = 0L
        input.use { ins ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = ins.read(buffer)
                if (read == -1) break
                out.write(buffer, 0, read)
                totalWritten += read
                val percent = (totalWritten * 100 / maxOf(total, 1L)).toInt().coerceIn(0, 100)
                notif.showProgressNotification(context.getString(R.string.notification_downloading), percent)
                downloadManager.updateProgress(downloadId, totalWritten, total)
            }
        }
        return totalWritten
    }

    private fun createMediaStoreEntry(context: Context, displayName: String, mimeType: String, isImage: Boolean): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val baseDir = if (isImage) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_MOVIES
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$baseDir/Vidly")
            }
        }

        val collection = if (isImage) MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        else MediaStore.Video.Media.EXTERNAL_CONTENT_URI

        val uri = context.contentResolver.insert(collection, values)
        if (uri == null) {
            Log.e(TAG, "insert MediaStore mengembalikan null")
        }
        return uri
    }

    internal fun fileName(contentDisposition: String?): String {
        val fromHeader = contentDisposition
            ?.substringAfter("filename=\"", "")
            ?.substringBefore("\"")
            ?.takeIf { it.isNotBlank() }
        return if (fromHeader != null) "Vidly_$fromHeader" else "Vidly_${System.currentTimeMillis()}.mp4"
    }

    private fun guessMimeType(filename: String, contentType: String?): String {
        val ext = filename.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "mp4" -> "video/mp4"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            else -> contentType?.substringBefore(';')?.trim() ?: "application/octet-stream"
        }
    }

    companion object {
        private const val TAG = "VidlyDownload"
        private const val MAX_ZIP_ENTRIES = 20

        fun extractPlatform(url: String): String = when {
            url.contains("instagram", ignoreCase = true) -> "Instagram"
            url.contains("tiktok", ignoreCase = true) -> "TikTok"
            url.contains("youtube", ignoreCase = true) || url.contains("youtu.be", ignoreCase = true) -> "YouTube"
            else -> "Unknown"
        }
    }
}
