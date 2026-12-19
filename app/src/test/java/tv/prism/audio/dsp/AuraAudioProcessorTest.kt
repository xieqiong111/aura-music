package tv.prism.audio.dsp

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

@UnstableApi
class AuraAudioProcessorTest {

    private fun runIdentityCase(encoding: Int, channels: Int, frames: Int): Pair<AuraAudioProcessor, ByteBuffer> {
        val dsp = AuraAudioProcessor(true)
        val outFmt = dsp.configure(AudioProcessor.AudioFormat(48_000, channels, encoding))
        assertEquals(C.ENCODING_PCM_FLOAT, outFmt.encoding)
        dsp.flush(AudioProcessor.StreamMetadata.DEFAULT)

        val bps = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_FLOAT -> 4
            else -> throw IllegalArgumentException("unsupported $encoding")
        }
        val input = ByteBuffer.allocateDirect(frames * channels * bps).order(ByteOrder.nativeOrder())
        val expected = FloatArray(frames * channels)
        for (f in 0 until frames) {
            for (c in 0 until channels) {
                val idx = f * channels + c
                val norm = ((idx % 17) - 8) / 16.0
                expected[idx] = norm.toFloat()
                when (encoding) {
                    C.ENCODING_PCM_16BIT -> input.putShort((norm * 32768.0).toInt().toShort())
                    C.ENCODING_PCM_24BIT -> {
                        val s24 = (norm * 8388608.0).toInt()
                        input.put((s24 and 0xFF).toByte())
                        input.put(((s24 shr 8) and 0xFF).toByte())
                        input.put(((s24 shr 16) and 0xFF).toByte())
                    }
                    C.ENCODING_PCM_FLOAT -> input.putFloat(norm.toFloat())
                }
            }
        }
        input.flip()
        dsp.queueInput(input)
        val out = dsp.getOutput().order(ByteOrder.nativeOrder())
        assertEquals(expected.size * 4, out.remaining())
        for (i in expected.indices) {
            assertEquals("mismatch at sample $i ($encoding/${channels}ch)", expected[i], out.getFloat(), 1e-5f)
        }
        val meters = dsp.meters()
        assertTrue(meters.peak > 0.0)
        assertTrue(meters.rms > 0.0)
        assertEquals(0L, meters.clippedSamples)
        return dsp to out
    }

    @Test
    fun `identity fast path preserves 5_1 and 7_1 pcm across 16bit 24bit and float32`() {
        for (ch in listOf(6, 8)) {
            for (enc in listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_FLOAT)) {
                runIdentityCase(enc, ch, 128)
            }
        }
    }

    @Test
    fun `spectrum tap is gated on demand and populates after activation`() {
        val dsp = AuraAudioProcessor(true)
        dsp.configure(AudioProcessor.AudioFormat(48_000, 6, C.ENCODING_PCM_FLOAT))
        dsp.flush(AudioProcessor.StreamMetadata.DEFAULT)

        val buf = ByteBuffer.allocateDirect(2048 * 6 * 4).order(ByteOrder.nativeOrder())
        for (f in 0 until 2048) {
            val s = kotlin.math.sin(2.0 * Math.PI * 1000.0 * f / 48_000.0).toFloat() * 0.5f
            for (c in 0 until 6) buf.putFloat(s)
        }
        buf.flip()

        // Before spectrumDb() is ever requested, SpectrumTap should not capture.
        dsp.queueInput(buf)
        assertEquals(0, dsp.spectrumDb(16).size)

        // Now that spectrumDb() activated the 5s window, the next buffer fills SpectrumTap.
        buf.rewind()
        dsp.queueInput(buf)
        assertEquals(16, dsp.spectrumDb(16).size)
        dsp.reset()
    }

    @Test
    fun `active eq and replaygain slew work on 8ch float32 atmos pcm`() {
        val dsp = AuraAudioProcessor(true)
        dsp.configure(AudioProcessor.AudioFormat(48_000, 8, C.ENCODING_PCM_FLOAT))
        dsp.flush(AudioProcessor.StreamMetadata.DEFAULT)
        dsp.setPreset(DspPreset.parseApo("Preamp: -6 dB\nFilter 1: ON PK Fc 1000 Hz Gain -3 dB Q 1.0"))

        val frames = 1500
        val buf = ByteBuffer.allocateDirect(frames * 8 * 4).order(ByteOrder.nativeOrder())
        for (f in 0 until frames) {
            for (c in 0 until 8) buf.putFloat(0.5f)
        }
        buf.flip()
        dsp.queueInput(buf)
        val out = dsp.getOutput().order(ByteOrder.nativeOrder())
        assertEquals(frames * 8 * 4, out.remaining())
        // First sample should start near 0.5f (smooth transition), last sample attenuated near 0.25f (-6 dB)
        val first = out.getFloat(0)
        val last = out.getFloat((frames - 1) * 8 * 4)
        assertTrue("expected smooth ramp start near 0.5, got $first", abs(first - 0.5f) < 0.05f)
        assertTrue("expected attenuated tail near 0.25, got $last", abs(last - 0.25f) < 0.03f)
        assertEquals(0L, dsp.meters().clippedSamples)
        dsp.reset()
    }
}
