package tv.prism.playback

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.prism.audio.signal.AudioRouteCapabilities

@androidx.annotation.OptIn(UnstableApi::class)
class PlayerAudioBadgesTest {

    @Test
    fun `parses Dolby Atmos JOC into cover emblem and clean bitrate channels output tags`() {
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
            runtime = AuraBadgeRuntime(
                routeLabel = "HDMI eARC",
                outputPassthrough = true,
            ),
            qualityFallback = "atmos",
        )
        assertEquals("E-AC-3 JOC", badges.primary)
        assertEquals("Dolby Atmos", badges.dolbyCoverBadge)
        assertEquals(listOf("768 kbps", "5.1", "源码直通"), badges.tags.map { it.label })
        assertTrue(badges.tags.all { it.tone == AudioBadgeTone.NEUTRAL })
    }

    @Test
    fun `parses Dolby codecs onto cover badge while DTS-X stays without Dolby emblem`() {
        val trueHd = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_TRUEHD)
            .setSampleRate(48000)
            .setChannelCount(8)
            .build()
        val trueHdBadges = buildPlayerAudioBadges(extractAudioStreamFacts(trueHd))
        assertEquals("TrueHD", trueHdBadges.primary)
        assertEquals("Dolby TrueHD", trueHdBadges.dolbyCoverBadge)
        assertEquals(listOf("7.1"), trueHdBadges.tags.map { it.label })

        val eac3 = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_E_AC3).setChannelCount(6).build()
        assertEquals("Dolby Digital+", buildPlayerAudioBadges(extractAudioStreamFacts(eac3)).dolbyCoverBadge)

        val ac3 = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AC3).setChannelCount(6).build()
        assertEquals("Dolby Audio", buildPlayerAudioBadges(extractAudioStreamFacts(ac3)).dolbyCoverBadge)

        val ac4 = Format.Builder().setSampleMimeType("audio/ac4").setChannelCount(6).build()
        assertEquals("Dolby AC-4", buildPlayerAudioBadges(extractAudioStreamFacts(ac4)).dolbyCoverBadge)

        val dtsX = Format.Builder()
            .setSampleMimeType("audio/vnd.dts.uhd;profile=p2")
            .setSampleRate(48000)
            .setChannelCount(6)
            .build()
        val dtsXBadges = buildPlayerAudioBadges(extractAudioStreamFacts(dtsX))
        assertEquals("DTS:X", dtsXBadges.primary)
        assertNull(dtsXBadges.dolbyCoverBadge)
        assertEquals(listOf("5.1"), dtsXBadges.tags.map { it.label })
    }

    @Test
    fun `FLAC 24-96 shows concise bitrate channels and Float32 DSP without Hi-Res or Dolby clutter`() {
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
        assertNull(badges.dolbyCoverBadge)
        val labels = badges.tags.map { it.label }
        assertEquals(listOf("登记 2840 kbps", "2.0", "Float32 DSP"), labels)
        assertFalse(labels.any { it.contains("Hi-Res") || it.contains("Atmos") || it.contains("eARC") })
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
        assertNull(badges.dolbyCoverBadge)
        assertEquals(listOf("约 2840 kbps", "2.0", "Float32 DSP"), badges.tags.map { it.label })
    }

    @Test
    fun `passthrough output shows direct bitstream without eARC prefix or Float32 DSP and Dolby MAT sets cover emblem`() {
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
        assertEquals("DTS-HD MA", badges.primary)
        assertNull(badges.dolbyCoverBadge)
        assertEquals(listOf("3600 kbps", "7.1", "源码直通"), badges.tags.map { it.label })
        assertFalse(badges.tags.any { it.label == "Float32 DSP" || it.label.contains("eARC") })

        val dolbyMatBadges = buildPlayerAudioBadges(
            facts = AudioStreamFacts(sampleMime = MimeTypes.AUDIO_RAW, sampleRateHz = 48000, channelCount = 8, pcmEncoding = C.ENCODING_PCM_24BIT),
            runtime = AuraBadgeRuntime(
                routeLabel = "HDMI eARC",
                outputEncoding = AudioRouteCapabilities.ENC_DOLBY_MAT,
                outputPassthrough = true,
            ),
        )
        assertEquals("Dolby Atmos", dolbyMatBadges.dolbyCoverBadge)
        assertEquals(listOf("7.1", "源码直通"), dolbyMatBadges.tags.map { it.label })

        val pcmBadges = buildPlayerAudioBadges(
            facts = AudioStreamFacts(sampleMime = MimeTypes.AUDIO_FLAC, sampleRateHz = 48000, channelCount = 2, pcmEncoding = C.ENCODING_PCM_24BIT),
            runtime = AuraBadgeRuntime(
                mode = "PURE",
                routeLabel = "HDMI eARC",
                outputEncoding = C.ENCODING_PCM_24BIT,
                outputPassthrough = false,
            ),
        )
        assertEquals(listOf("2.0", "PCM 输出"), pcmBadges.tags.map { it.label })
        assertFalse(pcmBadges.tags.any { it.label.contains("eARC") || it.label.contains("HDMI") })
    }

    @Test
    fun `parses ALAC WAV APE and DSD cleanly with zero spatial or Hi-Res clutter`() {
        val formats = listOf(
            "audio/alac" to "ALAC 24/96",
            "audio/wav" to "WAV 24/88.2",
            "audio/x-ape" to "APE 16/44.1",
            "audio/dsf" to "DSD 2822.4kHz",
        )
        val rates = listOf(96000, 88200, 44100, 2_822_400)
        val pcms = listOf(C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_16BIT, C.ENCODING_INVALID)

        formats.forEachIndexed { idx, (mime, expectedPrimary) ->
            val fmt = Format.Builder()
                .setSampleMimeType(mime)
                .setSampleRate(rates[idx])
                .setChannelCount(2)
                .setPcmEncoding(pcms[idx])
                .build()
            val badges = buildPlayerAudioBadges(extractAudioStreamFacts(fmt))
            assertEquals(expectedPrimary, badges.primary)
            assertNull(badges.dolbyCoverBadge)
            assertEquals(listOf("2.0"), badges.tags.map { it.label })
            assertTrue(badges.tags.all { it.tone == AudioBadgeTone.NEUTRAL })
        }
    }
}
