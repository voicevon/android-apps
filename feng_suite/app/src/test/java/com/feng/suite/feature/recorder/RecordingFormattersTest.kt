package com.feng.suite.feature.recorder

import com.feng.suite.feature.recorder.data.RecordingFormatters
import org.junit.Assert.assertEquals
import org.junit.Test

class RecordingFormattersTest {

    @Test
    fun formatElapsedSeconds_handlesMinutesAndHours() {
        assertEquals("00:00", RecordingFormatters.formatElapsedSeconds(0L))
        assertEquals("00:00", RecordingFormatters.formatElapsedSeconds(-5L))
        assertEquals("01:05", RecordingFormatters.formatElapsedSeconds(65L))
        assertEquals("01:01:05", RecordingFormatters.formatElapsedSeconds(3665L))
    }

    @Test
    fun formatDurationMs_convertsMillisecondsToDisplayString() {
        assertEquals("00:00", RecordingFormatters.formatDurationMs(500L))
        assertEquals("02:30", RecordingFormatters.formatDurationMs(150_000L))
    }

    @Test
    fun formatFileSize_scalesUnitsCorrectly() {
        assertEquals("512 B", RecordingFormatters.formatFileSize(512L))
        assertEquals("1.5 KB", RecordingFormatters.formatFileSize(1536L))
        assertEquals("2.00 MB", RecordingFormatters.formatFileSize(2L * 1024L * 1024L))
    }

    @Test
    fun normalizeFileName_sanitizesAndAppendsM4aSuffix() {
        assertEquals("meeting.m4a", RecordingFormatters.normalizeFileName("  meeting "))
        assertEquals("note.m4a", RecordingFormatters.normalizeFileName("note.M4A"))
        assertEquals("a_b_c.m4a", RecordingFormatters.normalizeFileName("a/b:c"))
        assertEquals("", RecordingFormatters.normalizeFileName("   "))
    }
}
