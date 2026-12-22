package com.vidly.app.data.repository

import android.content.Context
import android.content.ContentUris
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.vidly.app.data.local.HistoryDao
import com.vidly.app.data.local.HistoryEntity
import com.vidly.app.data.local.VidlyDatabase
import com.vidly.app.util.ThumbnailUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class HistoryRepository(context: Context) {
    private val context = context.applicationContext
    private val dao: HistoryDao = VidlyDatabase.getInstance(context).historyDao()

    fun getAll(): Flow<List<HistoryEntity>> = dao.getAll()

    fun search(query: String): Flow<List<HistoryEntity>> = dao.search(query)

    fun filterByPlatform(platform: String): Flow<List<HistoryEntity>> = dao.filterByPlatform(platform)

    fun searchAndFilter(query: String, platform: String): Flow<List<HistoryEntity>> =
        dao.searchAndFilter(query, platform)

    suspend fun insert(item: HistoryEntity): Long = dao.insert(item)

    suspend fun delete(item: HistoryEntity) = dao.delete(item)

    suspend fun deleteById(id: Long) = dao.deleteById(id)

    suspend fun deleteAll() = dao.deleteAll()

    suspend fun count(): Int = dao.count()

    /**
     * Rebuilds history from Vidly's dedicated public media folders once per
     * app install. MediaStore files survive an uninstall; the Room database
     * does not, so this restores rows without scanning unrelated folders.
     */
    suspend fun restoreExistingMedia() = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(RESTORE_PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(RESTORE_DONE_KEY, false)) return@withContext

        try {
            val knownPaths = dao.getExistingFilePaths().toMutableSet()
            restoreCollection(
                collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                relativePath = "${Environment.DIRECTORY_MOVIES}/Vidly/",
                knownPaths = knownPaths
            )
            restoreCollection(
                collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                relativePath = "${Environment.DIRECTORY_PICTURES}/Vidly/",
                knownPaths = knownPaths
            )
            prefs.edit().putBoolean(RESTORE_DONE_KEY, true).apply()
        } catch (e: SecurityException) {
            Log.w(TAG, "izin untuk memulihkan media Vidly belum tersedia", e)
        } catch (e: Exception) {
            Log.e(TAG, "gagal memulihkan media Vidly", e)
        }
    }

    private suspend fun restoreCollection(
        collection: android.net.Uri,
        relativePath: String,
        knownPaths: MutableSet<String>
    ) {
        val resolver = context.contentResolver
        val isModernStorage = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.MIME_TYPE)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_ADDED)
            if (isModernStorage) add(MediaStore.MediaColumns.RELATIVE_PATH)
            else add(MediaStore.MediaColumns.DATA)
        }.toTypedArray()
        val selection: String
        val selectionArgs: Array<String>
        if (isModernStorage) {
            selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
            selectionArgs = arrayOf("${relativePath.removeSuffix("/")}/%")
        } else {
            val root = Environment.getExternalStoragePublicDirectory(
                if (relativePath.startsWith(Environment.DIRECTORY_PICTURES)) {
                    Environment.DIRECTORY_PICTURES
                } else {
                    Environment.DIRECTORY_MOVIES
                }
            ).absolutePath
            selection = "${MediaStore.MediaColumns.DATA} LIKE ?"
            selectionArgs = arrayOf("$root/Vidly/%")
        }

        val cursor = resolver.query(
            collection,
            projection,
            selection,
            selectionArgs,
            "${MediaStore.MediaColumns.DATE_ADDED} DESC"
        ) ?: throw IllegalStateException("MediaStore tidak dapat membaca folder $relativePath")

        cursor.use {
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val dateColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)

                while (cursor.moveToNext()) {
                    val uri = ContentUris.withAppendedId(collection, cursor.getLong(idColumn))
                    val filePath = uri.toString()
                    if (!knownPaths.add(filePath)) continue

                    val title = cursor.getString(nameColumn) ?: continue
                    val mimeType = cursor.getString(mimeColumn) ?: "application/octet-stream"
                    val isImage = mimeType.startsWith("image/")
                    val thumbnailPath = if (isImage) filePath else ThumbnailUtil.create(context, uri)
                    dao.insert(
                        HistoryEntity(
                            url = filePath,
                            title = title,
                            platform = "Local",
                            filePath = filePath,
                            fileSize = cursor.getLong(sizeColumn),
                            mimeType = mimeType,
                            thumbnailPath = thumbnailPath,
                            downloadedAt = cursor.getLong(dateColumn) * 1000L
                        )
                    )
                }
            }
    }

    companion object {
        private const val TAG = "VidlyHistory"
        private const val RESTORE_PREFS = "vidly_media_restore"
        private const val RESTORE_DONE_KEY = "target_folders_scanned_v1"
    }
}
