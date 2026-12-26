package tv.prism.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerPolicyTest {
    @Test
    fun parsesAndStepsPresetsCircularly() {
        assertEquals(SleepTimerPreset.OFF, SleepTimerPolicy.fromId("off"))
        assertEquals(SleepTimerPreset.MIN_30, SleepTimerPolicy.fromId("30m"))
        assertEquals(SleepTimerPreset.END_OF_TRACK, SleepTimerPolicy.fromId("track"))
        assertNull(SleepTimerPolicy.fromId("unknown"))

        assertEquals(SleepTimerPreset.MIN_15, SleepTimerPolicy.nextPreset("off", 1))
        assertEquals(SleepTimerPreset.END_OF_TRACK, SleepTimerPolicy.nextPreset("off", -1))
        assertEquals(SleepTimerPreset.OFF, SleepTimerPolicy.nextPreset("track", 1))
    }

    @Test
    fun computesRemainingAndLabels() {
        val off = SleepTimerState()
        assertFalse(off.active)
        assertEquals(0L, off.remainingMs(1_000L))
        assertEquals("关闭", off.displayLabel(1_000L))

        val track = SleepTimerState(mode = SleepTimerPreset.END_OF_TRACK.id)
        assertTrue(track.active)
        assertTrue(track.endOfTrack)
        assertEquals(0L, track.remainingMs(1_000L))
        assertEquals("播完本首", track.displayLabel(1_000L))

        val timed = SleepTimerState(mode = SleepTimerPreset.MIN_15.id, endsAtElapsedMs = 15 * 60_000L + 1000L)
        assertEquals(15 * 60_000L, timed.remainingMs(1_000L))
        assertEquals("剩 15 分", timed.displayLabel(1_000L))
        assertEquals("剩 45 秒", timed.displayLabel(15 * 60_000L - 44_000L))
        assertEquals("即将暂停", timed.displayLabel(15 * 60_000L + 2_000L))
    }
}
