package tv.prism.playback

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@androidx.annotation.OptIn(UnstableApi::class)
class PlayerAudioBadgesTest {

    @Test
    fun `parses Dolby Atmos JOC and multichannel bitrate honestly`() {
        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_E_AC3_JOC)
            .setCodecs("ec+3")
            .setSampleRate(48000)
            .setChannelCount(6)
            .setAverageBitrate(768_000)
            .build()

        val facts = extractAudioStreamFacts(format)
        assertTrue(facts.streamLabel.contains("E-AC-3 JOC"))
        assertTrue(facts.streamLabel.contains("768 kbps"))

        val badges = buildPlayerAudioBadges(
            facts = facts,
            routeLabel = "HDMI eARC",
            qualityFallback = "atmos"
        )
        assertEquals("E-AC-3 JOC 768 kbps", badges.primary)
        val labels = badges.tags.map { it.label }
        assertTrue(labels.contains("Dolby Atmos 音轨"))
        assertTrue(labels.contains("5.1"))
        assertTrue(labels.contains("eARC"))
        assertEquals(AudioBadgeTone.SPATIAL, badges.tags.first().tone)
    }

    @Test
    fun `parses TrueHD and DTS-X codecs accurately`() {
        val trueHd = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_TRUEHD)
            .setSampleRate(48000)
            .setChannelCount(8)
            .build()
        val trueHdBadges = buildPlayerAudioBadges(extractAudioStreamFacts(trueHd))
        assertEquals("TrueHD 48kHz", trueHdBadges.primary)
        assertTrue(trueHdBadges.tags.any { it.label == "Dolby TrueHD" && it.tone == AudioBadgeTone.SPATIAL })
        assertTrue(trueHdBadges.tags.any { it.label == "7.1" })

        val dtsX = Format.Builder()
            .setSampleMimeType("audio/vnd.dts.uhd;profile=p2")
            .setSampleRate(48000)
            .setChannelCount(6)
            .build()
        val dtsXBadges = buildPlayerAudioBadges(extractAudioStreamFacts(dtsX))
        assertTrue(dtsXBadges.tags.any { it.label == "DTS:X 音轨" && it.tone == AudioBadgeTone.SPATIAL })
    }

    @Test
    fun `FLAC 24-96 shows Hi-Res, Float32 DSP, eARC, and explicit catalog bitrate without inventing Atmos`() {
        val flac = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_FLAC)
            .setPcmEncoding(C.ENCODING_PCM_24BIT)
            .setSampleRate(96000)
            .setChannelCount(2)
            .build()
        val catalog = JSONObject().put("bitrate", 2840)

        val badges = buildPlayerAudioBadges(
            facts = extractAudioStreamFacts(flac),
            catalogSpec = catalog,
            auraMode = "DSP",
            dspFloatActive = true,
            routeLabel = "HDMI eARC",
            qualityFallback = "super"
        )

        assertEquals("FLAC 24/96", badges.primary)
        val labels = badges.tags.map { it.label }
        assertTrue(labels.contains("Hi-Res"))
        assertTrue(labels.contains("登记 2840 kbps"))
        assertTrue(labels.contains("Float32 DSP"))
        assertTrue(labels.contains("eARC"))
        assertFalse(labels.any { it.contains("Atmos") || it.contains("DTS") })
    }
}
