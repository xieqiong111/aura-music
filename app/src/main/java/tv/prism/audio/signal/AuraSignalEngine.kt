@file:Suppress("DEPRECATION")
package tv.prism.audio.signal

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodecList
import android.os.Build
import android.os.Bundle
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
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import tv.prism.audio.dsp.AuraAudioProcessor
import tv.prism.audio.dsp.WavImpulse
import java.lang.ref.WeakReference
import java.util.Locale

/** One instance per ExoPlayer lifetime. Select the DSP policy before Media3 chooses a renderer. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class AuraSignalEngine(private val context: Context, initial: AuraSettings, impulse: WavImpulse?) {
    var config = initial
        private set
    private val dsp = if (initial.mode == AuraMode.DSP) AuraAudioProcessor() else null
    private var tags: Map<String,String> = emptyMap()
    private var sourceId: String? = null
    private var publicError: String? = null
    private var decoder: String? = null
    private var codecType = "未知"
    private var classifiedName: String? = null
    @Volatile private var track=WeakReference<AudioTrack>(null)
    @Volatile private var output: AudioSink.AudioTrackConfig? = null
    @Volatile private var sinkInput: Format? = null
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
            val builder = DefaultAudioSink.Builder(context).setEnableFloatOutput(dsp==null)
                .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                .setAudioTrackProvider { cfg, a, id, ctx ->
                    // Media3 still creates/owns/releases the AudioTrack. We only retain a weak handle.
                    DefaultAudioSink.AudioTrackProvider.DEFAULT.getAudioTrack(cfg, a, id, ctx).also {
                        track=WeakReference(it); output=cfg
                    }
                }
            if (dsp!=null) builder.setAudioProcessors(arrayOf(dsp))
            return object: ForwardingAudioSink(builder.build()) {
                override fun supportsFormat(format:Format) = (dsp==null || format.sampleMimeType==MimeTypes.AUDIO_RAW) && super.supportsFormat(format)
                override fun getFormatSupport(format:Format):Int =
                    if(dsp!=null && format.sampleMimeType!=MimeTypes.AUDIO_RAW) AudioSink.SINK_FORMAT_UNSUPPORTED else super.getFormatSupport(format)
                override fun getFormatOffloadSupport(format:Format):AudioOffloadSupport =
                    if(dsp!=null) AudioOffloadSupport.DEFAULT_UNSUPPORTED else super.getFormatOffloadSupport(format)
                override fun configure(c:AudioSink.AudioSinkConfig) {
                    if(dsp!=null && c.format.sampleMimeType!=MimeTypes.AUDIO_RAW)
                        throw AudioSink.ConfigurationException("Hi-Fi DSP requires decoded PCM",c.format)
                    super.configure(c)
                    sinkInput=c.format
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
                .setAudioOffloadMode(if(config.mode==AuraMode.PURE) AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED else AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED)
                .setIsGaplessSupportRequired(true)
                .build()).build()
        player.addAnalyticsListener(object:AnalyticsListener {
            override fun onAudioDecoderInitialized(e:AnalyticsListener.EventTime,name:String,ts:Long,ms:Long) { decoder=name }
            override fun onAudioDecoderReleased(e:AnalyticsListener.EventTime,name:String) { if(decoder==name) decoder=null }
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
    fun routed():AudioDeviceInfo?=runCatching { track.get()?.takeIf { it.state==AudioTrack.STATE_INITIALIZED && it.playState==AudioTrack.PLAYSTATE_PLAYING }?.routedDevice }.getOrNull()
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
        val txt=buildString {
            appendLine("音源  ·  "+if(isFn) "飞牛原始接口请求；服务端是否转码：未证实" else "当前音源；原始／转码：未知")
            appendLine("容器：${source?.containerMimeType ?: "未知"}   音频编码：${source?.sampleMimeType ?: "未知"}")
            appendLine("源轨：${hz(source?.sampleRate)} / ${ch(source?.channelCount)} / ${bps(source?.averageBitrate)} / ${sourceBits(source)}")
            if(isFn) appendLine("曲库登记（非输出）：${libraryField("size","B")} / ${libraryField("bitDepth","bit")} / ${libraryField("sampleRate","Hz")} / ${libraryField("channel","声道")}")
            appendLine("对象标记：${SignalFacts.objectMetadata(source?.sampleMimeType,source?.codecs)}")
            appendLine("实际解码器：${name ?: "未知 / 可能未经过解码器"} · ${if(name!=null) codecType else "未知"}")
            appendLine("进入音频输出前的 PCM：${if(raw==null) "未知或未产生 PCM" else "${encoding(raw.pcmEncoding)} / ${hz(raw.sampleRate)} / ${ch(raw.channelCount)}"}")
            appendLine("模式：${config.mode.name} · 应用 DSP：${if(dsp==null) "旁路" else if(config.eqBypass) "PCM 处理；EQ 和前级旁路" else "PCM 处理；${config.preset().bands.count { it.enabled }} 个有效 EQ 滤波器"}")
            val req=(config.mode==AuraMode.DSP && config.replay!="OFF")
            appendLine("ReplayGain：${if(!req) "关闭" else if(g.present) "${config.replay} 标签 ${g.db} dB；非扫描结果" else "${config.replay} 标签未提供；不施加增益"}")
            if(meters!=null && meters.sampleRate>0) appendLine("实际 DSP 输入：${encoding(meters.pcmEncoding)} / ${hz(meters.sampleRate)} / ${ch(meters.channels)}")
            if(meters!=null) appendLine("前级：${if(config.eqBypass) 0.0 else config.preset().preampDb} dB · FIR：${if(meters.firActive) "运行" else if(config.fir.isEmpty()) "关闭" else meters.firReason.ifBlank { "等待 PCM" }} · 峰值/RMS：${"%.3f / %.3f".format(Locale.ROOT,meters.peak,meters.rms)} · 削波计数：${meters.clippedSamples}")
            appendLine("应用 AudioTrack：$path · ${hz(cfg?.sampleRate)} / ${if(mask==0) "未知声道" else ch(Integer.bitCount(mask))}")
            appendLine("AudioTrack 实际路由：${routeName(routed)}；此轨直通能力：${when(decl){true->"系统声明可用";false->"系统未声明可用";else->"未知"}}")
            appendLine("应用采样率变化：${if(raw==null||cfg==null||raw.sampleRate<=0) "未知" else if(raw.sampleRate==cfg.sampleRate) "未观察到" else "是"}")
            publicError?.let { appendLine("播放错误：$it") }
            append("设备最终位深/采样率、厂商音效及功放对象呈现：未知；不能据此认定 bit-perfect。")
        }
        return Bundle().apply {
            putString("text",txt); putString("mode",config.mode.name); putString("presetApo",config.preset().toApo())
            putString("replayMode",config.replay); putString("routeLabel",routeName(routed)); putInt("dspRate",meters?.sampleRate ?: 0)
            putInt("dspChannels",meters?.channels ?: 0)
            val live = p.isPlaying && cfg!=null && meters!=null && meters.sampleRate>0
            if(live && meters!=null) { putDouble("dspPeak",meters.peak); putDouble("dspRms",meters.rms) }
            putDoubleArray("spectrumDb",if (live && wantSpectrum) dsp?.spectrumDb(32) ?: DoubleArray(0) else DoubleArray(0)); putBoolean("eqBypass",config.eqBypass); putString("effectsJson",config.effectsJson); putString("firSha256",config.fir); putDouble("firGainDb",config.firGain); putInt("firTrimFrames",config.firTrim)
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
            C.ENCODING_PCM_24BIT -> "PCM 24-bit"; C.ENCODING_PCM_32BIT -> "PCM 32-bit"; C.ENCODING_PCM_FLOAT -> "PCM float"
            C.ENCODING_AC3 -> "AC-3"; C.ENCODING_E_AC3 -> "E-AC-3"; C.ENCODING_E_AC3_JOC -> "E-AC-3 JOC"
            C.ENCODING_DTS -> "DTS"; C.ENCODING_DTS_HD -> "DTS-HD"; C.ENCODING_DOLBY_TRUEHD -> "TrueHD"; C.ENCODING_AC4 -> "AC-4"
            C.ENCODING_INVALID -> "未知"; else -> "编码 $i"
        }
        private fun routeName(d:AudioDeviceInfo?)=when(d?.type){
            null->"未知（未播放或系统未报告）";AudioDeviceInfo.TYPE_BUILTIN_SPEAKER->"内置扬声器";AudioDeviceInfo.TYPE_HDMI->"HDMI";AudioDeviceInfo.TYPE_HDMI_ARC->"HDMI ARC";AudioDeviceInfo.TYPE_HDMI_EARC->"HDMI eARC";AudioDeviceInfo.TYPE_USB_DEVICE,AudioDeviceInfo.TYPE_USB_HEADSET,AudioDeviceInfo.TYPE_USB_ACCESSORY->"USB 音频";AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,AudioDeviceInfo.TYPE_BLE_HEADSET,AudioDeviceInfo.TYPE_BLE_SPEAKER->"蓝牙音频";AudioDeviceInfo.TYPE_WIRED_HEADSET,AudioDeviceInfo.TYPE_WIRED_HEADPHONES->"有线耳机";else->"系统输出类型 ${d.type}"
        }
    }
}
