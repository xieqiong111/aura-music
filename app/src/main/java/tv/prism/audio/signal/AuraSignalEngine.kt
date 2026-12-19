@file:Suppress("DEPRECATION")
package tv.prism.audio.signal

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRouting
import android.media.AudioTrack
import android.media.MediaCodecList
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences
import androidx.media3.common.Tracks
import androidx.media3.common.util.Util
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioOffloadSupport
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioOffloadSupportProvider
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import tv.prism.audio.dsp.AuraAudioProcessor
import tv.prism.audio.dsp.WavImpulse
import java.lang.ref.WeakReference
import java.util.Locale

private val BLOCKED_OFFLOAD_MIMES = blockedOffloadMimes()

@androidx.annotation.OptIn(UnstableApi::class)
private fun blockedOffloadMimes() = setOf(
    MimeTypes.AUDIO_AC3,
    MimeTypes.AUDIO_E_AC3,
    MimeTypes.AUDIO_E_AC3_JOC,
    MimeTypes.AUDIO_AC4,
    MimeTypes.AUDIO_TRUEHD,
    MimeTypes.AUDIO_DTS,
    MimeTypes.AUDIO_DTS_HD,
    MimeTypes.AUDIO_DTS_EXPRESS,
    MimeTypes.AUDIO_DTS_X,
    "audio/truehd",
)
private val BLOCKED_OFFLOAD_CODEC_TOKENS = listOf("ec+3", "ec-3", "ac-3", "ac-4", "mlpa", "dtsh", "dtsx")

@androidx.annotation.OptIn(UnstableApi::class)
internal fun shouldEnableSinkFloatOutput(hasDsp: Boolean, isTv: Boolean): Boolean = hasDsp || !isTv

