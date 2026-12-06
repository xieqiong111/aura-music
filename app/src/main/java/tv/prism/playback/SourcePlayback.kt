package tv.prism.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import org.json.JSONObject
import java.math.BigDecimal
import java.util.Locale
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import kotlin.math.roundToInt
import tv.prism.audio.signal.AudioRouteCapabilities
import tv.prism.library.Song
import tv.prism.sources.Plugin

private val bitrateQualityPattern = Regex("^(\\d+)k$", RegexOption.IGNORE_CASE)

private fun audioBitrateKbps(tier: String): Int? =
    bitrateQualityPattern.matchEntire(tier.trim())?.groupValues?.get(1)?.toIntOrNull()

/** Source tier names describe the provider's offer, not a certification of the decoded stream. */
internal fun audioQualityLabel(tier: String): String = when (val key = tier.trim().lowercase(Locale.ROOT)) {
    "low" -> "流畅"
    "standard" -> "标准"
    "high" -> "高品质"
    "super" -> "无损优先"
    "flac" -> "无损 FLAC"
    "flac24bit" -> "24-bit 无损"
    "hires" -> "Hi-Res 高解析"
    "dolby" -> "Dolby 杜比"
    "atmos" -> "Atmos 全景声"
    "atmos_plus" -> "Atmos+ 增强档"
    "master" -> "母带（音源档位）"
    "mgg" -> "OGG 音质"
    else -> audioBitrateKbps(key)?.let { "$it kbps" } ?: tier
}

