package com.vidly.app.util

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import java.io.File

/** Creates local preview thumbnails for downloaded videos. */
object ThumbnailUtil {
    private const val TAG = "VidlyThumbnail"
    private const val MAX_WIDTH = 480
    private const val JPEG_QUALITY = 80

    /**
     * Writes a JPEG frame of [videoUri] under `filesDir/thumbnails` and returns
     * its absolute path, or null when the video has no readable frame.
     */
    fun create(context: Context, videoUri: Uri): String? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, videoUri)
            val frame = retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0)
                ?: return null
            val scaled = scaleDown(frame)
            val dir = File(context.filesDir, "thumbnails").apply { mkdirs() }
            val file = File(dir, "thumb_${System.currentTimeMillis()}.jpg")
            file.outputStream().use {
                scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it)
            }
            if (scaled !== frame) scaled.recycle()
            frame.recycle()
            file.absolutePath
        } catch (e: Exception) {
            Log.e(TAG, "gagal membuat thumbnail", e)
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun scaleDown(bitmap: Bitmap): Bitmap {
        if (bitmap.width <= MAX_WIDTH) return bitmap
        val ratio = MAX_WIDTH.toFloat() / bitmap.width
        val height = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, MAX_WIDTH, height, true)
    }
}
