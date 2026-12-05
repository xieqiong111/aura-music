package tv.prism.audio.dsp;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.UnstableApi;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Install only in the PCM-DSP sink. The pure/passthrough renderer must NOT install this processor. */
@UnstableApi
public final class AuraAudioProcessor extends BaseAudioProcessor {
    private static final class Job {
        final PcmChain chain;Job(PcmChain c){chain=c;}
    }
    private DspPreset preset=DspPreset.flat(); private DspEffects effects=DspEffects.off();private double replayDb,irGain;private WavImpulse impulse;private int trim;
    private volatile int fs,ch,pcm;private final java.util.concurrent.atomic.AtomicReference<Job> pending=new java.util.concurrent.atomic.AtomicReference<>();private PcmChain active,old;
    private long measuredFrames=0,measuredNanos=0;private int slowWindows=0;
    private int ramp,progress;private double[] in=new double[0],cur=new double[0],prev=new double[0];
    private final SpectrumTap spectrum=new SpectrumTap();
    private volatile double peak,rms;private volatile long clips;private volatile boolean fir;private volatile String firReason="";
    private PcmChain chain(DspPreset p,DspEffects e,double db,WavImpulse h,double g,int t,boolean strict){return fs<=0?null:new PcmChain(fs,ch,p,e,db,h,g,t,strict);}
    private void publish(PcmChain c){if(c!=null)pending.set(new Job(c));}
    /** Atomically validate and install one complete PCM configuration. h=null disables FIR, linearPeak=0 means unknown. */
    public synchronized void setConfiguration(DspPreset p,DspEffects e,double gainDb,double linearPeak,boolean guard,WavImpulse h,double irGainDb,int trimFrames) {
        if(p==null||e==null)throw new IllegalArgumentException("missing EQ or effects");
        DspPreset.valid(irGainDb,-30,12,"IR gain");
        if(trimFrames<0 || (h!=null && trimFrames>=h.frames))throw new IllegalArgumentException("IR trim");
        double eff=ReplayGainTags.effectiveDb(gainDb,linearPeak,guard);
        PcmChain next=chain(p,e,eff,h,irGainDb,trimFrames,true);
        preset=p;effects=e;replayDb=eff;impulse=h;irGain=irGainDb;trim=trimFrames;publish(next);
    }
    /** Call setters on a control thread, not on the audio callback. */
    public synchronized void setPreset(DspPreset p){if(p==null)throw new IllegalArgumentException("preset");PcmChain c=chain(p,effects,replayDb,impulse,irGain,trim,false);preset=p;publish(c);}
    public synchronized void setEffects(DspEffects e){if(e==null)throw new IllegalArgumentException("effects");PcmChain c=chain(preset,e,replayDb,impulse,irGain,trim,false);effects=e;publish(c);}
    public synchronized void setReplayGain(double db,double linearPeak,boolean guard){
        double eff=ReplayGainTags.effectiveDb(db,linearPeak,guard);PcmChain c=chain(preset,effects,eff,impulse,irGain,trim,false);replayDb=eff;publish(c);
    }
    public synchronized void setImpulse(WavImpulse h,double gainDb,int trimSourceFrames){
        DspPreset.valid(gainDb,-30,12,"IR gain");if(trimSourceFrames<0||(h!=null&&trimSourceFrames>=h.frames))throw new IllegalArgumentException("IR trim");
        PcmChain c=chain(preset,effects,replayDb,h,gainDb,trimSourceFrames,true);impulse=h;irGain=gainDb;trim=trimSourceFrames;publish(c);
    }
    /** First-channel Hann spectrum in dBFS; empty until a stable window is ready. Call only off the playback thread. */
    public double[] spectrumDb(int bins){return spectrum.analyze(fs,bins);}
    public DspMeters meters(){return new DspMeters(peak,rms,clips,fs,ch,pcm,fir,firReason);}
    @Override protected AudioProcessor.AudioFormat onConfigure(AudioProcessor.AudioFormat fmt)throws AudioProcessor.UnhandledAudioFormatException{
        if((fmt.encoding!=C.ENCODING_PCM_16BIT && fmt.encoding!=C.ENCODING_PCM_FLOAT)||fmt.sampleRate<4000||fmt.sampleRate>768000||fmt.channelCount<1||fmt.channelCount>32)throw new AudioProcessor.UnhandledAudioFormatException(fmt);
        return fmt;
    }
    @Override protected synchronized void onFlush(AudioProcessor.StreamMetadata metadata){
        fs=Math.max(0,inputAudioFormat.sampleRate);ch=Math.max(0,inputAudioFormat.channelCount);pcm=inputAudioFormat.encoding;
        if(fs>0&&ch>0){active=chain(preset,effects,replayDb,impulse,irGain,trim,false);in=new double[ch];cur=new double[ch];prev=new double[ch];}
        else active=null;
        old=null;pending.set(null);measuredFrames=measuredNanos=0;slowWindows=0;ramp=Math.max(1,fs/50);progress=0;peak=rms=0;clips=0;spectrum.clear();
        fir=active!=null&&active.firActive;firReason=active==null?"":active.firReason;
    }
    @Override protected synchronized void onReset(){active=old=null;pending.set(null);fs=ch=pcm=0;in=cur=prev=new double[0];peak=rms=0;clips=0;spectrum.clear();fir=false;firReason="";}
    @Override public void queueInput(ByteBuffer input){
        int size=input.remaining();if(size==0)return;
        if(active==null)throw new IllegalStateException("unconfigured DSP");int width=pcm==C.ENCODING_PCM_FLOAT?4:2;
        if(size%(width*ch)!=0)throw new IllegalArgumentException("unaligned PCM buffer");
        input.order(ByteOrder.nativeOrder());ByteBuffer out=replaceOutputBuffer(size).order(ByteOrder.nativeOrder());
        // At most two live banks during a 20-ms transition. Coalesce faster updates.
        // Nonblocking transfer: a control-thread FFT build never stalls the audio callback.
        if(old==null){Job p=pending.getAndSet(null);
            if(p!=null){slowWindows=0;measuredFrames=measuredNanos=0;old=active;active=p.chain;progress=0;fir=active.firActive;firReason=active.firReason;}}
        long startNanos=active.firRunning()&&fir?System.nanoTime():0;double max=0,power=0;long clipped=0;spectrum.begin();
        while(input.hasRemaining()){
            for(int c=0;c<ch;c++){double x=width==4?input.getFloat():input.getShort()/32768.0;in[c]=Double.isNaN(x)||Double.isInfinite(x)?0:x;}
            active.frame(in,cur);if(old!=null){old.frame(in,prev);double w=(++progress)/(double)ramp;
                if(w>=1)old=null;else for(int c=0;c<ch;c++)cur[c]=prev[c]+(cur[c]-prev[c])*w;}
            for(int c=0;c<ch;c++){double x=cur[c];max=Math.max(max,Math.abs(x));power+=x*x;
                if(x>1||x< -1)clipped++;x=Math.min(1,Math.max(-1,x));
                if(c==0)spectrum.append(x);if(width==4)out.putFloat((float)x);else out.putShort((short)Math.max(-32768,Math.min(32767,Math.round(x*32768))));
            }
        }
        spectrum.end();peak=max;rms=Math.sqrt(power/(size/width));clips+=clipped;out.flip();
        // Observe this device, not just a tap-count estimate. Three consecutive 250-ms windows
        // using >70% of real-time budget request a smooth FIR-only bypass; never silently truncate the IR.
        if(startNanos!=0){
            measuredFrames+=size/(width*ch);measuredNanos+=System.nanoTime()-startNanos;
            if(measuredFrames>=fs/4){double budget=1e9*measuredFrames/fs;slowWindows=measuredNanos>.70*budget?slowWindows+1:0;
                measuredFrames=measuredNanos=0;if(slowWindows>=3){active.reduceLoad();fir=false;firReason="FIR CPU budget exceeded; bypassed";}}
        }
    }
}
