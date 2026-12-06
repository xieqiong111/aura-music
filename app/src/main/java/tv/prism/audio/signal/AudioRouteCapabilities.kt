package tv.prism.audio.signal

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioProfile
import android.os.Build

internal enum class FormatCapability(val label: String) {
    DOLBY_ATMOS_DDP("Dolby Atmos (E-AC-3 JOC)"),
    DOLBY_TRUEHD("Dolby TrueHD"),
    DOLBY_MAT("Dolby MAT"),
    DOLBY_DDP("Dolby Digital+ (E-AC-3)"),
    DOLBY_AC3("Dolby Digital (AC-3)"),
    DOLBY_AC4("Dolby AC-4"),
    DTS("DTS"),
    DTS_HD("DTS-HD"),
    DTS_HD_MA("DTS-HD MA"),
    DTS_X("DTS:X / DTS-UHD"),
    IEC61937("IEC 61937 封装直通"),
    PCM_FLOAT("PCM Float32"),
    PCM_24BIT("PCM 24-bit"),
    PCM_32BIT("PCM 32-bit")
}

internal data class RouteCapabilityReport(
    val routeTypeLabel: String,
    val isEarc: Boolean,
    val isArc: Boolean,
    val querySource: String,
    val supportedFormats: Set<FormatCapability>,
    val maxPcmChannels: Int,
    val maxPcmSampleRateHz: Int
) {
    fun formatSummary(): String {
        if (querySource == "不可用" && supportedFormats.isEmpty() && maxPcmChannels <= 0) {
            return "未知（当前未连接到可查询路由或系统未公开音频能力）"
        }
        val spatialAndBitstream = supportedFormats.filter {
            it !in PCM_FORMATS
        }.joinToString(" / ") { it.label }
        val hiResPcm = supportedFormats.filter {
            it in PCM_FORMATS
        }.joinToString(" / ") { it.label }
        val pcmDesc = buildString {
            append(if (maxPcmChannels > 0) "多声道/PCM 声明最高 $maxPcmChannels 声道" else "PCM 声道上限未知")
            if (maxPcmSampleRateHz > 0) append(" · 最高 $maxPcmSampleRateHz Hz")
            if (hiResPcm.isNotEmpty()) append(" [$hiResPcm]")
        }
        return buildString {
            append("$routeTypeLabel（$querySource）：")
            append(if (spatialAndBitstream.isNotEmpty()) spatialAndBitstream else "未声明空间音频/源码直通编码")
            append("；$pcmDesc")
            if (isArc && !isEarc) {
                append("。注：标准 HDMI ARC 通常无法直通 TrueHD / DTS-HD MA 或 >2 声道未压缩 PCM（需 eARC）。")
            }
            append("（系统 EDID/AudioProfile 声明，不等于功放最终解码呈现）")
        }
    }

    private companion object {
        val PCM_FORMATS = setOf(
            FormatCapability.PCM_FLOAT,
            FormatCapability.PCM_24BIT,
            FormatCapability.PCM_32BIT
        )
    }
}

internal object AudioRouteCapabilities {
    const val TYPE_BUILTIN_SPEAKER = 2
    const val TYPE_WIRED_HEADSET = 3
    const val TYPE_WIRED_HEADPHONES = 4
    const val TYPE_BLUETOOTH_A2DP = 8
    const val TYPE_HDMI = 9
    const val TYPE_HDMI_ARC = 10
    const val TYPE_USB_DEVICE = 11
    const val TYPE_USB_ACCESSORY = 12
    const val TYPE_USB_HEADSET = 22
    const val TYPE_BLE_HEADSET = 26
    const val TYPE_BLE_SPEAKER = 27
    const val TYPE_HDMI_EARC = 29

    const val ENC_PCM_16BIT = 2
    const val ENC_PCM_8BIT = 3
    const val ENC_PCM_FLOAT = 4
    const val ENC_AC3 = 5
    const val ENC_E_AC3 = 6
    const val ENC_DTS = 7
    const val ENC_DTS_HD = 8
    const val ENC_IEC61937 = 13
    const val ENC_DOLBY_TRUEHD = 14
    const val ENC_AC4 = 17
    const val ENC_E_AC3_JOC = 18
    const val ENC_DOLBY_MAT = 19
    const val ENC_PCM_24BIT_PACKED = 21
    const val ENC_PCM_32BIT = 22
    const val ENC_DTS_UHD_P1 = 27
    const val ENC_DTS_HD_MA = 29
    const val ENC_DTS_UHD_P2 = 30

    private val LINEAR_PCM_ENCODINGS = setOf(
        1, // ENCODING_DEFAULT
        ENC_PCM_16BIT,
        ENC_PCM_8BIT,
        ENC_PCM_FLOAT,
        ENC_PCM_24BIT_PACKED,
        ENC_PCM_32BIT
    )

    fun routeTypeLabel(type: Int?): String = when (type) {
        null -> "未知（未播放或系统未报告）"
        TYPE_BUILTIN_SPEAKER -> "内置扬声器"
        TYPE_HDMI -> "HDMI"
        TYPE_HDMI_ARC -> "HDMI ARC"
        TYPE_HDMI_EARC -> "HDMI eARC"
        TYPE_USB_DEVICE, TYPE_USB_HEADSET, TYPE_USB_ACCESSORY -> "USB 音频"
        TYPE_BLUETOOTH_A2DP, TYPE_BLE_HEADSET, TYPE_BLE_SPEAKER -> "蓝牙音频"
        TYPE_WIRED_HEADSET, TYPE_WIRED_HEADPHONES -> "有线耳机"
        else -> "系统输出类型 $type"
    }

