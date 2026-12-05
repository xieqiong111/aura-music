package tv.prism.ui.aura

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import tv.prism.audio.dsp.DspPreset
import tv.prism.ui.widgets.LocalPrismColors
import kotlin.math.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Log frequency scale, measured filter transfer function including preamp. No synthetic spectrum bars. */
@Composable internal fun AuraResponsePlot(preset:DspPreset, liveRate:Int) {
    val c=LocalPrismColors.current
    val rate=liveRate.takeIf { it in 8000..768000 } ?: 48000
    val hi=min(20_000.0, rate*0.499)
    val y by key(preset,rate) { produceState<DoubleArray>(initialValue=doubleArrayOf()) { value=withContext(Dispatchers.Default) { DoubleArray(193) { j ->
        val db=preset.responseDb(rate,20.0*(hi/20.0).pow(j/192.0))
        if(db.isFinite()) db.coerceIn(-30.0,30.0) else -30.0
    } } } }
    Text(if(liveRate==rate) "综合频响  ·  当前 DSP 输入 ${rate} Hz" else "综合频响预览  ·  假设 48 kHz，当前 PCM 采样率未知", color=c.muted,fontSize=13.sp)
    Canvas(Modifier.fillMaxWidth().height(105.dp).semantics { contentDescription="综合频响 ±30 分贝，包含前级增益；横轴为对数频率" }) {
        val w=size.width; val h=size.height
        for(db in -30..30 step 10) {val p=(30-db)/60f*h; drawLine(if(db==0)c.muted else c.line,Offset(0f,p),Offset(w,p),1f)}
        for(hz in listOf(20,100,1000,10000,20000)) if(hz<=hi) {val x=(ln(hz/20.0)/ln(hi/20.0)*w).toFloat(); drawLine(c.line,Offset(x,0f),Offset(x,h),1f)}
        val p=Path()
        y.forEachIndexed { i,v -> val x=i*w/(y.size-1); val py=((30.0-v)*h/60.0).toFloat()
            if(i==0)p.moveTo(x,py) else p.lineTo(x,py) }
        drawPath(p,c.accent,style=Stroke(width=2.dp.toPx()))
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
        Text("20 Hz",color=c.muted,fontSize=11.sp); Text("±30 dB",color=c.muted,fontSize=11.sp)
        Text("${(hi/1000).roundToInt()} kHz",color=c.muted,fontSize=11.sp)
    }
}

/** FFT bin values come from the active player PCM tap, never from placeholder playback animation. */
@Composable internal fun SpectrumReadout(s:android.os.Bundle) {
    val c=LocalPrismColors.current
    val fs=s.getInt("dspRate",0)
    val a=s.getDoubleArray("spectrumDb")
    val p=s.getDouble("dspPeak",Double.NaN)
    val r=s.getDouble("dspRms",Double.NaN)
    fun dbfs(v:Double):String= if(!v.isFinite() || v<0) "未知" else if(v==0.0) "−∞" else "%.1f".format(java.util.Locale.ROOT,20*log10(v))
    if(a!=null && a.size==32 && a.all{it.isFinite()} && fs>0) {
        val lo=max(20.0,fs/2048.0);val hi=min(20000.0,fs*.49)
        Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
            Text("DSP 频谱 · 第一声道 · ${lo.roundToInt()} Hz–${(hi/1000).roundToInt()} kHz",color=c.muted,fontSize=13.sp)
            Canvas(Modifier.fillMaxWidth().height(72.dp).semantics{contentDescription="实际 PCM 频谱，32 频带，纵轴 −96 至 0 dBFS"}) {
                val w=size.width/a.size; val base=size.height
                a.forEachIndexed{i,db->val h=((db.coerceIn(-96.0,0.0)+96.0)/96.0*base).toFloat()
                    drawRect(c.accent,Offset(i*w,base-h),androidx.compose.ui.geometry.Size(w*.8f,h))}
            }
            Text("采样峰值 ${dbfs(p)} dBFS    RMS ${dbfs(r)} dBFS",color=c.muted,fontSize=12.sp)
        }
    } else if(p.isFinite()||r.isFinite()) Text("DSP 采样峰值 ${dbfs(p)} dBFS  ·  RMS ${dbfs(r)} dBFS",color=c.muted,fontSize=13.sp)
}
