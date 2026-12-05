package tv.prism.ui.aura

import android.os.Bundle
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import tv.prism.ui.widgets.*

/** Partial updates preserve device-specific settings edited from the remote. */
@Composable internal fun PcmOptions(raw:String?,channels:Int,apply:(Bundle)->Unit) {
    val j=remember(raw){runCatching { JSONObject(raw ?: "") }.getOrNull()}?:return
    fun set(vararg changes:Pair<String,Any>) {
        val delta=JSONObject().apply { changes.forEach { put(it.first,it.second) } }
        apply(Bundle().apply { putString("effectsJson",delta.toString()) })
    }
    val bal=j.optDouble("balance",0.0)
    val cross=j.optDouble("crossfeed",0.0)
    val lim=j.optDouble("limiterDb",-1.0)
    val thresh=j.optDouble("thresholdDb",-20.0)
    val ratio=j.optDouble("ratio",1.0)
    SettingsCard("PCM 声道与动态","仅作用于应用层 PCM") {
        Stepper("左右平衡","%.2f".format(java.util.Locale.ROOT,bal),{set("balance" to (bal-.05).coerceAtLeast(-1.0))},
            {set("balance" to (bal+.05).coerceAtMost(1.0))})
        PrismSwitchRow("单声道混音",j.optBoolean("mono",false),{set("mono" to it)})
        Stepper("耳机交叉馈送","${(cross*100).toInt()}%",{set("crossfeed" to (cross-.05).coerceAtLeast(0.0))},
            {set("crossfeed" to (cross+.05).coerceAtMost(1.0))})
        PrismSwitchRow("峰值限幅器",j.optBoolean("limiter",false),{set("limiter" to it)})
        if(j.optBoolean("limiter",false))
            Stepper("限幅上限","%.1f dB".format(java.util.Locale.ROOT,lim),
                {set("limiterDb" to (lim-.5).coerceAtLeast(-30.0))},{set("limiterDb" to (lim+.5).coerceAtMost(0.0))})
        Stepper("动态压缩比","%.1f:1".format(java.util.Locale.ROOT,ratio),
            {set("ratio" to (ratio-.5).coerceAtLeast(1.0))},{set("ratio" to (ratio+.5).coerceAtMost(20.0))})
        if(ratio>1.0) Stepper("压缩阈值","%.1f dB".format(java.util.Locale.ROOT,thresh),
            {set("thresholdDb" to (thresh-1.0).coerceAtLeast(-60.0))},{set("thresholdDb" to (thresh+1.0).coerceAtMost(0.0))})
        SettingsRow("夜间动态","设为压缩 3:1、阈值 −24 dB、峰值限幅 −1 dB；不会切换电视厂商音效。",
            onActivate={set("ratio" to 3.0,"thresholdDb" to -24.0,"limiter" to true,"limiterDb" to -1.0)}){}
    }
    if(channels in 1..32) {
        var sel by remember(channels){mutableIntStateOf(0)}
        var chooser by remember {mutableStateOf("")}
        fun vals(k:String,default:(Int)->Any)=JSONArray().apply{
            val saved=j.optJSONArray(k)
            repeat(channels){i->put(if(saved?.length()==channels) saved.get(i) else default(i))}
        }
        val gains=vals("gainDb"){0.0}; val map=vals("channelMap"){it}; val polarity=vals("polarity"){false}
        SettingsCard("声道矩阵","依据当前 PCM 的 ${channels} 个声道") {
            SettingsRow("输出声道",onActivate={chooser="out"}){SettingsButton("#${sel+1}",{chooser="out"},passive=true)}
            SettingsRow("映射自输入声道",onActivate={chooser="in"}){SettingsButton("#${map.getInt(sel)+1}",{chooser="in"},passive=true)}
            val g=gains.getDouble(sel)
            Stepper("本声道增益","%.1f dB".format(java.util.Locale.ROOT,g),
                {set("gainDb" to gains.put(sel,(g-.5).coerceAtLeast(-60.0)))},
                {set("gainDb" to gains.put(sel,(g+.5).coerceAtMost(12.0)))})
            PrismSwitchRow("反转本声道极性",polarity.getBoolean(sel),{set("polarity" to polarity.put(sel,it))})
        }
        if(chooser.isNotBlank())ChoicePopup((0 until channels).toList(),if(chooser=="out")sel else map.getInt(sel),
            {idx->"声道 #${idx+1}"},{chooser=""},{idx-> if(chooser=="out")sel=idx else set("channelMap" to map.put(sel,idx));chooser=""},icon={})
    }
}

private fun clock(ms:Long):String {
    if(ms<0) return "—"
    return "%d:%02d.%d".format(java.util.Locale.ROOT,ms/60000,(ms/1000)%60,(ms/100)%10)
}
@Composable internal fun AbOptions(state:Bundle,send:(Bundle)->Unit) {
    val canSeek=state.getBoolean("seekable",false)
    val current=state.getLong("positionMs",-1)
    val a=state.getLong("abA",-1)
    val b=state.getLong("abB",-1)
    var markA by remember { mutableLongStateOf(-1) }
    var markTrack by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf("") }
    fun range(x:Long,y:Long)=Bundle().apply{putLong("abA",x);putLong("abB",y)}
    SettingsCard("A/B 区间循环",if(a>=0 && b>=0)"${clock(a)} 至 ${clock(b)}" else "关闭") {
        if(!canSeek || current<0){SettingsRow("当前音轨不可定位"){}}
        else {
            SettingsRow("在当前播放位置标记 A","当前位置 ${clock(current)}，选择 B 才会开始循环。",
                onActivate={markA=current;markTrack=state.getString("uiTrackId");error=""}){}
            if(markA>=0)SettingsRow("设 B 并开始循环","A = ${clock(markA)}，区间至少 0.3 秒。",
                onActivate={
                    if(markTrack==null || markTrack!=state.getString("uiTrackId")){markA=-1;error="音轨已改变，请重新设置 A"}
                    else if(current-markA<300)error="B 需要在 A 之后至少 0.3 秒"
                    else{send(range(markA,current));error="";markA=-1}
                }){}
            if(a>=0 || b>=0)SettingsRow("关闭循环",onActivate={send(range(-1,-1));markA=-1;error=""}){}
            if(error.isNotBlank())Hint(error)
        }
    }
}
