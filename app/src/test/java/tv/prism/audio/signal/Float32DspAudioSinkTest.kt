package tv.prism.audio.signal

import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import tv.prism.audio.dsp.AuraAudioProcessor
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

@androidx.annotation.OptIn(UnstableApi::class)
class Float32DspAudioSinkTest {

    private class FakeAudioSink(
        var supportsFloat: Boolean = true,
        var rejectFloatOnConfigure: Boolean = false,
        var rejectFirstHandleWrites: Int = 0
    ) : AudioSink {
        val capturedBytes = ByteArrayOutputStream()
        var configuredConfig: AudioSink.AudioSinkConfig? = null
        var eosCalled: Boolean = false
        var flushedCount: Int = 0
        var resetCount: Int = 0
        private var writeAttempts = 0
        private var lastRejectedBuffer: ByteBuffer? = null

        override fun setListener(listener: AudioSink.Listener) {}

        override fun supportsFormat(format: Format): Boolean =
            getFormatSupport(format) != AudioSink.SINK_FORMAT_UNSUPPORTED

        override fun getFormatSupport(format: Format): Int {
            if (format.sampleMimeType != MimeTypes.AUDIO_RAW) return AudioSink.SINK_FORMAT_UNSUPPORTED
            return when (format.pcmEncoding) {
                C.ENCODING_PCM_FLOAT -> if (supportsFloat) AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY else AudioSink.SINK_FORMAT_UNSUPPORTED
                C.ENCODING_PCM_16BIT -> AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
                else -> AudioSink.SINK_FORMAT_SUPPORTED_WITH_TRANSCODING
            }
        }

        override fun getCurrentPositionUs(sourceEnded: Boolean): Long = 0L

        override fun configure(config: AudioSink.AudioSinkConfig) {
            if (rejectFloatOnConfigure && config.format.pcmEncoding == C.ENCODING_PCM_FLOAT) {
                throw AudioSink.ConfigurationException("Float rejected by hardware sink", config.format)
            }
            configuredConfig = config
        }

        override fun play() {}

        override fun handleDiscontinuity() {}

        override fun handleBuffer(
            buffer: ByteBuffer,
            presentationTimeUs: Long,
            encodedAccessUnitCount: Int
        ): Boolean {
            assertTrue(
                "DefaultAudioSink requires exact same ByteBuffer instance on retry",
                lastRejectedBuffer == null || lastRejectedBuffer === buffer
            )
            writeAttempts++
            if (writeAttempts <= rejectFirstHandleWrites) {
                lastRejectedBuffer = buffer
                return false
            }
            lastRejectedBuffer = null
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)
            capturedBytes.write(bytes)
            return true
        }

        override fun playToEndOfStream() {
            eosCalled = true
        }

        override fun isEnded(): Boolean = eosCalled

        override fun hasPendingData(): Boolean = false

        override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {}

        override fun getPlaybackParameters(): PlaybackParameters = PlaybackParameters.DEFAULT

