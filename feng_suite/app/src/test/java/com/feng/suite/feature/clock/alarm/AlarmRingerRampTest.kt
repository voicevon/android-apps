package com.feng.suite.feature.clock.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmRingerRampTest {

    @Test
    fun computeRampVolume_startsAtMinAndEndsAtMax() {
        assertEquals(AlarmRinger.MIN_ALARM_VOLUME, AlarmRinger.computeRampVolume(0L), 0.0001f)
        assertEquals(AlarmRinger.MIN_ALARM_VOLUME, AlarmRinger.computeRampVolume(-1000L), 0.0001f)
        assertEquals(AlarmRinger.MAX_ALARM_VOLUME, AlarmRinger.computeRampVolume(60_000L), 0.0001f)
        assertEquals(AlarmRinger.MAX_ALARM_VOLUME, AlarmRinger.computeRampVolume(90_000L), 0.0001f)
    }

    @Test
    fun computeRampVolume_followsPerceptualExponentialCurve() {
        val v15 = AlarmRinger.computeRampVolume(15_000L)
        val v30 = AlarmRinger.computeRampVolume(30_000L)
        val v45 = AlarmRinger.computeRampVolume(45_000L)

        // -40 dB -> 0 dB over 60s => midpoint (30s) is -20 dB = 0.10
        assertEquals(0.10f, v30, 0.001f)
        assertEquals(0.0316f, v15, 0.001f)
        assertEquals(0.3162f, v45, 0.001f)
        assertTrue(v15 < v30 && v30 < v45)
    }

    @Test
    fun computeRampVolume_nonPositiveDurationReturnsMax() {
        assertEquals(AlarmRinger.MAX_ALARM_VOLUME, AlarmRinger.computeRampVolume(0L, 0L), 0.0001f)
        assertEquals(AlarmRinger.MAX_ALARM_VOLUME, AlarmRinger.computeRampVolume(0L, -10L), 0.0001f)
    }
}
