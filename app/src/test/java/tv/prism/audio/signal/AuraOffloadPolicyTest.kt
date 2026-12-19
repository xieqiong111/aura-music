package tv.prism.audio.signal

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@androidx.annotation.OptIn(UnstableApi::class)
class AuraOffloadPolicyTest {

    private fun fmt(
        mime: String,
        channels: Int = 2,
        codecs: String? = null
    ): Format = Format.Builder()
        .setSampleMimeType(mime)
        .setChannelCount(channels)
        .setCodecs(codecs)
        .build()

    @Test
    fun `tv always blocks compressed offload`() {
        assertTrue(shouldBlockCompressedOffload(fmt(MimeTypes.AUDIO_AAC, 2), isTv = true))
        assertTrue(shouldBlockCompressedOffload(fmt(MimeTypes.AUDIO_FLAC, 2), isTv = true))
        assertTrue(shouldBlockCompressedOffload(fmt(MimeTypes.AUDIO_E_AC3_JOC, 6), isTv = true))
        assertTrue(shouldBlockCompressedOffload(fmt(MimeTypes.AUDIO_TRUEHD, 8), isTv = true))
    }

    @Test
    fun `non-tv allows stereo aac and flac offload`() {
        assertFalse(shouldBlockCompressedOffload(fmt(MimeTypes.AUDIO_AAC, 2), isTv = false))
        assertFalse(shouldBlockCompressedOffload(fmt(MimeTypes.AUDIO_FLAC, 2), isTv = false))
    }

    @Test
    fun `non-tv blocks multichannel and spatial or surround codecs`() {
        assertTrue(shouldBlockCompressedOffload(fmt(MimeTypes.AUDIO_E_AC3_JOC, 2), isTv = false))
        assertTrue(shouldBlockCompressedOffload(fmt(MimeTypes.AUDIO_TRUEHD, 2), isTv = false))
        assertTrue(shouldBlockCompressedOffload(fmt(MimeTypes.AUDIO_E_AC3, 2), isTv = false))
        assertTrue(shouldBlockCompressedOffload(fmt(MimeTypes.AUDIO_AC3, 2), isTv = false))
        assertTrue(shouldBlockCompressedOffload(fmt(MimeTypes.AUDIO_AC4, 2), isTv = false))
        assertTrue(shouldBlockCompressedOffload(fmt(MimeTypes.AUDIO_DTS_HD, 2), isTv = false))
        assertTrue(shouldBlockCompressedOffload(fmt(MimeTypes.AUDIO_FLAC, 6), isTv = false))
        assertTrue(shouldBlockCompressedOffload(fmt("audio/mp4", 2, codecs = "ec+3"), isTv = false))
        assertTrue(shouldBlockCompressedOffload(fmt("audio/mp4", 2, codecs = "mlpa"), isTv = false))
        assertTrue(shouldBlockCompressedOffload(fmt("audio/mp4", 2, codecs = "dtsx"), isTv = false))
    }
}
