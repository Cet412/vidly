package com.vidly.app.data.repository

import android.content.Context
import com.vidly.app.R

sealed interface DownloadError {
    fun userMessage(context: Context): String

    data class Network(val technical: String) : DownloadError {
        override fun userMessage(context: Context): String = context.getString(R.string.error_network)
    }

    data class Timeout(val technical: String) : DownloadError {
        override fun userMessage(context: Context): String = context.getString(R.string.error_timeout)
    }

    data class Backend(val code: Int, val body: String) : DownloadError {
        override fun userMessage(context: Context): String = when (code) {
            400 -> context.getString(R.string.error_invalid_url)
            404 -> context.getString(R.string.error_video_not_found)
            429 -> context.getString(R.string.error_rate_limited)
            500, 502 -> context.getString(R.string.error_server_busy)
            503 -> context.getString(R.string.error_server_maintenance)
            else -> context.getString(R.string.error_server_code, code)
        }
    }

    data class RateLimited(val retryAfterSeconds: Int) : DownloadError {
        override fun userMessage(context: Context): String = context.getString(
            R.string.error_rate_limited_minutes,
            (retryAfterSeconds / 60).coerceAtLeast(1)
        )
    }

    data class Storage(val technical: String) : DownloadError {
        override fun userMessage(context: Context): String = when {
            technical.contains("permission", ignoreCase = true) ->
                context.getString(R.string.error_storage_permission)
            technical.contains("space", ignoreCase = true) ->
                context.getString(R.string.error_storage_full)
            else -> context.getString(R.string.error_storage_generic, technical)
        }
    }

    data class Unknown(val technical: String) : DownloadError {
        override fun userMessage(context: Context): String = context.getString(R.string.error_generic, technical)
    }
}
