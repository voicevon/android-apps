package com.feng.suite.feature.clock.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmRingerRampTest {

    @Test
    fun computeRampVolume_startsAtMinAndEndsAtMax() {
        assertEquals(AlarmRinger.MIN_ALARM_VOLUME, AlarmRinger.computeRampVolume(0L), 0.0001f)
        assertEquals(AlarmRinger.MIN_ALARM_VOLUME, AlarmRinger.computeRampVolume(-1000L), 0.0001f)
        assertEquals(AlarmRinger.MAX_ALARM_VOLUME, AlarmRinger.computeRampVolume(120_000L), 0.0001f)
        assertEquals(AlarmRinger.MAX_ALARM_VOLUME, AlarmRinger.computeRampVolume(150_000L), 0.0001f)
    }

    @Test
    fun computeRampVolume_followsPerceptualExponentialCurve() {
        val v30 = AlarmRinger.computeRampVolume(30_000L)
        val v60 = AlarmRinger.computeRampVolume(60_000L)
        val v90 = AlarmRinger.computeRampVolume(90_000L)

        // -40 dB -> 0 dB over 120s => midpoint (60s) is -20 dB = 0.10
        assertEquals(0.10f, v60, 0.001f)
        assertEquals(0.0316f, v30, 0.001f)
        assertEquals(0.3162f, v90, 0.001f)
        assertTrue(v30 < v60 && v60 < v90)
    }

    @Test
    fun computeRampVolume_nonPositiveDurationReturnsMax() {
        assertEquals(AlarmRinger.MAX_ALARM_VOLUME, AlarmRinger.computeRampVolume(0L, 0L), 0.0001f)
        assertEquals(AlarmRinger.MAX_ALARM_VOLUME, AlarmRinger.computeRampVolume(0L, -10L), 0.0001f)
    }
}
