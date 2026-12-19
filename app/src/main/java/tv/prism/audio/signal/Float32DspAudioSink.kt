package tv.prism.audio.signal

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOffloadSupport
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.audio.TrimmingAudioProcessor
import com.google.common.collect.ImmutableList
import tv.prism.audio.dsp.AuraAudioProcessor
import java.nio.ByteBuffer

/**
 * Wraps [AudioSink] (configured with `enableFloatOutput = true` and no inner DSP processors) so high-res
 * 24-bit/32-bit/Float PCM enters [AuraAudioProcessor] directly without Media3's 16-bit downsampling or
 * processor-bypassing float fast-path. Falls back honestly to PCM 16-bit only if the sink rejects Float32.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal class Float32DspAudioSink(
    private val delegate: AudioSink,
    private val dsp: AuraAudioProcessor,
    private val onConfigured: (input: Format, dspOutput: Format, floatActive: Boolean) -> Unit = { _, _, _ -> }
) : ForwardingAudioSink(delegate) {

    private val trimming = TrimmingAudioProcessor()
    private val pipeline = AudioProcessingPipeline(ImmutableList.of(trimming, dsp))

    private var pendingOutput: ByteBuffer? = null
    private var pendingPtsUs: Long = C.TIME_UNSET
    private var pendingUnitCount: Int = 0
    private var drainingEndOfStream: Boolean = false

    override fun supportsFormat(format: Format): Boolean =
        format.sampleMimeType == MimeTypes.AUDIO_RAW &&
            AuraAudioProcessor.isSupportedInputEncoding(format.pcmEncoding) &&
            getFormatSupport(format) != AudioSink.SINK_FORMAT_UNSUPPORTED

    override fun getFormatSupport(format: Format): Int {
        if (format.sampleMimeType != MimeTypes.AUDIO_RAW ||
            !AuraAudioProcessor.isSupportedInputEncoding(format.pcmEncoding)
        ) {
            return AudioSink.SINK_FORMAT_UNSUPPORTED
        }
        val floatProbe = format.buildUpon()
            .setPcmEncoding(C.ENCODING_PCM_FLOAT)
            .setEncoderDelay(0)
            .setEncoderPadding(0)
            .build()
        if (delegate.getFormatSupport(floatProbe) != AudioSink.SINK_FORMAT_UNSUPPORTED) {
            return AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
        }
        val int16Probe = format.buildUpon()
            .setPcmEncoding(C.ENCODING_PCM_16BIT)
            .setEncoderDelay(0)
            .setEncoderPadding(0)
            .build()
        return if (delegate.getFormatSupport(int16Probe) != AudioSink.SINK_FORMAT_UNSUPPORTED) {
            AudioSink.SINK_FORMAT_SUPPORTED_WITH_TRANSCODING
        } else {
            AudioSink.SINK_FORMAT_UNSUPPORTED
        }
    }

    override fun getFormatOffloadSupport(format: Format): AudioOffloadSupport =
        AudioOffloadSupport.DEFAULT_UNSUPPORTED

    override fun configure(config: AudioSink.AudioSinkConfig) {
        val inputFormat = config.format
        if (inputFormat.sampleMimeType != MimeTypes.AUDIO_RAW ||
            !AuraAudioProcessor.isSupportedInputEncoding(inputFormat.pcmEncoding)
        ) {
            throw AudioSink.ConfigurationException("Hi-Fi DSP requires decoded PCM", inputFormat)
        }
        pendingOutput = null
        drainingEndOfStream = false
        trimming.setTrimFrameCount(
            inputFormat.encoderDelay.coerceAtLeast(0),
            inputFormat.encoderPadding.coerceAtLeast(0)
        )
        trimming.resetTrimmedFrameCount()

        val upstreamPcm = AudioProcessor.AudioFormat(
            inputFormat.sampleRate,
            inputFormat.channelCount,
            inputFormat.pcmEncoding
        )

        dsp.setPreferFloatOutput(true)
        dsp.setForceInt16Output(false)
        var outFormat = try {
            pipeline.configure(upstreamPcm)
        } catch (e: AudioProcessor.UnhandledAudioFormatException) {
            throw AudioSink.ConfigurationException(e, inputFormat)
        }

        var downstreamFormat = buildDownstreamFormat(inputFormat, outFormat)
        try {
            super.configure(rebuildConfig(config, downstreamFormat))
        } catch (floatRejected: AudioSink.ConfigurationException) {
            if (outFormat.encoding != C.ENCODING_PCM_FLOAT) throw floatRejected
            dsp.setForceInt16Output(true)
            outFormat = try {
                pipeline.configure(upstreamPcm)
            } catch (e: AudioProcessor.UnhandledAudioFormatException) {
                throw AudioSink.ConfigurationException(e, inputFormat)
            }
            downstreamFormat = buildDownstreamFormat(inputFormat, outFormat)
            super.configure(rebuildConfig(config, downstreamFormat))
        }
        pipeline.flush()
        onConfigured(inputFormat, downstreamFormat, outFormat.encoding == C.ENCODING_PCM_FLOAT)
    }

    private fun rebuildConfig(base: AudioSink.AudioSinkConfig, format: Format): AudioSink.AudioSinkConfig =
        AudioSink.AudioSinkConfig.Builder(format).apply {
            setPreferredBufferSizeOverride(base.preferredBufferSizeOverride)
            setOutputChannelMapping(base.outputChannelMapping)
            base.timeline?.let { setTimeline(it) }
            base.mediaPeriodId?.let { setMediaPeriodId(it) }
        }.build()

    private fun buildDownstreamFormat(inputFormat: Format, outFormat: AudioProcessor.AudioFormat): Format =
        inputFormat.buildUpon()
            .setSampleRate(outFormat.sampleRate)
            .setChannelCount(outFormat.channelCount)
            .setPcmEncoding(outFormat.encoding)
            .setEncoderDelay(0)
            .setEncoderPadding(0)
            .build()

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int
    ): Boolean {
        if (!drainPending()) {
            return false
        }
        if (!buffer.hasRemaining()) {
            return true
        }
        pipeline.queueInput(buffer)
        val processed = pipeline.getOutput()
        if (!processed.hasRemaining()) {
            return true
        }
        if (super.handleBuffer(processed, presentationTimeUs, encodedAccessUnitCount)) {
            return true
        }
        stashPending(processed, presentationTimeUs, encodedAccessUnitCount)
        return false
    }

    override fun playToEndOfStream() {
        if (!drainPending()) {
            return
        }
        if (!drainingEndOfStream) {
            pipeline.queueEndOfStream()
            drainingEndOfStream = true
        }
        val processed = pipeline.getOutput()
        if (processed.hasRemaining() && !super.handleBuffer(processed, C.TIME_UNSET, 1)) {
            stashPending(processed, C.TIME_UNSET, 1)
            return
        }
        if (pendingOutput == null && pipeline.isEnded) {
            super.playToEndOfStream()
        }
    }

    override fun hasPendingData(): Boolean =
        (pendingOutput?.hasRemaining() == true) || super.hasPendingData()

    override fun isEnded(): Boolean =
        (!pipeline.isOperational || (pipeline.isEnded && pendingOutput == null)) && super.isEnded()

    override fun flush() {
        pendingOutput = null
        drainingEndOfStream = false
        pipeline.flush()
        super.flush()
    }

    override fun reset() {
        pendingOutput = null
        drainingEndOfStream = false
        pipeline.reset()
        super.reset()
    }

    private fun drainPending(): Boolean {
        val pending = pendingOutput ?: return true
        if (!pending.hasRemaining()) {
            pendingOutput = null
            return true
        }
        if (super.handleBuffer(pending, pendingPtsUs, pendingUnitCount)) {
            pendingOutput = null
            return true
        }
        return false
    }

    private fun stashPending(processed: ByteBuffer, ptsUs: Long, unitCount: Int) {
        // Retain the exact ByteBuffer instance required by DefaultAudioSink.handleBuffer identity check
        // on backpressure retries without allocating on the audio thread.
        pendingOutput = processed
        pendingPtsUs = ptsUs
        pendingUnitCount = unitCount
    }
}
