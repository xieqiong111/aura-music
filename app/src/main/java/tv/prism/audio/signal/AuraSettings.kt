package tv.prism.audio.signal

import android.content.Context
import android.os.Bundle
import org.json.JSONObject
import tv.prism.audio.dsp.DspPreset
import tv.prism.audio.dsp.DspEffects
import tv.prism.audio.dsp.DspJson
import tv.prism.audio.dsp.WavImpulse
import java.io.File
import java.security.MessageDigest

internal enum class AuraMode { PURE, DSP, SURROUND }
internal data class AuraSettings(
    val mode: AuraMode = AuraMode.PURE, val eq: String = "", val replay: String = "OFF",
    val fir: String = "", val firGain: Double = 0.0, val firTrim: Int = 0, val effectsJson: String = "{}", val eqBypass:Boolean = false,
) {
    fun effects(): DspEffects {
        val j=JSONObject(effectsJson)
        val map=j.optJSONArray("channelMap")?.let { a->require(a.length()<=32); IntArray(a.length()){ a.getInt(it) } }
        val gains=j.optJSONArray("gainDb")?.let { a->require(a.length()<=32); DoubleArray(a.length()){ a.getDouble(it) } }
        val pol=j.optJSONArray("polarity")?.let { a->require(a.length()<=32); BooleanArray(a.length()){ a.getBoolean(it) } }
        return DspEffects(j.optDouble("balance",0.0),j.optBoolean("mono",false),j.optDouble("crossfeed",0.0),map,gains,pol,
            j.optBoolean("limiter",false),j.optDouble("limiterDb",-1.0),j.optDouble("thresholdDb",-18.0),j.optDouble("ratio",1.0))
    }
    fun preset(): DspPreset = if (eq.isBlank()) DspPreset.flat() else DspJson.parse(eq)
    fun impulse(context: Context): WavImpulse? {
        if (fir.isEmpty()) return null
        require(Regex("[a-f0-9]{64}").matches(fir)) { "IR 标识无效" }
        val root = File(context.filesDir, "aura-ir").canonicalFile
        val file = File(root, "$fir.wav"); require(file == file.canonicalFile && file.isFile && file.length() in 44..524288) { "IR 未保存或长度无效" }
        val bytes = file.inputStream().use { input ->
            val raw=ByteArray(file.length().toInt()); var n=0
            while(n<raw.size) { val k=input.read(raw,n,raw.size-n); require(k>0); n+=k }
            require(input.read()==-1); raw
        }
        require(hash(bytes) == fir) { "IR 校验失败" }
        return WavImpulse.read(bytes)
    }
    fun changed(args: Bundle): AuraSettings {
        val m = if(args.containsKey("mode")) AuraMode.valueOf(args.getString("mode") ?: "") else mode
        val eqInput = args.getString("presetApo")
        val jsonInput = args.getString("presetJson")
        require(eqInput == null || jsonInput == null) { "请选择一种 EQ 格式" }
        val replayMode = args.getString("replayMode") ?: replay
        require(replayMode in setOf("OFF","TRACK","ALBUM")) { "ReplayGain 模式无效" }
        val modifies = args.containsKey("eqBypass") || args.containsKey("effectsJson") || eqInput!=null || jsonInput!=null || args.containsKey("firSha256") || args.containsKey("firGainDb") || args.containsKey("firTrimFrames") || (args.containsKey("replayMode") && replayMode!="OFF")
        require(!modifies || m == AuraMode.DSP) { "请明确切换到 Hi-Fi DSP；直通不能同时使用 EQ/FIR" }
        require((eqInput?.length ?: 0) <= 24576 && (jsonInput?.length ?: 0) <= 24576) { "预设文本过大" }
        val canonical= when {
            eqInput != null -> DspJson.serialize(DspPreset.parseApo(eqInput))
            jsonInput != null -> DspJson.serialize(DspJson.parse(jsonInput))
            else -> eq
        }
        val ir=args.getString("firSha256") ?: fir
        val db=if(args.containsKey("firGainDb")) args.getDouble("firGainDb") else firGain
        val trim=if(args.containsKey("firTrimFrames")) args.getInt("firTrimFrames") else firTrim
        require(ir.isEmpty() || Regex("[a-f0-9]{64}").matches(ir)); require(db.isFinite() && db in -30.0..12.0 && trim in 0..131072)
        val effects=args.getString("effectsJson")?.let { patch ->
            require(patch.length<=4096)
            val j=JSONObject(effectsJson); val add=JSONObject(patch)
            for(k in add.keys()) { require(k in setOf("balance","mono","crossfeed","channelMap","gainDb","polarity","limiter","limiterDb","thresholdDb","ratio"))
                val value=add.get(k)
                require(when(k) {
                    "mono","limiter"->value is Boolean
                    "channelMap","gainDb","polarity"->value is org.json.JSONArray
                    else->value is Number && value.toDouble().isFinite()
                })
                j.put(k,value)
            }; j.toString()
        } ?: effectsJson
        return AuraSettings(m,canonical,replayMode,ir,db,trim,effects,args.getBoolean("eqBypass",eqBypass)).also { it.effects() }
    }
    fun encode()=JSONObject().put("m",mode.name).put("eq",eq).put("rg",replay).put("ir",fir).put("db",firGain).put("trim",firTrim).put("fx",effectsJson).put("bypass",eqBypass).toString()
    companion object {
        fun decode(s: String?): AuraSettings? = s?.let { runCatching {
            val j=JSONObject(it); AuraSettings(AuraMode.valueOf(j.getString("m")),j.getString("eq"),j.getString("rg"),j.getString("ir"),j.getDouble("db"),j.getInt("trim"),j.optString("fx","{}"),j.optBoolean("bypass",false))
        }.getOrNull() }
        fun hash(bytes:ByteArray):String=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
