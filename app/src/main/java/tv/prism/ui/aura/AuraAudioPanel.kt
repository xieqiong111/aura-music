package tv.prism.ui.aura

import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tv.prism.MainActivity
import tv.prism.audio.dsp.DspPreset
import tv.prism.audio.signal.AuraCommands
import tv.prism.ui.widgets.*
import java.util.Locale
import kotlin.math.*

private data class Pending(val args:Bundle,val route:String?)
private data class NameEdit(val title:String,val preset:DspPreset,val old:String? = null)
private fun changes(vararg pairs:Pair<String,String>)=Bundle().apply { pairs.forEach { putString(it.first,it.second) } }
private val modeLabels=mapOf("PURE" to "Pure Direct","DSP" to "Hi-Fi DSP","SURROUND" to "Surround")
private val replayLabels=mapOf("OFF" to "关闭","TRACK" to "单曲","ALBUM" to "专辑")
private fun msg(e:Throwable) = e.message?.take(150)?.ifBlank { null } ?: "操作未完成"
private fun db(n:Double)="%.1f".format(Locale.ROOT,n)

@Composable
internal fun MainActivity.AuraAudioPanel(onClose:()->Unit) {
    val ctl=controller
    val scope=rememberCoroutineScope()
    val chips=listOf("播放模式","均衡器","预设与 FIR","信号链路")
    var section by rememberSaveable { mutableIntStateOf(0) }
    var snap by remember(ctl) { mutableStateOf<Bundle?>(null) }
    var notice by remember { mutableStateOf("") }
    var busy by remember(ctl) { mutableStateOf(false) }
    var generation by remember(ctl) { mutableLongStateOf(0L) }
    var pending by remember(ctl) { mutableStateOf<Pending?>(null) }
    var editName by remember { mutableStateOf<NameEdit?>(null) }
    var deleteName by remember { mutableStateOf<String?>(null) }
    var names by remember { mutableStateOf(AuraPanelIo.names(this@AuraAudioPanel)) }
    var selectedName by remember { mutableStateOf<String?>(null) }
    var replayChoiceOpen by remember { mutableStateOf(false) }
    var pickIr by rememberSaveable { mutableStateOf(false) }
    val mode=snap?.getString("mode","") ?: ""
    val route=snap?.getString("routeLabel")
    val apo=snap?.getString("presetApo")
    val preset=remember(apo) { apo?.let { runCatching { DspPreset.parseApo(it) }.getOrNull() } }
    val rate=snap?.getInt("dspRate",0) ?: 0
    val closeFocus=remember { FocusRequester() }
    val firstFocus=remember { FocusRequester() }
    LaunchedEffect(ctl) {
        if(ctl==null)return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while(true) {
                val start=generation
                if(!busy) try {
                    val result=ctl.audioCommand(AuraCommands.snapshot,Bundle().apply {putBoolean("spectrumRequested",section==3)})
                    if(!busy && start==generation) snap=Bundle(result).apply { putString("uiTrackId",ctl.currentMediaItem?.mediaId) }
                } catch(e:CancellationException){ throw e }
                  catch(_:Exception){ if(!busy && start==generation) snap=null }
                delay(if (section == 3) 1000L else 2500L)
            }
        }
    }
    fun send(b:Bundle) {
        val player=ctl
        if(player==null || snap==null) { notice="播放服务未连接，设置未应用"; return }
        if(busy) { notice="正在应用上一项设置"; return }
        busy=true; generation++
        scope.launch {
            try {
                player.audioCommand(AuraCommands.configure,b)
                snap=Bundle(player.audioCommand(AuraCommands.snapshot)).apply { putString("uiTrackId",player.currentMediaItem?.mediaId) }
                notice="播放服务已接收设置"
            } catch(e:CancellationException){throw e}
              catch(e:Exception){notice=msg(e)}
            finally {busy=false}
        }
    }
    fun dsp(b:Bundle) {
        if(snap==null){notice="播放服务未连接";return}
        if(mode=="DSP") send(b)
        else pending=Pending(Bundle(b).apply{putString("mode","DSP")}, route)
    }
    fun applyPreset(p:DspPreset){ dsp(changes("presetApo" to p.toApo())) }
    val fileSelect=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) {
            val ir=pickIr
            scope.launch {
                try {
                    if(ir) dsp(changes("firSha256" to AuraPanelIo.importIr(this@AuraAudioPanel,uri)).apply { putInt("firTrimFrames", 0) })
                    else applyPreset(AuraPanelIo.importEq(this@AuraAudioPanel,uri))
                }catch(e:CancellationException){throw e}
                 catch(e:Exception){ notice="导入失败：" + msg(e) }
            }
        }
    }
    fun chooseFile(ir:Boolean) {
        pickIr=ir
        try { fileSelect.launch(if(ir)arrayOf("audio/*","application/octet-stream") else arrayOf("text/*","application/json","application/octet-stream")) }
        catch(_:android.content.ActivityNotFoundException){notice="此设备没有系统文档选择器"}
    }
    PrismContentDialog("音频工作台","Aura Music · 当前输出配置",onClose,firstFocus, width=800.dp,closeFocus=closeFocus) {
        Row(Modifier.fillMaxWidth().focusGroup(),horizontalArrangement=Arrangement.spacedBy(9.dp)) {
            chips.forEachIndexed { i,label -> SettingsButton(label,{section=i},if(i==0)Modifier.focusRequester(firstFocus) else Modifier,primary=section==i) }
        }
        if(notice.isNotBlank()) Hint(notice)
        val revealSpec = rememberEdgeBringIntoViewSpec(12.dp)
        Box(Modifier.fillMaxWidth().weight(1f,fill=false)) {
            @OptIn(ExperimentalFoundationApi::class)
            CompositionLocalProvider(
                LocalBringIntoViewSpec provides revealSpec,
                LocalFocusRevealInScroll provides true,
            ) {
                key(section) { Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement=Arrangement.spacedBy(10.dp)) {
            if(snap==null) {
                Hint("正在等待播放服务。没有可确认的输出数据；设置未生效。")
            } else when(section) {
                0 -> {
                    SettingsCard("输出路径",route?.ifBlank { null } ?: "设备未知") {
                        val hints=mapOf("PURE" to "关闭应用层 DSP；不保证硬件位完美。",
                            "DSP" to "系统解码为 PCM 后再处理。关闭不兼容的直通与 Offload。",
                            "SURROUND" to "优先保留编码音轨；能否直通取决于音轨、系统和外接设备。")
                        modeLabels.forEach { (key,label)->
                            SettingsRow(label,hints[key],onActivate={
                                if(key=="DSP" && mode=="SURROUND") pending=Pending(changes("mode" to key),route)
                                else send(changes("mode" to key))
                            }) { ChipValue(if(mode==key)"已选择" else "选择") }
                        }
                    }
                    SettingsCard("ReplayGain","使用音轨已有标签") {
                        val active=snap?.getString("replayMode","OFF")?:"OFF"
                        SettingsRow("响度策略","专辑模式保留同一张专辑各曲之间的相对响度。",onActivate={replayChoiceOpen=true}) {
                            ChipValue(replayLabels[active] ?: active)
                        }
                    }
                    PcmOptions(snap?.getString("effectsJson"),snap?.getInt("dspChannels",0)?:0,::dsp)
                    snap?.let{ AbOptions(it,::send) }
                    Hint("系统或功放的实际输出以设备显示为准；选择一种模式并不代表当前音轨已按该路径输出。")
                }
                1 -> if(preset==null) Hint("暂未收到有效 EQ 配置") else
                    EqSection(preset,rate,mode!="DSP",snap?.getBoolean("eqBypass")?:false,
                        {dsp(Bundle().apply{putBoolean("eqBypass",it)})},::applyPreset)
                2 -> {
                    SettingsCard("EQ 预设库","保存在本机") {
                        SettingsRow("保存当前 EQ",onActivate={preset?.let{editName=NameEdit("保存预设",it)}}) {ChipValue("新建")}
                        SettingsRow("导入均衡配置","AutoEQ / Equalizer APO 文本或 Aura JSON。会替换当前 EQ，不叠加。",onActivate={chooseFile(false)}){ChipValue("选择文件")}
                        names.forEach { name->
                            SettingsRow(name,onActivate={selectedName=name}) { ChipValue("管理") }
                        }
                    }
                    val fir=snap?.getString("firSha256").orEmpty()
                    SettingsCard("FIR 卷积",if(fir.isBlank())"无脉冲响应" else "已配置 · ${fir.take(8)}") {
                        SettingsRow("导入 WAV 脉冲响应","只读取你选择的文档，大小上限 512 KiB。",onActivate={chooseFile(true)}){ChipValue("选择文件")}
                        if(fir.isNotEmpty()){
                            val gain=snap?.getDouble("firGainDb",0.0)?:0.0
                            Stepper("卷积增益",db(gain)+" dB",{dsp(Bundle().apply{putDouble("firGainDb",(gain-.5).coerceAtLeast(-30.0))})},
                                {dsp(Bundle().apply{putDouble("firGainDb",(gain+.5).coerceAtMost(12.0))})})
                            val trim=snap?.getInt("firTrimFrames",0)?:0
                            Stepper("脉冲前沿裁剪（原始帧）",trim.toString(),
                                {dsp(Bundle().apply{putInt("firTrimFrames",(trim-1).coerceAtLeast(0))})},
                                {dsp(Bundle().apply{putInt("firTrimFrames",(trim+1).coerceAtMost(32767))})})
                            SettingsRow("旁路 FIR","保留已导入文件。",onActivate={dsp(changes("firSha256" to ""))}){ChipValue("停用")}
                        }
                    }
                }
                3 -> {
                    val data=snap?.getString("text").orEmpty()
                    SettingsCard("Audio Signal Path","约每秒刷新") {
                        snap?.let{ SpectrumReadout(it) }
                        if(data.isBlank()) Hint("当前没有可核实的链路信息。")
                        else data.lineSequence().filter { it.isNotBlank() }.take(120).forEach { line ->
                            Text(line,color=LocalPrismColors.current.foreground,fontSize=14.sp,lineHeight=21.sp,
                                modifier=Modifier.fillMaxWidth().keepFocusVisible().rowFocus().focusable().padding(horizontal=12.dp,vertical=2.dp))
                        }
                    }
                    // All diagnostic rows can now be focused for D-pad reading.
                    SettingsButton("返回顶部",{section=0})
                }
            }
        }}
        }
        }
    }
    if(replayChoiceOpen) {
        val active = snap?.getString("replayMode","OFF") ?: "OFF"
        val keys = replayLabels.keys.toList()
        ChoicePopup(
            options = keys,
            selectedIndex = keys.indexOf(active).coerceAtLeast(0),
            label = { replayLabels[it] ?: it },
            onDismiss = { replayChoiceOpen = false },
            onSelect = { v ->
                replayChoiceOpen = false
                if (v == "OFF") send(changes("replayMode" to v)) else dsp(changes("replayMode" to v))
            },
            icon = {}
        )
    }
    pending?.let { p->
        PrismConfirmDialog("切换至 PCM DSP？","此操作会改用系统解码后的 PCM，停止不兼容的直通和 Offload。不会把 PCM 标记为 Atmos 或 DTS:X 直通。",
            "切换并应用",{pending=null},{
                pending=null
                if(p.route!=snap?.getString("routeLabel"))notice="输出设备已变化，请重新选择"
                else send(p.args)
            })
    }
    selectedName?.let { n->
        val options=listOf("载入","复制","重命名","删除")
        ChoicePopup(options,0,{it},{selectedName=null},{ item->
            selectedName=null
            try { val p=AuraPanelIo.load(this,n)
                when(item) {
                    "载入"->applyPreset(p)
                    "复制"->editName=NameEdit("复制预设",p)
                    "重命名"->editName=NameEdit("重命名预设",p,n)
                    "删除"->deleteName=n
                }
            } catch(e:Exception) { notice=msg(e) }
        },icon={})
    }
    editName?.let { e->
        var n by remember(e){mutableStateOf(e.old?:"")}
        var error by remember(e){mutableStateOf("")}
        val focus=remember { FocusRequester() }
        PrismContentDialog(e.title, "名称最多 48 字", {editName=null},focus) {
            Input(n,{n=it.take(48)},"预设名称",Modifier.focusRequester(focus),manualKeyboard=true)
            if(error.isNotBlank()) Hint(error)
            SettingsButton("保存",{
                try{AuraPanelIo.put(this@AuraAudioPanel,n.trim(),e.preset,e.old);names=AuraPanelIo.names(this@AuraAudioPanel);editName=null;notice="已保存预设"}
                catch(t:Exception){error=msg(t)}
            },primary=true)
        }
    }
    deleteName?.let { n->
        PrismConfirmDialog("删除预设？",n,"删除",{deleteName=null},{
            AuraPanelIo.remove(this,n);names=AuraPanelIo.names(this@AuraAudioPanel);deleteName=null;notice="已删除本机预设"
        },destructive=true)
    }
}

@Composable internal fun Hint(s:String){Text(s,color=LocalPrismColors.current.muted,fontSize=13.sp,lineHeight=19.sp)}
@Composable private fun ChipValue(s:String){Text(s,color=LocalPrismColors.current.accent,fontSize=13.sp)}
@Composable internal fun Stepper(title:String,value:String,down:()->Unit,up:()->Unit) {
    SettingsRow(title) {
        SettingsButton("−",down)
        Box(Modifier.widthIn(min=72.dp),contentAlignment=Alignment.Center){ChipValue(value)}
        SettingsButton("+",up)
    }
}
