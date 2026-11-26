package com.feng.suite.feature.recorder.data

import android.net.Uri
import java.util.Locale

data class RecordingItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val dateAddedSeconds: Long,
    val durationMs: Long,
    val sizeBytes: Long
)

object RecordingFormatters {
    fun formatDurationMs(durationMs: Long): String {
        val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
        return formatElapsedSeconds(totalSeconds)
    }

    fun formatElapsedSeconds(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600L
        val minutes = (safe % 3600L) / 60L
        val seconds = safe % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatFileSize(sizeBytes: Long): String {
        val safe = sizeBytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
            else -> String.format(Locale.US, "%.2f MB", safe / (1024.0 * 1024.0))
        }
    }

    fun normalizeFileName(rawInput: String): String {
        val cleaned = rawInput.trim()
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim()
        val base = if (cleaned.endsWith(".m4a", ignoreCase = true)) {
            cleaned.dropLast(4).trim()
        } else {
            cleaned
        }
        if (base.isEmpty()) return ""
        return "$base.m4a"
    }
}