/**
 * Blocks compressed audio offload on AC-powered TVs and for multi-channel / spatial bitstreams
 * whose HAL offload path frequently stalls or jitters. HDMI/eARC passthrough uses OUTPUT_MODE_PASSTHROUGH
 * and is unaffected.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal fun shouldBlockCompressedOffload(format: Format, isTv: Boolean): Boolean {
    if (isTv) return true
    if (format.channelCount > 2) return true
    val mime = format.sampleMimeType?.lowercase(Locale.ROOT).orEmpty()
    if (mime in BLOCKED_OFFLOAD_MIMES) return true
    val codecs = format.codecs?.lowercase(Locale.ROOT).orEmpty()
    return BLOCKED_OFFLOAD_CODEC_TOKENS.any { codecs.contains(it) }
}

/** One instance per ExoPlayer lifetime. Select the DSP policy before Media3 chooses a renderer. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class AuraSignalEngine(private val context: Context, initial: AuraSettings, impulse: WavImpulse?) {
    private val isTvDevice: Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION ||
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    @Volatile private var routeCacheGen = 0
    @Volatile private var cachedRouteCapKey: Triple<Int?, Int?, Int>? = null
    @Volatile private var cachedRouteCapReport: RouteCapabilityReport? = null
    var config = initial
        private set
    private val dsp = if (initial.mode == AuraMode.DSP) AuraAudioProcessor(true) else null
    private var tags: Map<String,String> = emptyMap()
    private var sourceId: String? = null
    private var publicError: String? = null
    private var decoder: String? = null
    private var codecType = "未知"
    private var classifiedName: String? = null
    @Volatile private var track=WeakReference<AudioTrack>(null)
    @Volatile private var output: AudioSink.AudioTrackConfig? = null
    @Volatile private var sinkInput: Format? = null
    @Volatile private var dspOutputFormat: Format? = null
    @Volatile private var dspFloatActive: Boolean = false
    @Volatile private var routingListener: Any? = null
    @Volatile var onRoutingEvent: (() -> Unit)? = null
    private val attrs = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()

    init { apply(initial, impulse) }

    fun apply(next: AuraSettings, ir: WavImpulse?) {
        check(next.mode == config.mode)
        val preset = if(next.eqBypass) tv.prism.audio.dsp.DspPreset.flat() else next.preset()
        val g=SignalFacts.gain(tags,next.replay)
        dsp?.setConfiguration(preset,next.effects(),g.db,g.peak,true,ir,next.firGain,next.firTrim)
        config = next
    }
    private fun applyGain() {
        val g = SignalFacts.gain(tags,config.replay)
        dsp?.setReplayGain(g.db, g.peak, true)
    }
    fun rendererFactory(): DefaultRenderersFactory = object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(context:Context,enableFloatOutput:Boolean,enableAudioOutputPlaybackParams:Boolean):AudioSink {
            val defaultOffloadProvider = DefaultAudioOffloadSupportProvider(context)
            val builder = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(shouldEnableSinkFloatOutput(dsp != null, isTvDevice))
                .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                .setAudioOffloadSupportProvider { format, audioAttributes ->
                    if (shouldBlockCompressedOffload(format, isTvDevice)) {
                        AudioOffloadSupport.DEFAULT_UNSUPPORTED
                    } else {
                        defaultOffloadProvider.getAudioOffloadSupport(format, audioAttributes)
                    }
                }
                .setAudioTrackProvider { cfg, a, id, ctx ->
                    // Media3 still creates/owns/releases the AudioTrack. We only retain a weak handle.
                    detachRoutingListener(track.get())
                    DefaultAudioSink.AudioTrackProvider.DEFAULT.getAudioTrack(cfg, a, id, ctx).also { created ->
                        track = WeakReference(created)
                        output = cfg
                        attachRoutingListener(created)
                    }
                }
            val inner = builder.build()
            return if (dsp != null) {
                Float32DspAudioSink(inner, dsp) { inputFmt, dspOutFmt, floatActive ->
                    sinkInput = inputFmt
                    dspOutputFormat = dspOutFmt
                    dspFloatActive = floatActive
                }
            } else {
                object : ForwardingAudioSink(inner) {
                    override fun configure(c: AudioSink.AudioSinkConfig) {
                        super.configure(c)
                        sinkInput = c.format
                        dspOutputFormat = null
                        dspFloatActive = false
                    }
                }
            }
        }
    }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
      .setEnableDecoderFallback(true)
      .setMediaCodecSelector { mime, secure, tunneling ->
          val codecs=MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling)
          if (MimeTypes.isAudio(mime)) codecs.sortedBy { !it.hardwareAccelerated } else codecs
      }

    fun attach(player:ExoPlayer) {
        player.trackSelectionParameters=player.trackSelectionParameters.buildUpon()
            .setAudioOffloadPreferences(AudioOffloadPreferences.Builder()
                .setAudioOffloadMode(if(config.mode==AuraMode.PURE && !isTvDevice) AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED else AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED)
                .setIsGaplessSupportRequired(true)
                .build()).build()
        player.addAnalyticsListener(object:AnalyticsListener {
            override fun onAudioDecoderInitialized(e:AnalyticsListener.EventTime,name:String,ts:Long,ms:Long) { decoder=name }
            override fun onAudioDecoderReleased(e:AnalyticsListener.EventTime,name:String) { if(decoder==name) decoder=null }
            override fun onAudioTrackInitialized(e:AnalyticsListener.EventTime,audioTrackConfig:AudioSink.AudioTrackConfig) { output=audioTrackConfig }
            override fun onAudioTrackReleased(e:AnalyticsListener.EventTime,audioTrackConfig:AudioSink.AudioTrackConfig) {
                if (output == audioTrackConfig) {
                    output = null
                    sinkInput = null
                    dspOutputFormat = null
                    dspFloatActive = false
                }
            }
        })
        player.addListener(object:Player.Listener {
            override fun onPlayerError(e: androidx.media3.common.PlaybackException) {
                val phase=when(e.errorCode) {
                    3001,3003 -> "容器无法解析或不受支持"
                    4001,4002,4003,4004,4005 -> "系统解码器未能处理此音轨"
                    5001,5002,5003 -> "当前音频输出初始化或写入失败"
                    in 2000..2999 -> "音源读取失败，不等于设备不支持该格式"
                    else -> "请查阅错误码，原因尚未确定"
                }
                publicError="${e.errorCodeName} · $phase"
            }
            override fun onEvents(p:Player, events:Player.Events) {
                if(events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) || events.contains(Player.EVENT_TRACKS_CHANGED)) {
                    val id=p.currentMediaItem?.mediaId
                    if(id!=sourceId) { publicError=null; tags=emptyMap(); applyGain(); sourceId=id }
                    val formats=listOfNotNull(player.audioFormat ?: audioFormats(p.currentTracks).singleOrNull()); val seen=mutableMapOf<String,String>()
                    for (f in formats) f.metadata?.let { m ->
                        for(i in 0 until m.length()) {
                            val kv=when(val entry=m[i]) {
                                is VorbisComment -> entry.key to entry.value
                                is TextInformationFrame -> entry.description?.let { it to entry.values.firstOrNull().orEmpty() }
                                else->null
                            }
                            kv?.let { (k,v)-> val key=k.uppercase(Locale.ROOT)
                                if(key in RG_KEYS && v.length<=64) seen[key]=v
                            }
                        }
                    }
                    tags=seen; applyGain()
                }
            }
        })
    }
    private fun audioFormats(t:Tracks):List<Format> = t.groups.filter { it.type==C.TRACK_TYPE_AUDIO && it.isSelected }
        .flatMap { g -> (0 until g.length).filter { g.isTrackSelected(it) }.map { g.getTrackFormat(it) } }
    fun invalidateRouteCapabilityCache() {
        routeCacheGen++
    }
    fun release() {
        detachRoutingListener(track.get())
        track.clear()
        onRoutingEvent = null
    }
    private fun attachRoutingListener(audioTrack: AudioTrack) {
        if (Build.VERSION.SDK_INT < 24) return
        val listener = AudioRouting.OnRoutingChangedListener {
            onRoutingEvent?.invoke()
        }
        routingListener = listener
        runCatching {
            audioTrack.addOnRoutingChangedListener(listener, Handler(Looper.getMainLooper()))
        }
    }
    private fun detachRoutingListener(audioTrack: AudioTrack?) {
        val prev = routingListener ?: return
        routingListener = null
        if (Build.VERSION.SDK_INT >= 24 && audioTrack != null && prev is AudioRouting.OnRoutingChangedListener) {
            runCatching { audioTrack.removeOnRoutingChangedListener(prev) }
        }
    }
    fun routed():AudioDeviceInfo?=runCatching { track.get()?.takeIf { it.state==AudioTrack.STATE_INITIALIZED && it.playState==AudioTrack.PLAYSTATE_PLAYING }?.routedDevice }.getOrNull()
        ?: runCatching {
            if (Build.VERSION.SDK_INT >= 28) track.get()?.takeIf { it.state == AudioTrack.STATE_INITIALIZED }?.routedDevice else null
        }.getOrNull()
    fun profileKey(d:AudioDeviceInfo):String {
        val addr=if(Build.VERSION.SDK_INT>=28) runCatching { d.address }.getOrNull().orEmpty() else ""
        // Hash local identity: no MAC, serial number, host or personal device name leaves this process.
        return AuraSettings.hash(("${d.type}:" + addr.ifEmpty { d.productName?.toString().orEmpty() }).toByteArray()).take(28)
    }
    fun snapshot(p:ExoPlayer,wantSpectrum:Boolean):Bundle {
        val source=p.audioFormat ?: audioFormats(p.currentTracks).singleOrNull()
        val currentTrack=track.get()?.takeIf { runCatching { it.state==AudioTrack.STATE_INITIALIZED }.getOrDefault(false) }
        val cfg=if(currentTrack!=null) output else null
        val routed=routed(); val input=sinkInput?.takeIf { source!=null && cfg!=null }
        val decl=if(source!=null && routed!=null) runCatching { AudioCapabilities.getCapabilities(context,attrs,routed).isPassthroughPlaybackSupported(source,attrs) }.getOrNull() else null
        val routeKey = Triple(routed?.id, routed?.type, routeCacheGen)
        val capReport = cachedRouteCapReport?.takeIf { cachedRouteCapKey == routeKey }
            ?: AudioRouteCapabilities.inspect(context, attrs.audioAttributesV21.audioAttributes, routed).also {
                cachedRouteCapKey = routeKey
                cachedRouteCapReport = it
            }
        val name=decoder
        if (classifiedName!=name) {
            classifiedName=name
            codecType=runCatching { if(name==null || Build.VERSION.SDK_INT<29) "未知" else {
                val info=MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.firstOrNull { it.name==name || it.canonicalName==name }
                when { info==null -> "未知"; info.isHardwareAccelerated -> "系统硬件"; info.isSoftwareOnly -> "系统软件"; else -> "系统组件，类型未知" } +
                    if (info?.isVendor==true) " / 厂商" else ""
            } }.getOrDefault("未知")
        }
        val raw=input?.takeIf { it.sampleMimeType==MimeTypes.AUDIO_RAW }
        val isFn=p.currentMediaItem?.localConfiguration?.uri?.host=="aura-fnmusic.invalid"
        val lib = if(isFn) p.currentMediaItem?.mediaMetadata?.extras else null
        fun libraryField(k: String, unit: String):String = lib?.getLong("auraLib_"+k,-1)?.takeIf { it>0 }?.let { "$it $unit" } ?: "未知"
        val mask=cfg?.channelConfig ?: 0
        val meters=dsp?.meters()
        val g=SignalFacts.gain(tags,config.replay)
        val outEncoding=cfg?.encoding ?: C.ENCODING_INVALID
        val path=SignalFacts.trackPath(cfg!=null,Util.isEncodingLinearPcm(outEncoding),outEncoding==AudioFormat.ENCODING_IEC61937,cfg?.offload==true,encoding(outEncoding))
        val req=(config.mode==AuraMode.DSP && config.replay!="OFF")
        val dspPrecisionNote = when {
            dsp == null -> ""
            dspOutputFormat?.pcmEncoding == C.ENCODING_PCM_FLOAT -> "DSP 输出 Float32"
            dspOutputFormat?.pcmEncoding == C.ENCODING_PCM_16BIT -> "DSP 输出 PCM 16-bit（设备/Sink 回退）"
            else -> ""
        }
        val inputSummary = buildString {
            when {
                raw != null -> append("${encoding(raw.pcmEncoding)} / ${hz(raw.sampleRate)} / ${ch(raw.channelCount)}")
                input != null -> append("非 PCM（${input.sampleMimeType ?: encoding(outEncoding)}）")
                else -> append("未知或未产生 PCM")
            }
            if (dspPrecisionNote.isNotEmpty()) append(" · $dspPrecisionNote")
        }
        val reportInput = SignalFacts.FourLayerInput().apply {
            sourceOriginNote = if (isFn) "飞牛原始接口请求；服务端是否转码：未证实" else "当前音源；原始／转码：未知"
            containerMime = source?.containerMimeType ?: "未知"
            sampleMime = source?.sampleMimeType ?: "未知"
            codec = source?.codecs ?: ""
            sourceSpecSummary = "${hz(source?.sampleRate)} / ${ch(source?.channelCount)} / ${bps(source?.averageBitrate)} / ${sourceBits(source)}"
            catalogSummary = if (isFn) "${libraryField("size","B")} / ${libraryField("bitDepth","bit")} / ${libraryField("sampleRate","Hz")} / ${libraryField("channel","声道")}" else ""
            decoderName = name.orEmpty()
            decoderType = if (name != null) codecType else "未知"
            sinkInputSummary = inputSummary
            modeName = config.mode.name
            dspSummary = if (dsp == null) "旁路" else if (config.eqBypass) "PCM 处理（${dspPrecisionNote.ifBlank { "Float32" }}）；EQ 和前级旁路" else "PCM 处理（${dspPrecisionNote.ifBlank { "Float32" }}）；${config.preset().bands.count { it.enabled }} 个有效 EQ 滤波器"
            replayGainSummary = if (!req) "关闭" else if (g.present) "${config.replay} 标签 ${g.db} dB；非扫描结果" else "${config.replay} 标签未提供；不施加增益"
            dspMetersSummary = if (meters != null) {
                val base = if (meters.sampleRate > 0) {
                    "实际 DSP 处理：${encoding(meters.pcmEncoding)} → ${encoding(meters.outputPcmEncoding)} / ${hz(meters.sampleRate)} / ${ch(meters.channels)}\n"
                } else ""
                base + "前级：${if (config.eqBypass) 0.0 else config.preset().preampDb} dB · FIR：${if (meters.firActive) "运行" else if (config.fir.isEmpty()) "关闭" else meters.firReason.ifBlank { "等待 PCM" }} · 峰值/RMS：${"%.3f / %.3f".format(Locale.ROOT, meters.peak, meters.rms)} · 削波计数：${meters.clippedSamples}"
            } else ""
            audioTrackSummary = "$path · ${hz(cfg?.sampleRate)} / ${if (mask == 0) "未知声道" else ch(Integer.bitCount(mask))}"
            sampleRateChangeSummary = if (raw == null || cfg == null || raw.sampleRate <= 0) "未知" else if (raw.sampleRate == cfg.sampleRate) "未观察到" else "是（${raw.sampleRate} → ${cfg.sampleRate} Hz）"
            routeLabel = routeName(routed)
            trackPassthroughSummary = when (decl) { true -> "系统声明可用"; false -> "系统未声明可用"; else -> "未知" }
            routeCapabilitiesSummary = capReport.formatSummary()
            this.publicError = this@AuraSignalEngine.publicError.orEmpty()
        }
        val txt = SignalFacts.formatFourLayerReport(reportInput)
        val liveMeters = if (p.isPlaying && cfg != null && meters != null && meters.sampleRate > 0) meters else null
        return Bundle().apply {
            putString("text",txt); putString("mode",config.mode.name); putString("presetApo",config.preset().toApo())
            putString("replayMode",config.replay); putString("routeLabel",routeName(routed)); putInt("dspRate",meters?.sampleRate ?: 0)
            putInt("dspChannels",meters?.channels ?: 0)
            putString("routeCapabilities", capReport.formatSummary())
            putString("dspInputEncoding", if (meters != null && meters.sampleRate > 0) encoding(meters.pcmEncoding) else "")
            putString("dspOutputEncoding", if (meters != null && meters.sampleRate > 0) encoding(meters.outputPcmEncoding) else "")
            putBoolean("dspFloatActive", dspFloatActive)
            putString("sourceSampleMime", source?.sampleMimeType.orEmpty())
            putString("sourceCodecs", source?.codecs.orEmpty())
            putInt("sourceSampleRate", source?.sampleRate?.coerceAtLeast(0) ?: 0)
            putInt("sourceChannelCount", source?.channelCount?.coerceAtLeast(0) ?: 0)
            putInt("sourceBitrate", source?.bitrate?.takeIf { it >= 500 } ?: source?.averageBitrate?.takeIf { it >= 500 } ?: 0)
            putInt("sourcePcmEncoding", source?.pcmEncoding ?: C.ENCODING_INVALID)
            putInt(
                "decodedPcmEncoding",
                raw?.pcmEncoding?.takeIf { it != C.ENCODING_INVALID && it != 0 }
                    ?: meters?.pcmEncoding?.takeIf { it != C.ENCODING_INVALID && it != 0 }
                    ?: C.ENCODING_INVALID,
            )
            putInt("outputEncoding", outEncoding)
            putBoolean("outputPassthrough", cfg != null && !Util.isEncodingLinearPcm(outEncoding))
            putBoolean("outputOffload", cfg?.offload == true)
            if(liveMeters != null) { putDouble("dspPeak",liveMeters.peak); putDouble("dspRms",liveMeters.rms) }
            putDoubleArray("spectrumDb",if (liveMeters != null && wantSpectrum) dsp?.spectrumDb(32) ?: DoubleArray(0) else DoubleArray(0)); putBoolean("eqBypass",config.eqBypass); putString("effectsJson",config.effectsJson); putString("firSha256",config.fir); putDouble("firGainDb",config.firGain); putInt("firTrimFrames",config.firTrim)
        }
    }
    companion object {
        private val RG_KEYS=setOf("REPLAYGAIN_TRACK_GAIN","REPLAYGAIN_TRACK_PEAK","REPLAYGAIN_ALBUM_GAIN","REPLAYGAIN_ALBUM_PEAK")
        private fun hz(n:Int?)=if(n!=null && n>0) "$n Hz" else "未知采样率"
        private fun ch(n:Int?)=if(n!=null && n>0) "$n 声道" else "未知声道"
        private fun bps(n:Int?)=if(n!=null && n>0) "${n/1000} kbps" else "未知码率"
        private fun sourceBits(f:Format?)=if(f?.sampleMimeType==MimeTypes.AUDIO_RAW && f.pcmEncoding>0) encoding(f.pcmEncoding) else "未知源位深"
        private fun encoding(i:Int)=when(i) {
            C.ENCODING_PCM_8BIT -> "PCM 8-bit"; C.ENCODING_PCM_16BIT -> "PCM 16-bit"
            C.ENCODING_PCM_16BIT_BIG_ENDIAN -> "PCM 16-bit BE"
            C.ENCODING_PCM_24BIT -> "PCM 24-bit"; C.ENCODING_PCM_24BIT_BIG_ENDIAN -> "PCM 24-bit BE"
            C.ENCODING_PCM_32BIT -> "PCM 32-bit"; C.ENCODING_PCM_32BIT_BIG_ENDIAN -> "PCM 32-bit BE"
            C.ENCODING_PCM_FLOAT -> "PCM float"; C.ENCODING_PCM_FLOAT_BIG_ENDIAN -> "PCM float BE"
            C.ENCODING_AC3 -> "AC-3"; C.ENCODING_E_AC3 -> "E-AC-3"; C.ENCODING_E_AC3_JOC -> "E-AC-3 JOC"
            C.ENCODING_DTS -> "DTS"; C.ENCODING_DTS_HD -> "DTS-HD"; C.ENCODING_DOLBY_TRUEHD -> "TrueHD"; C.ENCODING_AC4 -> "AC-4"
            AudioRouteCapabilities.ENC_DOLBY_MAT -> "Dolby MAT"
            AudioRouteCapabilities.ENC_DTS_HD_MA -> "DTS-HD MA"
            AudioRouteCapabilities.ENC_DTS_UHD_P1 -> "DTS-UHD P1"
            AudioRouteCapabilities.ENC_DTS_UHD_P2 -> "DTS-UHD P2"
            C.ENCODING_INVALID -> "未知"; else -> "编码 $i"
        }
        private fun routeName(d:AudioDeviceInfo?) = AudioRouteCapabilities.routeTypeLabel(d?.type)
    }
}