        override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) {}

        override fun getSkipSilenceEnabled(): Boolean = false

        override fun setAudioAttributes(audioAttributes: AudioAttributes) {}

        override fun getAudioAttributes(): AudioAttributes = AudioAttributes.DEFAULT

        override fun setAudioSessionId(audioSessionId: Int) {}

        override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) {}

        override fun getAudioTrackBufferSizeUs(): Long = 40_000L

        override fun enableTunnelingV21() {}

        override fun disableTunneling() {}

        override fun setVolume(volume: Float) {}

        override fun pause() {}

        override fun flush() {
            lastRejectedBuffer = null
            flushedCount++
        }

        override fun reset() {
            lastRejectedBuffer = null
            resetCount++
        }
    }

    private fun pcmFormat(
        encoding: Int = C.ENCODING_PCM_24BIT,
        sampleRate: Int = 96000,
        channels: Int = 2,
        encoderDelay: Int = 0,
        encoderPadding: Int = 0
    ): Format = Format.Builder()
        .setSampleMimeType(MimeTypes.AUDIO_RAW)
        .setPcmEncoding(encoding)
        .setSampleRate(sampleRate)
        .setChannelCount(channels)
        .setEncoderDelay(encoderDelay)
        .setEncoderPadding(encoderPadding)
        .build()

    @Test
    fun `getFormatSupport promotes direct float negotiation for PCM and rejects compressed audio`() {
        val delegate = FakeAudioSink(supportsFloat = true)
        val sink = Float32DspAudioSink(delegate, AuraAudioProcessor(true))

        val floatQuery = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_FLOAT)
            .setSampleRate(96000)
            .setChannelCount(2)
            .build()
        assertEquals(AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY, sink.getFormatSupport(floatQuery))

        val eac3 = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_E_AC3_JOC)
            .setSampleRate(48000)
            .setChannelCount(6)
            .build()
        assertEquals(AudioSink.SINK_FORMAT_UNSUPPORTED, sink.getFormatSupport(eac3))
        assertFalse(sink.supportsFormat(eac3))
    }

    @Test
    fun `24-bit input preserves LSB precision as Float32 and trims gapless delay without double trimming`() {
        val delegate = FakeAudioSink(supportsFloat = true)
        val dsp = AuraAudioProcessor(true)
        var capturedFloatActive = false
        var downstreamPcm = 0
        val sink = Float32DspAudioSink(delegate, dsp) { _, outFmt, floatActive ->
            downstreamPcm = outFmt.pcmEncoding
            capturedFloatActive = floatActive
        }

        sink.configure(AudioSink.AudioSinkConfig.Builder(pcmFormat(C.ENCODING_PCM_24BIT, 96000, 1, encoderDelay = 1)).build())
        assertTrue(capturedFloatActive)
        assertEquals(C.ENCODING_PCM_FLOAT, downstreamPcm)
        assertEquals(C.ENCODING_PCM_FLOAT, delegate.configuredConfig?.format?.pcmEncoding)
        assertEquals(0, delegate.configuredConfig?.format?.encoderDelay)
        assertEquals(0, delegate.configuredConfig?.format?.encoderPadding)

        // Frame 0 (trimmed delay), Frame 1 (24-bit LSB +1), Frame 2 (24-bit LSB +257)
        val samples = intArrayOf(0x100000, 1, 257)
        val inBuf = ByteBuffer.allocateDirect(samples.size * 3).order(ByteOrder.nativeOrder())
        for (s in samples) {
            inBuf.put((s and 0xFF).toByte())
            inBuf.put(((s shr 8) and 0xFF).toByte())
            inBuf.put(((s shr 16) and 0xFF).toByte())
        }
        inBuf.flip()

        assertTrue(sink.handleBuffer(inBuf, 0L, 1))
        sink.playToEndOfStream()
        assertTrue(sink.isEnded)

        val outBytes = delegate.capturedBytes.toByteArray()
        assertEquals(2 * 4, outBytes.size)
        val outBuf = ByteBuffer.wrap(outBytes).order(ByteOrder.nativeOrder())
        val s1 = outBuf.getFloat()
        val s2 = outBuf.getFloat()
        assertTrue("24-bit LSB +1 lost: $s1", abs(s1 - (1.0 / 8388608.0)) < 1e-7)
        assertTrue("24-bit LSB +257 lost: $s2", abs(s2 - (257.0 / 8388608.0)) < 1e-7)
        assertTrue("Float32 must preserve distinction between 1 and 257 LSB", s2 > s1)
    }

    @Test
    fun `backpressure stalls never drop or duplicate processed PCM samples`() {
        val delegate = FakeAudioSink(supportsFloat = true, rejectFirstHandleWrites = 2)
        val sink = Float32DspAudioSink(delegate, AuraAudioProcessor(true))
        sink.configure(AudioSink.AudioSinkConfig.Builder(pcmFormat(C.ENCODING_PCM_16BIT, 48000, 1)).build())

        val inBuf = ByteBuffer.allocateDirect(4 * 2).order(ByteOrder.nativeOrder())
        val expected = shortArrayOf(1000, 2000, -3000, 4000)
        expected.forEach { inBuf.putShort(it) }
        inBuf.flip()

        // Attempt 1 processes & caches output, then delegate rejects once -> false
        assertFalse(sink.handleBuffer(inBuf, 1000L, 1))
        assertTrue(sink.hasPendingData())
        // Attempt 2 drains pending buffer, delegate rejects 2nd time -> false
        assertFalse(sink.handleBuffer(inBuf, 1000L, 1))
        // Attempt 3 succeeds
        assertTrue(sink.handleBuffer(inBuf, 1000L, 1))
        assertFalse(sink.hasPendingData())

        val outBuf = ByteBuffer.wrap(delegate.capturedBytes.toByteArray()).order(ByteOrder.nativeOrder())
        assertEquals(4, outBuf.remaining() / 4)
        for (sample in expected) {
            assertEquals(sample / 32768.0, outBuf.getFloat().toDouble(), 1e-6)
        }
    }

    @Test
    fun `falls back honestly to PCM 16-bit when delegate rejects Float32 on configure`() {
        val delegate = FakeAudioSink(supportsFloat = true, rejectFloatOnConfigure = true)
        var capturedFloatActive = true
        var configuredEncoding = 0
        val sink = Float32DspAudioSink(delegate, AuraAudioProcessor(true)) { _, outFmt, floatActive ->
            configuredEncoding = outFmt.pcmEncoding
            capturedFloatActive = floatActive
        }

        sink.configure(AudioSink.AudioSinkConfig.Builder(pcmFormat(C.ENCODING_PCM_24BIT, 48000, 2)).build())
        assertFalse(capturedFloatActive)
        assertEquals(C.ENCODING_PCM_16BIT, configuredEncoding)
        assertEquals(C.ENCODING_PCM_16BIT, delegate.configuredConfig?.format?.pcmEncoding)

        // Rejects compressed audio directly
        try {
            sink.configure(
                AudioSink.AudioSinkConfig.Builder(
                    Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AC3).build()
                ).build()
            )
            fail("Expected ConfigurationException for non-PCM format")
        } catch (_: AudioSink.ConfigurationException) {
            // Expected
        }
    }
}
