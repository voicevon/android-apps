package com.feng.suite.feature.clock.alarm

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 闹钟持久化黑匣子诊断日志（无需连接 USB 即可事后排查凌晨唤醒全链路）
 */
object AlarmDiagLogger {
    private const val PREFS_NAME = "feng_alarm_diag_prefs"
    private const val KEY_LOGS = "diag_logs"
    private const val MAX_LINES = 80

    @Synchronized
    fun log(context: Context, tag: String, message: String) {
        try {
            val appCtx = context.applicationContext ?: context
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val timeStr = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(Date())
            val newLine = "[$timeStr] [$tag] $message"
            val existing = prefs.getString(KEY_LOGS, "") ?: ""
            val lines = if (existing.isBlank()) mutableListOf() else existing.lines().toMutableList()
            lines.add(0, newLine)
            while (lines.size > MAX_LINES) {
                lines.removeAt(lines.lastIndex)
            }
            // 使用 commit() 同步落盘，确保即便进程随后被杀也能 100% 写入磁盘
            prefs.edit().putString(KEY_LOGS, lines.joinToString("\n")).commit()
        } catch (_: Exception) {
        }
    }

    fun getLogs(context: Context): String {
        return try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.getString(KEY_LOGS, "") ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    fun clearLogs(context: Context) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().remove(KEY_LOGS).commit()
        } catch (_: Exception) {
        }
    }
}
