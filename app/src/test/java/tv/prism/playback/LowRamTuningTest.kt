package tv.prism.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.prism.audio.signal.shouldEnableSinkFloatOutput
import tv.prism.ui.isConstrainedRam

class LowRamTuningTest {

    @Test
    fun `float output is disabled on tv without dsp and enabled with dsp or non-tv`() {
        assertFalse(shouldEnableSinkFloatOutput(hasDsp = false, isTv = true))
        assertTrue(shouldEnableSinkFloatOutput(hasDsp = true, isTv = true))
        assertTrue(shouldEnableSinkFloatOutput(hasDsp = false, isTv = false))
        assertTrue(shouldEnableSinkFloatOutput(hasDsp = true, isTv = false))
    }

    @Test
    fun `constrained ram detection handles 2gb tv, 4gb tv, and low-ram flag`() {
        val mib = 1024L * 1024L
        assertTrue(isConstrainedRam(totalRamBytes = 1_900L * mib, memoryClassMb = 192, isLowRamDevice = false))
        assertTrue(isConstrainedRam(totalRamBytes = 2_048L * mib, memoryClassMb = 256, isLowRamDevice = false))
        assertFalse(isConstrainedRam(totalRamBytes = 3_800L * mib, memoryClassMb = 192, isLowRamDevice = false))
        assertTrue(isConstrainedRam(totalRamBytes = 4_096L * mib, memoryClassMb = 256, isLowRamDevice = true))
        assertTrue(isConstrainedRam(totalRamBytes = 4_096L * mib, memoryClassMb = 96, isLowRamDevice = false))
        assertTrue(isConstrainedRam(totalRamBytes = 0L, memoryClassMb = 192, isLowRamDevice = false))
        assertFalse(isConstrainedRam(totalRamBytes = 0L, memoryClassMb = 256, isLowRamDevice = false))
    }

    @Test
    fun `load control profile caps buffers for 2gb tv`() {
        val mib = 1024L * 1024L
        val twoGb = resolveLoadControlProfile(totalRamBytes = 1_900L * mib, memoryClassMb = 192, isLowRamDevice = false)
        assertEquals(6 * 1024 * 1024, twoGb.targetBufferBytes)
        assertEquals(0, twoGb.backBufferMs)
        assertEquals(6_000, twoGb.minBufferMs)
        assertEquals(15_000, twoGb.maxBufferMs)

        val fourGb = resolveLoadControlProfile(totalRamBytes = 3_800L * mib, memoryClassMb = 192, isLowRamDevice = false)
        assertEquals(12 * 1024 * 1024, fourGb.targetBufferBytes)
        assertEquals(12_000, fourGb.backBufferMs)
        assertEquals(500, twoGb.bufferForPlaybackMs)
        assertEquals(500, fourGb.bufferForPlaybackMs)
        assertEquals(2_500, twoGb.bufferForPlaybackAfterRebufferMs)
        assertEquals(3_000, fourGb.bufferForPlaybackAfterRebufferMs)
        assertEquals(12_000, fourGb.minBufferMs)
        assertEquals(30_000, fourGb.maxBufferMs)

        val goTv = resolveLoadControlProfile(totalRamBytes = 4_096L * mib, memoryClassMb = 256, isLowRamDevice = true)
        assertEquals(6 * 1024 * 1024, goTv.targetBufferBytes)
        assertEquals(0, goTv.backBufferMs)
    }
}
