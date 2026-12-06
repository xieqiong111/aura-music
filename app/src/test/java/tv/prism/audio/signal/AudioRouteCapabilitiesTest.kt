package tv.prism.audio.signal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioRouteCapabilitiesTest {

    @Test
    fun `eARC report identifies Atmos TrueHD DTS-HD MA DTS-X and multichannel hi-res PCM`() {
        val report = AudioRouteCapabilities.buildReport(
            routeType = AudioRouteCapabilities.TYPE_HDMI_EARC,
            rawEncodings = setOf(
                AudioRouteCapabilities.ENC_E_AC3_JOC,
                AudioRouteCapabilities.ENC_DOLBY_TRUEHD,
                AudioRouteCapabilities.ENC_DOLBY_MAT,
                AudioRouteCapabilities.ENC_DTS,
                AudioRouteCapabilities.ENC_DTS_HD,
                AudioRouteCapabilities.ENC_DTS_HD_MA,
                AudioRouteCapabilities.ENC_DTS_UHD_P2,
                AudioRouteCapabilities.ENC_PCM_FLOAT,
                AudioRouteCapabilities.ENC_PCM_24BIT_PACKED
            ),
            pcmChannelCounts = intArrayOf(2, 6, 8),
            pcmSampleRates = intArrayOf(48000, 96000, 192000),
            querySource = "API33+ DirectProfiles"
        )

        assertTrue(report.isEarc)
        assertFalse(report.isArc)
        assertEquals("HDMI eARC", report.routeTypeLabel)
        assertEquals(8, report.maxPcmChannels)
        assertEquals(192000, report.maxPcmSampleRateHz)
        assertTrue(FormatCapability.DOLBY_ATMOS_DDP in report.supportedFormats)
        assertTrue(FormatCapability.DOLBY_TRUEHD in report.supportedFormats)
        assertTrue(FormatCapability.DOLBY_MAT in report.supportedFormats)
        assertTrue(FormatCapability.DTS_HD in report.supportedFormats)
        assertTrue(FormatCapability.DTS_HD_MA in report.supportedFormats)
        assertTrue(FormatCapability.DTS_X in report.supportedFormats)
        assertTrue(FormatCapability.PCM_FLOAT in report.supportedFormats)
        assertTrue(FormatCapability.PCM_24BIT in report.supportedFormats)

        val summary = report.formatSummary()
        assertTrue(summary.contains("HDMI eARC"))
        assertTrue(summary.contains("8 声道"))
        assertTrue(summary.contains("192000 Hz"))
        assertTrue(summary.contains("不等于功放最终解码呈现"))
        assertFalse("eARC must not display standard ARC warning", summary.contains("标准 HDMI ARC"))
    }

    @Test
    fun `standard HDMI ARC report explicitly warns about lossless TrueHD and multichannel PCM bandwidth limits`() {
        val report = AudioRouteCapabilities.buildReport(
            routeType = AudioRouteCapabilities.TYPE_HDMI_ARC,
            rawEncodings = setOf(
                AudioRouteCapabilities.ENC_AC3,
                AudioRouteCapabilities.ENC_E_AC3,
                AudioRouteCapabilities.ENC_E_AC3_JOC,
                AudioRouteCapabilities.ENC_PCM_16BIT
            ),
            pcmChannelCounts = intArrayOf(2),
            pcmSampleRates = intArrayOf(48000),
            querySource = "AudioDeviceInfo.encodings"
        )

        assertFalse(report.isEarc)
        assertTrue(report.isArc)
        assertEquals(2, report.maxPcmChannels)
        val summary = report.formatSummary()
        assertTrue(summary.contains("HDMI ARC"))
        assertTrue(summary.contains("标准 HDMI ARC"))
        assertTrue(summary.contains("需 eARC"))
    }
}
