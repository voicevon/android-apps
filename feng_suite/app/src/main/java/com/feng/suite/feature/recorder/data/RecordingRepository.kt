package com.feng.suite.feature.recorder.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.feng.suite.feature.recorder.service.AudioRecorderService
import java.io.File

/**
 * 读写系统公共目录 Documents/FengRecordings/ 下的 .m4a 录音文件。
 */
class RecordingRepository(private val context: Context) {

    fun loadRecordings(): List<RecordingItem> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            loadFromMediaStore()
        } else {
            loadFromLegacyDirectory()
        }
    }

    private fun loadFromMediaStore(): List<RecordingItem> {
        val result = mutableListOf<RecordingItem>()
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DURATION
        )
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? " +
            "AND ${MediaStore.MediaColumns.IS_PENDING} = 0 " +
            "AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?"
        val selectionArgs = arrayOf(
            "%${AudioRecorderService.RELATIVE_RECORDINGS_PATH}%",
            "%.m4a"
        )
        val sortOrder = "${MediaStore.MediaColumns.DATE_ADDED} DESC"

        try {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val durationIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DURATION)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIdx)
                    val name = cursor.getString(nameIdx) ?: continue
                    val dateAdded = cursor.getLong(dateIdx)
                    val size = cursor.getLong(sizeIdx)
                    val uri = ContentUris.withAppendedId(collection, id)
                    var durationMs = if (durationIdx >= 0) cursor.getLong(durationIdx) else 0L
                    if (durationMs <= 0L) {
                        durationMs = readDurationMs(uri)
                    }
                    result.add(
                        RecordingItem(
                            id = id,
                            uri = uri,
                            displayName = name,
                            dateAddedSeconds = dateAdded,
                            durationMs = durationMs,
                            sizeBytes = size
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        return result
    }

    @Suppress("DEPRECATION")
    private fun loadFromLegacyDirectory(): List<RecordingItem> {
        val docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        val dir = File(docsDir, AudioRecorderService.RECORDINGS_SUBDIR)
        if (!dir.exists() || !dir.isDirectory) return emptyList()

        return dir.listFiles { file ->
            file.isFile && file.name.endsWith(".m4a", ignoreCase = true)
        }?.sortedByDescending { it.lastModified() }?.mapIndexed { index, file ->
            val uri = Uri.fromFile(file)
            RecordingItem(
                id = file.absolutePath.hashCode().toLong() + index,
                uri = uri,
                displayName = file.name,
                dateAddedSeconds = file.lastModified() / 1000L,
                durationMs = readDurationMs(uri),
                sizeBytes = file.length()
            )
        } ?: emptyList()
    }

    private fun readDurationMs(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    fun renameRecording(item: RecordingItem, newRawName: String): Boolean {
        val normalized = RecordingFormatters.normalizeFileName(newRawName)
        if (normalized.isEmpty() || normalized == item.displayName) return false

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, normalized)
                }
                context.contentResolver.update(item.uri, values, null, null) > 0
            } else {
                val oldFile = File(item.uri.path ?: return false)
                val newFile = File(oldFile.parentFile ?: return false, normalized)
                if (newFile.exists()) return false
                oldFile.renameTo(newFile)
            }
        } catch (_: Exception) {
            false
        }
    }

    fun deleteRecording(item: RecordingItem): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.contentResolver.delete(item.uri, null, null) > 0
            } else {
                val file = File(item.uri.path ?: return false)
                file.delete()
            }
        } catch (_: Exception) {
            false
        }
    }

    fun buildShareIntent(item: RecordingItem): Intent {
        return Intent(Intent.ACTION_SEND).apply {
            type = AudioRecorderService.MIME_TYPE_M4A
            putExtra(Intent.EXTRA_STREAM, item.uri)
            putExtra(Intent.EXTRA_SUBJECT, item.displayName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
