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
import tv.prism.audio.signal.AudioRouteCapabilities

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

    @Test
    fun `merges decoded PCM depth from AuraBadgeRuntime and estimates bitrate from size and duration`() {
        val flacContainerNoDepth = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_FLAC)
            .setSampleRate(96000)
            .setChannelCount(2)
            .build()
        val catalog = JSONObject().put("size", 71_000_000L)
        val runtime = AuraBadgeRuntime(
            mode = "DSP",
            dspFloatActive = true,
            routeLabel = "HDMI eARC",
            decodedPcmEncoding = C.ENCODING_PCM_24BIT,
            outputEncoding = C.ENCODING_PCM_FLOAT,
        )

        val facts = extractAudioStreamFacts(flacContainerNoDepth)
        val mergedLabel = formatMergedStreamLabel(facts, runtime)
        assertTrue(mergedLabel.contains("FLAC · 24-bit · 96 kHz"))

        val badges = buildPlayerAudioBadges(
            facts = facts,
            catalogSpec = catalog,
            runtime = runtime,
            durationSeconds = 200.0,
        )
        assertEquals("FLAC 24/96", badges.primary)
        val labels = badges.tags.map { it.label }
        assertTrue(labels.contains("Hi-Res"))
        assertTrue(labels.contains("约 2840 kbps"))
        assertTrue(labels.contains("Float32 DSP"))
        assertTrue(labels.contains("eARC"))
    }

    @Test
    fun `passthrough output displays direct bitstream and eARC without Float32 DSP`() {
        val dtsHd = Format.Builder()
            .setSampleMimeType("audio/vnd.dts.hd;profile=ma")
            .setSampleRate(48000)
            .setChannelCount(8)
            .setAverageBitrate(3_600_000)
            .build()
        val badges = buildPlayerAudioBadges(
            facts = extractAudioStreamFacts(dtsHd),
            runtime = AuraBadgeRuntime(
                mode = "SURROUND",
                dspFloatActive = false,
                routeLabel = "HDMI eARC",
                outputEncoding = AudioRouteCapabilities.ENC_DTS_HD_MA,
                outputPassthrough = true,
            ),
        )
        val labels = badges.tags.map { it.label }
        assertTrue(labels.contains("DTS-HD MA"))
        assertTrue(labels.contains("7.1"))
        assertTrue(labels.contains("源码直通"))
        assertTrue(labels.contains("eARC"))
        assertFalse(labels.contains("Float32 DSP"))

        val dolbyMatBadges = buildPlayerAudioBadges(
            facts = AudioStreamFacts(sampleMime = MimeTypes.AUDIO_RAW, sampleRateHz = 48000, channelCount = 8, pcmEncoding = C.ENCODING_PCM_24BIT),
            runtime = AuraBadgeRuntime(
                routeLabel = "HDMI eARC",
                outputEncoding = AudioRouteCapabilities.ENC_DOLBY_MAT,
                outputPassthrough = true,
            ),
        )
        assertTrue(dolbyMatBadges.tags.any { it.label == "Dolby MAT" && it.tone == AudioBadgeTone.SPATIAL })
    }

    @Test
    fun `parses ALAC WAV APE and DSD without false spatial badges`() {
        val formats = listOf(
            Triple("audio/alac", "ALAC 24/96", true),
            Triple("audio/wav", "WAV 24/88.2", true),
            Triple("audio/x-ape", "APE 16/44.1", false),
            Triple("audio/dsf", "DSD 2822.4kHz", true),
        )
        val rates = listOf(96000, 88200, 44100, 2_822_400)
        val pcms = listOf(C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_16BIT, C.ENCODING_INVALID)

        formats.forEachIndexed { idx, (mime, expectedPrimary, expectHiRes) ->
            val fmt = Format.Builder()
                .setSampleMimeType(mime)
                .setSampleRate(rates[idx])
                .setChannelCount(2)
                .setPcmEncoding(pcms[idx])
                .build()
            val badges = buildPlayerAudioBadges(extractAudioStreamFacts(fmt))
            assertEquals(expectedPrimary, badges.primary)
            assertEquals(expectHiRes, badges.tags.any { it.label == "Hi-Res" })
            assertFalse(badges.tags.any { it.tone == AudioBadgeTone.SPATIAL })
        }
    }
}