private fun codecLabelForMime(sampleMimeType: String, codecsValue: String): String? {
    val mime = sampleMimeType.trim().lowercase(Locale.ROOT)
    val codecs = codecsValue.trim().lowercase(Locale.ROOT)
    return when {
        mime == "audio/flac" -> "FLAC"
        mime == "audio/alac" -> "ALAC"
        mime == "audio/x-wav" || mime == "audio/wav" -> "WAV"
        mime == "audio/ape" || mime == "audio/x-ape" -> "APE"
        mime == "audio/dsf" || mime == "audio/dff" || mime == "audio/dsd" -> "DSD"
        mime == "audio/mpeg" -> "MP3"
        mime == "audio/mp4a-latm" -> "AAC"
        mime == "audio/opus" -> "Opus"
        mime == "audio/vorbis" -> "Vorbis"
        mime == "audio/raw" -> "PCM"
        mime == "audio/ac3" -> "AC-3"
        mime == "audio/eac3-joc" || codecs.contains("ec+3") -> "E-AC-3 JOC"
        mime == "audio/eac3" -> "E-AC-3"
        mime == "audio/ac4" -> "AC-4"
        mime == "audio/true-hd" || mime == "audio/truehd" -> "TrueHD"
        mime == "audio/vnd.dts.uhd;profile=p2" -> "DTS-UHD P2"
        mime == "audio/vnd.dts.uhd" -> "DTS-UHD"
        mime == "audio/vnd.dts.hd;profile=ma" -> "DTS-HD MA"
        mime == "audio/vnd.dts.hd;profile=lbr" -> "DTS-HD LBR"
        mime == "audio/vnd.dts.hd" || mime.startsWith("audio/vnd.dts.hd") -> "DTS-HD"
        mime == "audio/vnd.dts" -> "DTS"
        else -> mime.removePrefix("audio/").uppercase(Locale.ROOT).takeIf { it.isNotBlank() }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun pcmDepthLabel(encoding: Int): String? = when (encoding) {
    C.ENCODING_PCM_8BIT -> "8-bit"
    C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> "16-bit"
    C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> "24-bit"
    C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN -> "32-bit"
    C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_FLOAT_BIG_ENDIAN -> "32-bit float"
    else -> null
}

private fun formatStreamLabelParts(
    sampleMimeType: String,
    codecsValue: String,
    pcmEncoding: Int,
    sampleRateHz: Int,
    channelCount: Int,
    bitrateBps: Int,
): String {
    val codec = codecLabelForMime(sampleMimeType, codecsValue)
    val depth = pcmDepthLabel(pcmEncoding)
    val rate = sampleRateHz.takeIf { it > 0 }?.let { BigDecimal.valueOf(it.toLong(), 3).stripTrailingZeros().toPlainString() + " kHz" }
    val channels = when (channelCount) {
        1 -> "单声道"
        2 -> "双声道"
        in 3..Int.MAX_VALUE -> "$channelCount 声道"
        else -> null
    }
    val bitrate = bitrateBps.takeIf { it >= 500 }?.let { "${(it.toLong() + 500L) / 1000L} kbps" }
    return listOfNotNull(codec, depth, rate, channels, bitrate).joinToString(" · ")
}

/** Parsed input-track parameters. These do not describe the TV's resampled/output format. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun audioStreamLabel(format: Format): String = formatStreamLabelParts(
    sampleMimeType = format.sampleMimeType.orEmpty(),
    codecsValue = format.codecs.orEmpty(),
    pcmEncoding = format.pcmEncoding,
    sampleRateHz = format.sampleRate,
    channelCount = format.channelCount,
    bitrateBps = format.bitrate.takeIf { it >= 500 } ?: format.averageBitrate.coerceAtLeast(0),
)

/** Compact audiophile badge derived from [audioStreamLabel] for the player pill (e.g. "FLAC 24/96", "MP3 320 kbps"). */
internal fun audioStreamBadge(streamLabel: String): String {
    if (streamLabel.isBlank()) return ""
    val parts = streamLabel.split(" · ").map { it.trim() }.filter { it.isNotEmpty() }
    val codec = parts.firstOrNull() ?: return ""
    val depth = parts.firstOrNull { it.endsWith("-bit") || it.contains("-bit ") }
        ?.substringBefore("-bit")
    val khz = parts.firstOrNull { it.endsWith(" kHz") }?.removeSuffix(" kHz")
    val kbps = parts.firstOrNull { it.endsWith(" kbps") }?.removeSuffix(" kbps")
    return when {
        depth != null && khz != null -> "$codec $depth/$khz"
        kbps != null -> "$codec $kbps kbps"
        khz != null -> "$codec ${khz}kHz"
        else -> codec
    }
}

internal enum class AudioBadgeTone { SPATIAL, HIRES, NEUTRAL }
internal data class AudioBadgeChip(val label: String, val tone: AudioBadgeTone = AudioBadgeTone.NEUTRAL)
internal data class PlayerAudioBadges(val primary: String, val tags: List<AudioBadgeChip> = emptyList())

internal data class AudioStreamFacts(
    val streamLabel: String = "",
    val sampleMime: String = "",
    val codecs: String = "",
    val sampleRateHz: Int = 0,
    val channelCount: Int = 0,
    val bitrateBps: Int = 0,
    val pcmEncoding: Int = 0,
)

internal data class AuraBadgeRuntime(
    val mode: String = "",
    val dspFloatActive: Boolean = false,
    val routeLabel: String = "",
    val sourceMime: String = "",
    val sourceCodecs: String = "",
    val sourceSampleRateHz: Int = 0,
    val sourceChannelCount: Int = 0,
    val sourceBitrateBps: Int = 0,
    val sourcePcmEncoding: Int = 0,
    val decodedPcmEncoding: Int = 0,
    val outputEncoding: Int = 0,
    val outputPassthrough: Boolean = false,
    val outputOffload: Boolean = false,
)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun extractAudioStreamFacts(format: Format): AudioStreamFacts = AudioStreamFacts(
    streamLabel = audioStreamLabel(format),
    sampleMime = format.sampleMimeType.orEmpty(),
    codecs = format.codecs.orEmpty(),
    sampleRateHz = format.sampleRate.coerceAtLeast(0),
    channelCount = format.channelCount.coerceAtLeast(0),
    bitrateBps = format.bitrate.takeIf { it >= 500 } ?: format.averageBitrate.coerceAtLeast(0),
    pcmEncoding = format.pcmEncoding,
)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun isHiResPcmEncoding(encoding: Int): Boolean = encoding in setOf(
    C.ENCODING_PCM_24BIT,
    C.ENCODING_PCM_24BIT_BIG_ENDIAN,
    C.ENCODING_PCM_32BIT,
    C.ENCODING_PCM_32BIT_BIG_ENDIAN,
    C.ENCODING_PCM_FLOAT,
    C.ENCODING_PCM_FLOAT_BIG_ENDIAN,
)

internal fun formatMergedStreamLabel(facts: AudioStreamFacts, runtime: AuraBadgeRuntime): String {
    val mime = facts.sampleMime.ifBlank { runtime.sourceMime }
    val codecs = facts.codecs.ifBlank { runtime.sourceCodecs }
    val rate = facts.sampleRateHz.takeIf { it > 0 } ?: runtime.sourceSampleRateHz
    val channels = facts.channelCount.takeIf { it > 0 } ?: runtime.sourceChannelCount
    val bitrate = facts.bitrateBps.takeIf { it >= 500 } ?: runtime.sourceBitrateBps
    val pcm = facts.pcmEncoding.takeIf { it > 0 }
        ?: runtime.sourcePcmEncoding.takeIf { it > 0 }
        ?: runtime.decodedPcmEncoding.takeIf { it > 0 }
        ?: 0
    return formatStreamLabelParts(mime, codecs, pcm, rate, channels, bitrate).ifBlank { facts.streamLabel }
}

/** Builds honest playback badges strictly from parsed Media3 [Format], optional FnMusic catalog metadata, and Aura output state. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun buildPlayerAudioBadges(
    facts: AudioStreamFacts,
    catalogSpec: JSONObject? = null,
    auraMode: String = "",
    dspFloatActive: Boolean = false,
    routeLabel: String = "",
    qualityFallback: String = "",
    runtime: AuraBadgeRuntime = AuraBadgeRuntime(),
    durationSeconds: Double = 0.0,
): PlayerAudioBadges {
    val rawMime = facts.sampleMime.ifBlank { runtime.sourceMime }.trim()
    val rawCodecs = facts.codecs.ifBlank { runtime.sourceCodecs }.trim()
    val mime = rawMime.lowercase(Locale.ROOT)
    val codecs = rawCodecs.lowercase(Locale.ROOT)
    val effectiveRate = facts.sampleRateHz.takeIf { it > 0 } ?: runtime.sourceSampleRateHz
    val effectiveChannels = facts.channelCount.takeIf { it > 0 } ?: runtime.sourceChannelCount
    val effectiveBitrateBps = facts.bitrateBps.takeIf { it >= 500 } ?: runtime.sourceBitrateBps
    val effectivePcm = facts.pcmEncoding.takeIf { it > 0 }
        ?: runtime.sourcePcmEncoding.takeIf { it > 0 }
        ?: runtime.decodedPcmEncoding.takeIf { it > 0 }
        ?: 0
    val effectiveMode = auraMode.ifBlank { runtime.mode }
    val effectiveDspFloat = dspFloatActive || runtime.dspFloatActive
    val effectiveRoute = routeLabel.ifBlank { runtime.routeLabel }

    val mergedLabel = formatStreamLabelParts(rawMime, rawCodecs, effectivePcm, effectiveRate, effectiveChannels, effectiveBitrateBps)
    val basePrimary = audioStreamBadge(facts.streamLabel)
    val mergedPrimary = audioStreamBadge(mergedLabel)
    val effectiveCodec = codecLabelForMime(rawMime, rawCodecs)
    val depthOnly = pcmDepthLabel(effectivePcm)?.substringBefore("-bit")
    val khzOnly = effectiveRate.takeIf { it > 0 }?.let { BigDecimal.valueOf(it.toLong(), 3).stripTrailingZeros().toPlainString() }
    val losslessCodecs = setOf("FLAC", "ALAC", "PCM", "WAV", "APE")

    val primary = when {
        basePrimary.isNotBlank() && effectiveCodec in losslessCodecs && depthOnly != null && khzOnly != null && !basePrimary.contains("/") ->
            "$effectiveCodec $depthOnly/$khzOnly"
        basePrimary.isNotBlank() -> basePrimary
        mergedPrimary.isNotBlank() -> mergedPrimary
        else -> audioQualityLabel(qualityFallback)
    }

    val chips = mutableListOf<AudioBadgeChip>()

    fun addChip(label: String, tone: AudioBadgeTone) {
        if (label.isNotBlank() && chips.none { it.label == label } && chips.size < 5) {
            chips += AudioBadgeChip(label, tone)
        }
    }

    // 1. Track-level Dolby / DTS / object-audio markers (never inferred from filenames).
    when {
        mime == "audio/eac3-joc" || codecs.contains("ec+3") ->
            addChip("Dolby Atmos 音轨", AudioBadgeTone.SPATIAL)
        mime == "audio/true-hd" || mime == "audio/truehd" ->
            addChip("Dolby TrueHD", AudioBadgeTone.SPATIAL)
        mime == "audio/vnd.dts.uhd;profile=p2" ->
            addChip("DTS:X 音轨", AudioBadgeTone.SPATIAL)
        mime == "audio/vnd.dts.uhd" ->
            addChip("DTS:X", AudioBadgeTone.SPATIAL)
        mime == "audio/vnd.dts.hd;profile=ma" || runtime.outputEncoding == AudioRouteCapabilities.ENC_DTS_HD_MA ->
            addChip("DTS-HD MA", AudioBadgeTone.SPATIAL)
        mime == "audio/vnd.dts.hd" || mime.startsWith("audio/vnd.dts.hd") ->
            addChip("DTS-HD", AudioBadgeTone.SPATIAL)
        mime == "audio/vnd.dts" ->
            addChip("DTS", AudioBadgeTone.SPATIAL)
        mime == "audio/ac4" ->
            addChip("Dolby AC-4", AudioBadgeTone.SPATIAL)
        mime == "audio/eac3" ->
            addChip("Dolby DD+", AudioBadgeTone.SPATIAL)
        mime == "audio/ac3" ->
            addChip("Dolby AC-3", AudioBadgeTone.SPATIAL)
        runtime.outputEncoding == AudioRouteCapabilities.ENC_DOLBY_MAT ->
            addChip("Dolby MAT", AudioBadgeTone.SPATIAL)
    }

    // 2. Real parsed Hi-Res indicator (> 48 kHz, >= 24-bit/Float PCM, or DSD).
    val isDsd = mime in setOf("audio/dsf", "audio/dff", "audio/dsd")
    if (effectiveRate > 48_000 || isHiResPcmEncoding(effectivePcm) || isDsd) {
        addChip("Hi-Res", AudioBadgeTone.HIRES)
    }

    // 3. Bitrate badge (real Media3 stream bitrate first; else FnMusic catalog bitrate; else verified size/duration estimate).
    if (!primary.contains("kbps")) {
        if (effectiveBitrateBps >= 500) {
            val kbps = (effectiveBitrateBps.toLong() + 500L) / 1000L
            addChip("$kbps kbps", AudioBadgeTone.NEUTRAL)
        } else if (catalogSpec != null) {
            val rawCatalogBitrate = catalogSpec.optLong("bitrate", 0L)
            if (rawCatalogBitrate > 0L) {
                val kbps = if (rawCatalogBitrate < 10_000L) rawCatalogBitrate else (rawCatalogBitrate + 500L) / 1000L
                if (kbps > 0L) addChip("登记 $kbps kbps", AudioBadgeTone.NEUTRAL)
            } else {
                val sizeBytes = catalogSpec.optLong("size", 0L)
                if (sizeBytes > 0L && durationSeconds > 1.0) {
                    val estKbps = ((sizeBytes * 8.0) / durationSeconds / 1000.0).roundToInt()
                    if (estKbps in 16..50_000) {
                        addChip("约 $estKbps kbps", AudioBadgeTone.NEUTRAL)
                    }
                }
            }
        }
    }

    // 4. Multichannel track badge.
    when {
        effectiveChannels == 6 -> addChip("5.1", AudioBadgeTone.NEUTRAL)
        effectiveChannels == 8 -> addChip("7.1", AudioBadgeTone.NEUTRAL)
        effectiveChannels > 2 -> addChip("${effectiveChannels}声道", AudioBadgeTone.NEUTRAL)
    }

    // 5. Verified app output / eARC route badges.
    when {
        runtime.outputPassthrough -> addChip("源码直通", AudioBadgeTone.NEUTRAL)
        effectiveMode == "DSP" && effectiveDspFloat -> addChip("Float32 DSP", AudioBadgeTone.NEUTRAL)
        runtime.outputOffload -> addChip("Offload", AudioBadgeTone.NEUTRAL)
    }
    if (effectiveRoute == "HDMI eARC") {
        addChip("eARC", AudioBadgeTone.NEUTRAL)
    }

    return PlayerAudioBadges(primary = primary, tags = chips)
}

data class VideoQualityOption(val key: String, val label: String, val height: Int = 0)

data class VideoSource(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val backupUrls: List<String> = emptyList(),
    val quality: String = "",
    val availableQualities: List<VideoQualityOption> = emptyList(),
    val sizeBytes: Long = 0L,
    val audioUrl: String = "",
    val backupAudioUrls: List<String> = emptyList(),
)

data class MvRemoteState(
    val playing: Boolean,
    val advancing: Boolean,
    val position: Long,
    val duration: Long,
    val seekable: Boolean,
    val buffering: Boolean,
    val ended: Boolean,
    val quality: String,
    val loopOne: Boolean,
    val speed: Float,
    val fillScreen: Boolean,
    val canPrev: Boolean,
    val canNext: Boolean,
    val error: String = "",
)

class MvRemoteSession(
    val read: () -> MvRemoteState,
    val togglePlay: () -> Unit,
    val seekTo: (Long) -> Unit,
    val stepBy: (Long) -> Unit,
    val prevOrRewind: () -> Unit,
    val nextOrForward: () -> Unit,
    val restart: () -> Unit,
    val toggleLoop: () -> Unit,
    val cycleSpeed: () -> Unit,
    val toggleFill: () -> Unit,
)

internal class UnsupportedAudioEncryptionException(message: String = "此音质采用的加密格式暂不支持") : IllegalStateException(message)

internal const val QMC_EKEY_EXTRA = "prism.qmc2.ekey"

internal const val CENC_KEY_EXTRA = "prism.cenc.key"

private val clearKeyAvailable by lazy {
    // FrameworkMediaDrm uses the common PSSH UUID for ClearKey before API 27.
    val uuid = if (android.os.Build.VERSION.SDK_INT < 27) androidx.media3.common.C.COMMON_PSSH_UUID
        else androidx.media3.common.C.CLEARKEY_UUID
    runCatching { android.media.MediaDrm.isCryptoSchemeSupported(uuid) }.getOrDefault(false)
}

internal fun requireSupportedAudioEncryption(source: JSONObject) {
    val cek = source.opt("cek") as? String
    val key = source.opt("ekey") as? String
    if (!cek.isNullOrBlank()) {
        if (!key.isNullOrBlank()) throw UnsupportedAudioEncryptionException("音源同时返回了两种加密密钥")
        clearKeyValue(cek)
        if (!clearKeyAvailable) throw UnsupportedAudioEncryptionException("此设备不支持 ClearKey，请尝试其他音质或音源")
    }
    if (key.isNullOrBlank()) return
    try { Qmc2Cipher.fromEkey(key) }
    catch (e: IllegalArgumentException) { throw QmcDecryptionException("加密音频密钥无效或无法识别") }
}

fun sourceHeaders(result: JSONObject): Map<String, String> = buildMap {
    result.optJSONObject("headers")?.let { headers ->
        headers.keys().forEach { key ->
            val value = headers.optString(key)
            if (key.matches(Regex("[!#\\$%&'*+.^_`|~0-9A-Za-z-]+")) && !value.contains('\n') && !value.contains('\r')) put(key, value)
        }
    }
    result.optString("userAgent").takeIf { it.isNotBlank() && !it.contains('\n') && !it.contains('\r') }?.let { put("User-Agent", it) }
}

internal fun songMediaMetadata(
    song: Song,
    artwork: Uri? = null,
    extras: Bundle? = null,
): MediaMetadata = MediaMetadata.Builder()
    .setTitle(song.title)
    .setArtist(song.artist)
    .apply {
        song.album.trim().takeIf { it.isNotEmpty() }?.let(::setAlbumTitle)
        if (artwork != null) setArtworkUri(artwork)
        if (extras != null) setExtras(extras)
    }
    .build()

internal fun audioMediaItem(song: Song, source: JSONObject): MediaItem {
    requireSupportedAudioEncryption(source)
    val uri = Uri.parse(source.optString("url"))
    require(uri.scheme in listOf("http", "https") && !uri.host.isNullOrBlank()) { "插件返回了无效播放地址" }
    val headers = Bundle().apply { sourceHeaders(source).forEach { (key, value) -> putString(key, value) } }
    val artwork = Uri.parse(song.artwork).takeIf { it.scheme in listOf("http", "https") }
    val ekey = (source.opt("ekey") as? String)?.takeIf { it.isNotBlank() }
    val extras = Bundle().apply {
        putBundle("headers", headers)
        // Only forward bounded public, numeric metadata; never copy a raw library object to a session.
        if(uri.host=="aura-fnmusic.invalid") song.data.optJSONObject("fnSource")?.let { spec ->
            for(k in listOf("size","sampleRate","bitDepth","channel","bitrate")) {
                val value=spec.optLong(k,-1); if(value>0) putLong("auraLib_"+k, value)
            }
        }
        ekey?.let { putString(QMC_EKEY_EXTRA, it) }
        (source.opt("cek") as? String)?.takeIf { it.isNotBlank() }?.let { putString(CENC_KEY_EXTRA, it) }
    }
    val metadata = songMediaMetadata(song, artwork = artwork, extras = extras)
    val builder = MediaItem.Builder().setUri(uri).setMediaMetadata(metadata)
    if (ekey != null) when (uri.lastPathSegment?.substringAfterLast('.')?.lowercase()) {
        "mflac", "mflac0" -> builder.setMimeType("audio/flac")
        "mgg", "mgg0", "mgg1" -> builder.setMimeType("audio/ogg")
        "mmp3" -> builder.setMimeType("audio/mpeg")
    }
    return builder.build()
}

internal fun videoQualityRank(label: String): Int {
    val key = label.trim().lowercase(Locale.ROOT)
    if (key.isEmpty()) return 0
    Regex("(\\d{3,4})\\s*[x*]\\s*(\\d{3,4})").find(key)?.let { match ->
        val w = match.groupValues[1].toIntOrNull() ?: 0
        val h = match.groupValues[2].toIntOrNull() ?: 0
        val shortEdge = minOf(w, h)
        if (shortEdge > 0) return shortEdge
    }
    return when {
        key.contains("8k") || key.contains("4320") -> 4320
        key.contains("4k") || key.contains("uhd") || key.contains("2160") || key.contains("原画") || key.contains("臻彩") -> 2160
        key.contains("2k") || key.contains("qhd") || key.contains("1440") -> 1440
        key.contains("1080p60") || key.contains("1080p+") || key == "116" || key == "120" -> if (key == "120") 2160 else 1081
        key.contains("fhd") || key.contains("1080") || key in setOf("high", "super", "hd_high", "sq", "blue", "bluray", "蓝光", "超清", "极清", "50", "80", "112") -> 1080
        key.contains("720") || key in setOf("hd", "hq", "standard", "高清", "40", "64") -> 720
        key.contains("480") || key in setOf("sd", "标清", "30", "32") -> 480
        key.contains("360") || key in setOf("ld", "low", "流畅", "16", "20") -> 360
        key.contains("240") || key == "10" -> 240
        else -> {
            val num = Regex("^(\\d{3,4})p?$").find(key)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: return 0
            num.coerceIn(0, 4320)
        }
    }
}

internal fun mvQualityLabel(raw: String, height: Int = 0): String {
    val clean = raw.trim()
    val rank = if (height > 0) height else videoQualityRank(clean)
    return when {
        rank >= 4320 -> "8K"
        rank >= 2160 -> "4K"
        rank >= 1440 -> "2K"
        rank >= 1080 -> "1080p"
        rank >= 720 -> "720p"
        rank >= 480 -> "480p"
        rank >= 360 -> "360p"
        rank >= 240 -> "240p"
        rank > 0 -> "${rank}p"
        clean.isNotBlank() -> clean
        else -> ""
    }
}

internal fun pluginVideoQualities(metadata: JSONObject): List<VideoQualityOption> {
    val arr = metadata.optJSONArray("supportedVideoQualities") ?: return emptyList()
    return (0 until arr.length()).mapNotNull { i ->
        when (val entry = arr.opt(i)) {
            is JSONObject -> {
                val key = entry.optString("key").trim()
                val labelRaw = entry.optString("label").ifBlank { key }
                val h = entry.optInt("height", 0)
                if (key.isBlank()) null else VideoQualityOption(key, mvQualityLabel(labelRaw, h).ifBlank { key }, if (h > 0) h else videoQualityRank(key))
            }
            is String -> entry.trim().takeIf { it.isNotBlank() }?.let { k ->
                VideoQualityOption(k, mvQualityLabel(k), videoQualityRank(k))
            }
            else -> null
        }
    }.distinctBy { it.key.lowercase(Locale.ROOT) }.sortedBy { if (it.height > 0) it.height else videoQualityRank(it.key) }
}

private fun validVideoUrl(raw: String?): String? {
    val url = raw?.trim().orEmpty()
    if (url.isBlank()) return null
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
    return if (uri.scheme in listOf("http", "https") && !uri.host.isNullOrBlank() && uri.userInfo == null) url else null
}

private data class MvStreamCandidate(
    val url: String,
    val key: String,
    val resRank: Int,
    val bitrateKbps: Int,
    val sizeBytes: Long = 0L,
)

fun videoSource(
    result: Any?,
    declaredQualities: List<VideoQualityOption> = emptyList(),
    requestedQuality: String = "",
): VideoSource? {
    val root = result as? JSONObject ?: return null
    val obj = root.optJSONObject("data")?.takeIf {
        root.optString("url").isBlank() &&
            root.optJSONObject("urls") == null &&
            root.optJSONObject("qualities") == null &&
            root.optJSONObject("brs") == null &&
            root.optJSONArray("sources") == null
    } ?: root
    val candidates = mutableListOf<MvStreamCandidate>()
    for (mapKey in listOf("urls", "qualities", "brs")) {
        val map = obj.optJSONObject(mapKey) ?: continue
        map.keys().forEach { qualityKey ->
            val value = map.opt(qualityKey)
            val candidateUrl = when (value) {
                is String -> validVideoUrl(value)
                is JSONObject -> validVideoUrl(value.optString("url"))
                else -> null
            }
            if (candidateUrl != null) {
                val resRank = maxOf(
                    videoQualityRank(qualityKey),
                    if (value is JSONObject) maxOf(
                        value.optInt("height", 0),
                        videoQualityRank(value.optString("resolution").ifBlank { value.optString("quality") }),
                    ) else 0,
                )
                val brRaw = if (value is JSONObject) maxOf(value.optInt("bitrate", 0), value.optInt("br", 0)) else 0
                val brKbps = if (brRaw >= 20_000) brRaw / 1000 else brRaw
                val sz = if (value is JSONObject) maxOf(value.optLong("size", 0L), value.optLong("fileSize", 0L)) else 0L
                candidates += MvStreamCandidate(candidateUrl, qualityKey, resRank, brKbps, sz)
            }
        }
    }
    obj.optJSONArray("sources")?.let { arr ->
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val candidateUrl = validVideoUrl(item.optString("url")) ?: continue
            val brRaw = maxOf(item.optInt("bitrate", 0), item.optInt("br", 0), item.optInt("bps", 0))
            val brKbps = if (brRaw >= 20_000) brRaw / 1000 else brRaw
            val sz = maxOf(item.optLong("size", 0L), item.optLong("fileSize", 0L))
            val qLabel = item.optString("videoQuality")
                .ifBlank { item.optString("quality") }
                .ifBlank { item.optString("resolution") }
                .ifBlank { item.optString("label") }
                .ifBlank { item.optString("definition") }
                .ifBlank { item.optString("name") }
            val resRank = maxOf(item.optInt("height", 0), item.optInt("resolution", 0), videoQualityRank(qLabel))
            candidates += MvStreamCandidate(candidateUrl, qLabel.ifBlank { if (resRank > 0) "${resRank}p" else "" }, resRank, brKbps, sz)
        }
    }
    val chosen = if (candidates.isNotEmpty()) {
        val reqRank = if (requestedQuality.isNotBlank()) videoQualityRank(requestedQuality) else 0
        if (reqRank > 0) {
            val atOrBelow = candidates.filter { it.resRank in 1..reqRank }
            (atOrBelow.maxWithOrNull(compareBy<MvStreamCandidate> { it.resRank }.thenBy { it.bitrateKbps })
                ?: candidates.minWithOrNull(compareBy<MvStreamCandidate> { if (it.resRank > 0) it.resRank else Int.MAX_VALUE }.thenBy { it.bitrateKbps }))
        } else {
            candidates.maxWithOrNull(compareBy<MvStreamCandidate> { it.resRank }.thenBy { it.bitrateKbps })
        }
    } else null

    val url = chosen?.url ?: validVideoUrl(obj.optString("url")) ?: return null
    val headers = sourceHeaders(obj).ifEmpty { sourceHeaders(root) }
    val backupUrls = buildList {
        val arr = obj.optJSONArray("backupUrls") ?: root.optJSONArray("backupUrls")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                validVideoUrl(arr.optString(i))?.takeIf { it != url && it !in this }?.let(::add)
            }
        }
    }
    val reportedList = obj.optJSONArray("availableVideoQualities") ?: root.optJSONArray("availableVideoQualities")
    val parsedAvailable = if (reportedList != null) {
        (0 until reportedList.length()).mapNotNull { i ->
            when (val entry = reportedList.opt(i)) {
                is JSONObject -> {
                    val key = entry.optString("key").trim()
                    if (key.isBlank()) null else {
                        val h = entry.optInt("height", 0).let { if (it > 0) it else videoQualityRank(key) }
                        val label = mvQualityLabel(entry.optString("label").ifBlank { key }, h)
                        VideoQualityOption(key, label, h)
                    }
                }
                is String -> entry.trim().takeIf { it.isNotBlank() }?.let { key ->
                    val h = videoQualityRank(key)
                    VideoQualityOption(key, mvQualityLabel(key, h), h)
                }
                else -> null
            }
        }.ifEmpty { declaredQualities }
    } else if (candidates.size > 1) {
        candidates.mapNotNull { cand ->
            val k = cand.key.trim().takeIf { it.isNotBlank() } ?: return@mapNotNull null
            VideoQualityOption(k, mvQualityLabel(k, cand.resRank), cand.resRank)
        }
    } else declaredQualities

    val qualities = parsedAvailable
        .distinctBy { it.key.lowercase(Locale.ROOT) }
        .sortedBy { if (it.height > 0) it.height else videoQualityRank(it.key) }

    val objHeight = obj.optInt("height", 0)
    val rawQuality = obj.optString("videoQuality")
        .ifBlank { obj.optString("quality") }
        .ifBlank { chosen?.key.orEmpty() }
    val activeKey = qualities.firstOrNull {
        rawQuality.isNotBlank() && it.key.equals(rawQuality, ignoreCase = true)
    }?.key ?: qualities.firstOrNull {
        objHeight > 0 && it.height == objHeight
    }?.key ?: rawQuality.ifBlank {
        if (objHeight > 0) "${objHeight}p" else {
            // Many MusicFree plugins accept `getMvSource(item, quality)` and return `{ url }`
            // without echoing `quality`; retain the requested key so stepping down tiers tracks position.
            qualities.firstOrNull {
                requestedQuality.isNotBlank() && it.key.equals(requestedQuality, ignoreCase = true)
            }?.key ?: requestedQuality
        }
    }
    val sizeBytes = chosen?.sizeBytes?.takeIf { it > 0L }
        ?: maxOf(obj.optLong("size", 0L), obj.optLong("fileSize", 0L), root.optLong("size", 0L), root.optLong("fileSize", 0L))
            .coerceAtLeast(0L)
    val audioUrl = validVideoUrl(obj.optString("audioUrl"))
        ?: validVideoUrl(root.optString("audioUrl"))
        .orEmpty()
    val backupAudioUrls = buildList {
        val arr = obj.optJSONArray("backupAudioUrls") ?: root.optJSONArray("backupAudioUrls")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                validVideoUrl(arr.optString(i))?.takeIf { it != audioUrl && it !in this }?.let(::add)
            }
        }
    }

    return VideoSource(url, headers, backupUrls, activeKey, qualities, sizeBytes, audioUrl, backupAudioUrls)
}

internal fun formatMediaBytes(bytes: Long): String = when {
    bytes <= 0L -> ""
    bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}

/** Real decoded video parameters + progressive stream size / bitrate for MV inspection. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun videoStreamLabel(
    format: Format?,
    videoWidth: Int,
    videoHeight: Int,
    streamBytes: Long,
    durationMs: Long,
): String {
    val w = videoWidth.takeIf { it > 0 } ?: format?.width?.takeIf { it > 0 } ?: 0
    val h = videoHeight.takeIf { it > 0 } ?: format?.height?.takeIf { it > 0 } ?: 0
    val resolution = if (w > 0 && h > 0) "${w}×${h}" else null
    val mime = format?.sampleMimeType.orEmpty()
    val codec = when (mime) {
        "video/avc" -> "AVC"
        "video/hevc" -> "HEVC"
        "video/vp9", "video/x-vnd.on2.vp9" -> "VP9"
        "video/av01" -> "AV1"
        "video/mp4v-es" -> "MPEG-4"
        else -> mime.removePrefix("video/").uppercase(Locale.ROOT).takeIf { it.isNotBlank() }
    }
    val fps = format?.frameRate?.takeIf { it > 0f && it.isFinite() }?.let { rate ->
        val rounded = kotlin.math.round(rate * 10f) / 10f
        if (kotlin.math.abs(rounded - kotlin.math.round(rounded)) < 0.05f) "${kotlin.math.round(rounded).toInt()}fps"
        else String.format(Locale.US, "%.1ffps", rounded)
    }
    val sizeText = formatMediaBytes(streamBytes).takeIf { it.isNotBlank() }
    val bps = format?.bitrate?.takeIf { it > 0 }?.toLong()
        ?: if (streamBytes > 0L && durationMs >= 5_000L) (streamBytes * 8_000L) / durationMs else null
    val rateText = bps?.takeIf { it > 0L }?.let { bitsPerSec ->
        if (bitsPerSec >= 1_000_000L) String.format(Locale.US, "%.1f Mbps", bitsPerSec / 1_000_000.0)
        else "${bitsPerSec / 1_000L} kbps"
    }
    return listOfNotNull(resolution, codec, fps, sizeText, rateText).joinToString(" · ")
}

private val standardQualityOrder = listOf("low", "standard", "high", "super")

/** Ranking hint for sorting plugin-declared tiers without filtering out custom keys. */
private fun knownAudioQualityRank(tier: String): Int? = when (tier) {
    "mgg" -> 40
    "low" -> 100
    "standard" -> 200
    "high" -> 300
    "super" -> 400
    "flac" -> 1000
    "flac24bit" -> 1100
    "hires" -> 1200
    "dolby" -> 1300
    "atmos" -> 1400
    "atmos_plus" -> 1500
    "master" -> 1600
    else -> audioBitrateKbps(tier)
}

/** Sort known tiers ascending while preserving unknown custom tiers near their declared position. */
private fun rankQualities(keys: List<String>): List<String> {
    val clean = keys.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.distinct()
    if (clean.size <= 1) return clean
    var anchor = 0
    val keyed = clean.mapIndexed { index, key ->
        val rank = knownAudioQualityRank(key)
        if (rank != null) anchor = rank
        Triple(key, rank ?: anchor, index)
    }
    return keyed.sortedWith(compareBy<Triple<String, Int, Int>> { it.second }.thenBy { it.third }).map { it.first }
}

private fun declaredQualities(plugin: Plugin): List<String> {
    val declared = plugin.metadata.optJSONArray("supportedQualities") ?: return emptyList()
    return (0 until declared.length())
        .map { declared.optString(it).trim().lowercase(Locale.ROOT) }
        .filter { it.isNotBlank() }
        .distinct()
}

private fun songQualities(song: Song): List<String> =
    song.data.optJSONObject("qualities")?.let { q ->
        q.keys().asSequence().map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.distinct().toList()
    }.orEmpty()

/** The plugin's whole ladder, rung by rung, whether or not this song answers each one. The
    menu needs the list it did not get to pick from: a tier that is missing entirely reads as
    "this source has one quality", while a tier shown as unavailable reads as a fact. */
fun qualityLadder(plugin: Plugin, song: Song): List<String> {
    val supported = declaredQualities(plugin)
    return if (supported.isNotEmpty()) rankQualities(supported) else qualityOptions(plugin, song)
}

fun qualityOptions(plugin: Plugin, song: Song): List<String> {
    val supported = declaredQualities(plugin)
    val actual = songQualities(song)
    if (supported.isNotEmpty()) {
        if (actual.isNotEmpty()) {
            val actualSet = actual.toSet()
            val narrowed = supported.filter { it in actualSet }
            if (narrowed.isNotEmpty()) return rankQualities(narrowed)
        }
        return rankQualities(supported)
    }
    return if (actual.isNotEmpty()) rankQualities(actual) else standardQualityOrder
}

fun qualityAttempts(options: List<String>, preferred: String): List<String> {
    if (options.isEmpty()) return emptyList()
    val wanted = preferred.trim().lowercase(Locale.ROOT)
    val standardIndex = standardQualityOrder.indexOf(wanted)
    val index = options.indexOf(wanted).takeIf { it >= 0 } ?: if (standardIndex >= 0) {
        when (wanted) {
            "low" -> 0
            "standard" -> options.indexOfFirst { (audioBitrateKbps(it) ?: -1) in 128..192 }
                .takeIf { it >= 0 }
                ?: options.indexOfFirst { (audioBitrateKbps(it) ?: Int.MAX_VALUE) <= 320 }.coerceAtLeast(0)
            "high" -> options.indexOfLast { (audioBitrateKbps(it) ?: Int.MAX_VALUE) <= 320 }
                .takeIf { it >= 0 } ?: options.lastIndex
            else -> options.lastIndex
        }
    } else options.lastIndex
    val ladder = options.take(index + 1).reversed().toMutableList()
    /* Standard is MusicFree's baseline: a plugin may implement only that one tier (the NetEase
       and Kuwo plugins do) and still play fine. Stopping the ladder at 流畅 would otherwise turn
       "prefer a smaller stream" into "this song cannot be played". */
    if (ladder.none { it == "standard" } && "standard" in options) ladder += "standard"
    return ladder
}

internal const val DEFAULT_MEDIA_SOURCE_MAX_AGE_SECONDS = 600L

internal sealed class MediaCacheTtl {
    data object NoStore : MediaCacheTtl()
    data object Permanent : MediaCacheTtl()
    data class Finite(val ttlMs: Long) : MediaCacheTtl()
}

/**
 * Official MusicFree IMediaSourceResult.maxAge semantics (in seconds):
 * - maxAge > 0: cache for maxAge seconds;
 * - maxAge == 0: do not cache (always re-fetch);
 * - maxAge < 0 (e.g. -1): cache permanently until force refresh / plugin source or variables change;
 * - maxAge omitted / non-numeric / non-finite: default TTL 600 seconds (10 minutes).
 */
internal fun resolveMediaSourceCacheTtl(source: JSONObject): MediaCacheTtl {
    val seconds = (source.opt("maxAge") as? Number)?.toDouble()?.takeIf { it.isFinite() }
        ?: return MediaCacheTtl.Finite(DEFAULT_MEDIA_SOURCE_MAX_AGE_SECONDS * 1_000L)
    return when {
        seconds < 0.0 -> MediaCacheTtl.Permanent
        seconds == 0.0 -> MediaCacheTtl.NoStore
        else -> {
            val ms = (seconds * 1_000.0).toLong()
            if (ms <= 0L) MediaCacheTtl.NoStore else MediaCacheTtl.Finite(ms)
        }
    }
}

/** Caches resolved URLs, not audio. Script/configuration changes naturally select a new key. */
internal class MediaSourceCache(private val directory: File) {
    private val mutex = Mutex()
    private val revisions = mutableMapOf<String, Long>()

    private fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }

    // Hash restored plugin IDs as well as cache identities so neither can introduce path segments.
    private fun file(plugin: Plugin, song: Song, quality: String): File {
        val identity = listOf(plugin.id, plugin.source, plugin.variables.toString(), song.key, quality).joinToString("\u0000")
        return File(directory, "${digest(plugin.id)}-${digest(identity)}.json")
    }

    suspend fun revision(pluginId: String): Long = mutex.withLock { revisions[pluginId] ?: 0L }

    /** Invalidate pending writes before deleting this plugin's cached URLs. */
    suspend fun clearFor(pluginId: String) = mutex.withLock {
        require(pluginId.isNotBlank()) { "未选择音源" }
        revisions[pluginId] = (revisions[pluginId] ?: 0L) + 1L
        withContext(Dispatchers.IO) {
            val files = directory.listFiles()
            check(files != null || !directory.exists()) { "无法读取播放地址缓存" }
            val prefix = "${digest(pluginId)}-"
            files.orEmpty().filter { it.name.startsWith(prefix) }.forEach {
                AtomicFile(it).delete()
                check(!it.exists()) { "无法清除播放地址缓存" }
            }
        }
    }

    suspend fun remove(plugin: Plugin, song: Song, quality: String) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val path = file(plugin, song, quality)
            if (path.exists()) AtomicFile(path).delete()
        }
    }

    suspend fun read(
        plugin: Plugin,
        song: Song,
        quality: String,
        nowMs: Long = System.currentTimeMillis(),
    ): JSONObject? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val path = file(plugin, song, quality)
            if (!path.exists()) return@withContext null
            val parsed = runCatching {
                JSONObject(AtomicFile(path).openRead().bufferedReader().use { it.readText() })
            }.getOrNull()
            if (parsed == null || parsed.optInt("v", 0) != ENVELOPE_VERSION || !parsed.has("expiresAt")) {
                // Purge unreadable or legacy pre-maxAge entries so deprecated cacheControl:'cache' entries do not persist.
                runCatching { AtomicFile(path).delete() }
                return@withContext null
            }
            val expiresAt = parsed.optLong("expiresAt", 0L)
            if (expiresAt >= 0L && nowMs >= expiresAt) {
                runCatching { AtomicFile(path).delete() }
                return@withContext null
            }
            val source = parsed.optJSONObject("source")?.takeIf { it.optString("url").isNotBlank() }
            if (source == null) {
                runCatching { AtomicFile(path).delete() }
            }
            source
        }
    }

    suspend fun write(
        plugin: Plugin,
        song: Song,
        quality: String,
        source: JSONObject,
        revision: Long,
        expiresAtMs: Long,
    ) = mutex.withLock {
        if (revision != (revisions[plugin.id] ?: 0L)) return@withLock
        withContext(Dispatchers.IO) {
            if (source.optString("url").isBlank()) return@withContext
            val envelope = JSONObject()
                .put("v", ENVELOPE_VERSION)
                .put("expiresAt", expiresAtMs)
                .put("source", source)
            val bytes = envelope.toString().toByteArray(Charsets.UTF_8)
            if (bytes.size > 64 * 1024) return@withContext
            check(directory.isDirectory || directory.mkdirs()) { "无法创建播放地址缓存" }
            val atomic = AtomicFile(file(plugin, song, quality))
            val output = atomic.startWrite()
            try { output.write(bytes); atomic.finishWrite(output) }
            catch (e: Exception) { atomic.failWrite(output); throw e }
            directory.listFiles()?.filter { it.extension == "json" }?.sortedByDescending { it.lastModified() }
                ?.drop(128)?.forEach { AtomicFile(it).delete() }
        }
    }

    companion object {
        private const val ENVELOPE_VERSION = 2
    }
}
