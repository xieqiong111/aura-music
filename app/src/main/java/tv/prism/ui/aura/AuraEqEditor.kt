package tv.prism.ui.aura

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import tv.prism.audio.dsp.DspPreset
import tv.prism.ui.widgets.*
import java.util.Locale
import kotlin.math.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val fLabels=mapOf(DspPreset.Type.PEAK to "峰值",DspPreset.Type.LOW_SHELF to "低架",DspPreset.Type.HIGH_SHELF to "高架",
    DspPreset.Type.HIGH_PASS to "高通",DspPreset.Type.LOW_PASS to "低通",DspPreset.Type.NOTCH to "陷波",DspPreset.Type.BAND_PASS to "带通")
private fun one(v:Double)="%.1f".format(Locale.ROOT,v)
private fun two(v:Double)="%.2f".format(Locale.ROOT,v)
private fun DspPreset.replace(i:Int,b:DspPreset.Band):DspPreset =
    DspPreset(bands.toMutableList().apply { set(i,b) },preampDb)
private fun DspPreset.Band.changed(t:DspPreset.Type=type,f:Double=hz,g:Double=gainDb,w:Double=q,on:Boolean=enabled) =
    DspPreset.Band(t,f,g,w,on)

@Composable internal fun EqSection(p:DspPreset,liveRate:Int,modeBypassed:Boolean,eqBypass:Boolean,setBypass:(Boolean)->Unit,applyPreset:(DspPreset)->Unit) {
    var choice by remember { mutableStateOf("") }
    var idx by rememberSaveable { mutableIntStateOf(0) }
    var geqCount by rememberSaveable { mutableIntStateOf(10) }
    var replace by remember { mutableStateOf<DspPreset?>(null) }
    var removeBand by remember { mutableStateOf(false) }
    var exact by remember { mutableStateOf(false) }
    val i=idx.coerceIn(0,(p.bands.size-1).coerceAtLeast(0))
    val b=p.bands.getOrNull(i)
    val rate=liveRate.takeIf { it in 8000..768000 } ?: 48000
    val fmax=min(20000.0,rate*.499)
    val safe by key(p,rate){produceState<Double?>(initialValue=null){value=withContext(Dispatchers.Default){p.suggestedPreampDb(rate)}}}
    SettingsCard("响应曲线","PEQ / GEQ 共用单一滤波器组") {
        PrismSwitchRow("全局旁路 EQ",eqBypass,setBypass,description="保留各段参数，旁路 EQ 与前级；不改变 FIR、ReplayGain 和声道设置。")
        if(modeBypassed||eqBypass)Hint("当前 EQ 不参与输出；下图是配置预览。")
        Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {AuraResponsePlot(p,liveRate)}
        Stepper("前级增益",one(p.preampDb)+" dB",{applyPreset(DspPreset(p.bands,(p.preampDb-.5).coerceAtLeast(-30.0)))},
            {applyPreset(DspPreset(p.bands,(p.preampDb+.5).coerceAtMost(12.0)))})
        SettingsRow("负前级建议","基于当前滤波器频响估算，不包含 FIR、音量归一化及音源峰值。",
            onActivate=safe?.let{v -> {applyPreset(DspPreset(p.bands,v))} }){ Value(safe?.let{"使用 ${one(it)} dB"} ?: "计算中") }
    }
    SettingsCard("参数均衡器","${p.bands.size} / 32 段") {
        if(b!=null) {
            SettingsRow("编辑滤波器",onActivate={choice="band"}) { Value("第 ${i+1} 段 · ${one(b.hz)} Hz") }
            PrismSwitchRow("本段启用",b.enabled,{applyPreset(p.replace(i,b.changed(on=it)))})
            SettingsRow("滤波器类型",onActivate={choice="filter"}){ Value(fLabels[b.type]?:b.type.name) }
            Stepper("中心 / 截止频率",one(b.hz)+" Hz",{applyPreset(p.replace(i,b.changed(f=(b.hz/1.059463094).coerceIn(20.0,fmax))))},
                {applyPreset(p.replace(i,b.changed(f=(b.hz*1.059463094).coerceIn(20.0,fmax))))})
            if(b.type in listOf(DspPreset.Type.PEAK,DspPreset.Type.LOW_SHELF,DspPreset.Type.HIGH_SHELF))
                Stepper("增益",one(b.gainDb)+" dB",{applyPreset(p.replace(i,b.changed(g=(b.gainDb-.5).coerceAtLeast(-24.0))))},
                    {applyPreset(p.replace(i,b.changed(g=(b.gainDb+.5).coerceAtMost(24.0))))})
            Stepper("Q",two(b.q),{applyPreset(p.replace(i,b.changed(w=(b.q-.1).coerceAtLeast(.1))))},
                {applyPreset(p.replace(i,b.changed(w=(b.q+.1).coerceAtMost(20.0))))})
            SettingsRow("精确输入","直接输入 Hz、dB、Q。",onActivate={exact=true}){Value("编辑")}
        }
        SettingsRow("新增滤波器","默认 1 kHz / 0 dB / Q 1。",onActivate=if(p.bands.size<32) ({
            applyPreset(DspPreset(p.bands+DspPreset.Band(DspPreset.Type.PEAK,1000.0,0.0,1.0,true),p.preampDb))
        }) else null){Value(if(p.bands.size<32)"添加" else "已满")}
        if(b!=null) SettingsRow("移除本段",onActivate={removeBand=true}){Value("移除")}
    }
    SettingsCard("图示均衡器","加载后取代现有 EQ，不串联") {
        SettingsRow("GEQ 分段数","切换分段数后选择下方预设生效，不影响当前声音。",onActivate={choice="geqCount"}) {Value("$geqCount 段")}
        SettingsRow("加载预设","可在上方逐段微调；切换分段数本身不影响声音。",onActivate={choice="shape"}) {Value("选择")}
    }
    when(choice) {
        "geqCount"->ChoicePopup(listOf(10,15,31),listOf(10,15,31).indexOf(geqCount).coerceAtLeast(0),{"$it 段"},
            {choice=""},{geqCount=it;choice=""},icon={})
        "band"->ChoicePopup(p.bands.indices.toList(),i,{n->"第 ${n+1} 段  ·  ${one(p.bands[n].hz)} Hz  ·  ${one(p.bands[n].gainDb)} dB"},
            {choice=""},{idx=it;choice=""},icon={})
        "filter"->ChoicePopup(fLabels.keys.toList(),fLabels.keys.indexOf(b?.type),{fLabels[it]?:it.name},
            {choice=""},{type->choice="";if(b!=null)applyPreset(p.replace(i,b.changed(t=type)))},icon={})
        "shape"->ChoicePopup(DspPreset.GEQ_NAMES.toList(),0,{it},{choice=""},{name->
            choice="";replace=DspPreset.geq(name,geqCount)
        },icon={})
    }
    replace?.let{pending->PrismConfirmDialog("替换当前 EQ？","现有滤波器将替换为所选的 ${pending.bands.size} 段 GEQ，之前另存的预设不受影响。",
        "替换",{replace=null},{replace=null;idx=0;applyPreset(pending)})}
    if(removeBand && b!=null)PrismConfirmDialog("移除本段？","只变更当前 EQ，不会删除另存的预设。","移除",{removeBand=false},{
        removeBand=false;applyPreset(DspPreset(p.bands.filterIndexed{n,_->n!=i},p.preampDb))
    },destructive=true)
    if(exact && b!=null) {
        var f by remember(i){mutableStateOf(one(b.hz))}
        var g by remember(i){mutableStateOf(one(b.gainDb))}
        var w by remember(i){mutableStateOf(two(b.q))}
        var error by remember(i){mutableStateOf("")}
        val first=remember { FocusRequester() }
        PrismContentDialog("第 ${i+1} 段","20–${fmax.roundToInt()} Hz · ±24 dB · Q 0.1–20", {exact=false},first) {
            Hint("中心 / 截止频率（Hz）")
            Input(f,{f=it.take(12)},"Hz",Modifier.focusRequester(first),keyboardType=KeyboardType.Decimal,manualKeyboard=true)
            if(b.type in listOf(DspPreset.Type.PEAK,DspPreset.Type.LOW_SHELF,DspPreset.Type.HIGH_SHELF)){
                Hint("增益（dB）");Input(g,{g=it.take(12)},"dB",keyboardType=KeyboardType.Text,manualKeyboard=true)
            }
            Hint("Q");Input(w,{w=it.take(12)},"Q",keyboardType=KeyboardType.Decimal,manualKeyboard=true)
            if(error.isNotBlank()) Hint(error)
            SettingsButton("应用",{
                val ff=f.toDoubleOrNull();val gg=g.toDoubleOrNull();val qq=w.toDoubleOrNull()
                if(ff==null || gg==null || qq==null || ff !in 20.0..fmax || gg !in -24.0..24.0 || qq !in .1..20.0)
                    error="请输入范围内的有限数字"
                else {exact=false;applyPreset(p.replace(i,b.changed(f=ff,g=gg,w=qq)))}
            },primary=true)
        }
    }
}
@Composable private fun Value(v:String){Text(v,color=LocalPrismColors.current.accent,fontSize=13.sp)}