    fun buildReport(
        routeType: Int?,
        rawEncodings: Set<Int>,
        pcmChannelCounts: IntArray,
        pcmSampleRates: IntArray,
        querySource: String
    ): RouteCapabilityReport {
        val supported = linkedSetOf<FormatCapability>()
        for (enc in rawEncodings) {
            when (enc) {
                ENC_E_AC3_JOC -> supported += FormatCapability.DOLBY_ATMOS_DDP
                ENC_DOLBY_TRUEHD -> supported += FormatCapability.DOLBY_TRUEHD
                ENC_DOLBY_MAT -> supported += FormatCapability.DOLBY_MAT
                ENC_E_AC3 -> supported += FormatCapability.DOLBY_DDP
                ENC_AC3 -> supported += FormatCapability.DOLBY_AC3
                ENC_AC4 -> supported += FormatCapability.DOLBY_AC4
                ENC_DTS -> supported += FormatCapability.DTS
                ENC_DTS_HD -> supported += FormatCapability.DTS_HD
                ENC_DTS_HD_MA -> supported += FormatCapability.DTS_HD_MA
                ENC_DTS_UHD_P1, ENC_DTS_UHD_P2 -> supported += FormatCapability.DTS_X
                ENC_IEC61937 -> supported += FormatCapability.IEC61937
                ENC_PCM_FLOAT -> supported += FormatCapability.PCM_FLOAT
                ENC_PCM_24BIT_PACKED -> supported += FormatCapability.PCM_24BIT
                ENC_PCM_32BIT -> supported += FormatCapability.PCM_32BIT
            }
        }
        val maxChannels = pcmChannelCounts.maxOrNull() ?: 0
        val maxRate = pcmSampleRates.maxOrNull() ?: 0
        return RouteCapabilityReport(
            routeTypeLabel = routeTypeLabel(routeType),
            isEarc = routeType == TYPE_HDMI_EARC,
            isArc = routeType == TYPE_HDMI_ARC,
            querySource = querySource,
            supportedFormats = supported,
            maxPcmChannels = maxChannels,
            maxPcmSampleRateHz = maxRate
        )
    }

    fun inspect(
        context: Context,
        attrs: AudioAttributes,
        routed: AudioDeviceInfo?
    ): RouteCapabilityReport {
        val encodings = linkedSetOf<Int>()
        val channelCounts = mutableListOf<Int>()
        val sampleRates = mutableListOf<Int>()
        val querySources = mutableListOf<String>()

        if (Build.VERSION.SDK_INT >= 33) {
            val am = context.getSystemService(AudioManager::class.java)
            val direct = runCatching { am?.getDirectProfilesForAttributes(attrs) }.getOrNull().orEmpty()
            if (direct.isNotEmpty()) {
                querySources += "API33+ DirectProfiles"
                collectProfiles(direct, encodings, channelCounts, sampleRates)
            }
        }

        if (routed != null && Build.VERSION.SDK_INT >= 31) {
            val profiles = runCatching { routed.audioProfiles }.getOrNull().orEmpty()
            if (profiles.isNotEmpty()) {
                querySources += "AudioDeviceInfo.audioProfiles"
                collectProfiles(profiles, encodings, channelCounts, sampleRates)
            }
        }

        if (routed != null) {
            val legacyEnc = runCatching { routed.encodings }.getOrNull()
            if (legacyEnc != null && legacyEnc.isNotEmpty()) {
                if (querySources.isEmpty()) querySources += "AudioDeviceInfo.encodings"
                legacyEnc.forEach { encodings += it }
            }
            val legacyChannels = runCatching { routed.channelCounts }.getOrNull()
            if (legacyChannels != null && legacyChannels.isNotEmpty()) {
                legacyChannels.forEach { if (it > 0) channelCounts += it }
            }
            val legacyRates = runCatching { routed.sampleRates }.getOrNull()
            if (legacyRates != null && legacyRates.isNotEmpty()) {
                legacyRates.forEach { if (it > 0) sampleRates += it }
            }
        }

        val sourceLabel = if (querySources.isEmpty()) "不可用" else querySources.distinct().joinToString(" + ")
        return buildReport(
            routeType = routed?.type,
            rawEncodings = encodings,
            pcmChannelCounts = channelCounts.toIntArray(),
            pcmSampleRates = sampleRates.toIntArray(),
            querySource = sourceLabel
        )
    }

    private fun collectProfiles(
        profiles: List<AudioProfile>,
        encodings: MutableSet<Int>,
        channelCounts: MutableList<Int>,
        sampleRates: MutableList<Int>
    ) {
        if (Build.VERSION.SDK_INT < 31) return
        for (profile in profiles) {
            val fmt = profile.format
            encodings += fmt
            if (fmt in LINEAR_PCM_ENCODINGS) {
                profile.channelMasks.forEach { mask ->
                    val count = if (Build.VERSION.SDK_INT >= 31) {
                        Integer.bitCount(mask)
                    } else {
                        2
                    }
                    if (count > 0) channelCounts += count
                }
                profile.sampleRates.forEach { rate ->
                    if (rate > 0) sampleRates += rate
                }
            }
        }
    }
}
