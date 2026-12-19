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
    private volatile int fs,ch,pcm,outPcm;private volatile boolean preferFloatOutput,forceInt16Output;
    private final java.util.concurrent.atomic.AtomicReference<Job> pending=new java.util.concurrent.atomic.AtomicReference<>();private PcmChain active,old;

    public AuraAudioProcessor(){this(false);}
    public AuraAudioProcessor(boolean preferFloatOutput){this.preferFloatOutput=preferFloatOutput;}
    public synchronized void setPreferFloatOutput(boolean enable){this.preferFloatOutput=enable;}
    public synchronized void setForceInt16Output(boolean force){this.forceInt16Output=force;}
    public static boolean isSupportedInputEncoding(int encoding){
        return encoding==C.ENCODING_PCM_8BIT
            || encoding==C.ENCODING_PCM_16BIT
            || encoding==C.ENCODING_PCM_16BIT_BIG_ENDIAN
            || encoding==C.ENCODING_PCM_24BIT
            || encoding==C.ENCODING_PCM_24BIT_BIG_ENDIAN
            || encoding==C.ENCODING_PCM_32BIT
            || encoding==C.ENCODING_PCM_32BIT_BIG_ENDIAN
            || encoding==C.ENCODING_PCM_FLOAT
            || encoding==C.ENCODING_PCM_FLOAT_BIG_ENDIAN;
    }
    private static int bytesPerSample(int encoding){
        if(encoding==C.ENCODING_PCM_8BIT)return 1;
        if(encoding==C.ENCODING_PCM_16BIT||encoding==C.ENCODING_PCM_16BIT_BIG_ENDIAN)return 2;
        if(encoding==C.ENCODING_PCM_24BIT||encoding==C.ENCODING_PCM_24BIT_BIG_ENDIAN)return 3;
        if(encoding==C.ENCODING_PCM_32BIT||encoding==C.ENCODING_PCM_32BIT_BIG_ENDIAN
            ||encoding==C.ENCODING_PCM_FLOAT||encoding==C.ENCODING_PCM_FLOAT_BIG_ENDIAN)return 4;
        throw new IllegalArgumentException("unsupported PCM encoding "+encoding);
    }
    private static double readNormalizedSample(ByteBuffer input,int encoding){
        switch(encoding){
            case C.ENCODING_PCM_8BIT:
                return ((input.get()&0xFF)-128)/128.0;
            case C.ENCODING_PCM_16BIT:
                return input.getShort()/32768.0;
            case C.ENCODING_PCM_16BIT_BIG_ENDIAN:{
                int hi=input.get();int lo=input.get()&0xFF;
                return (short)((hi<<8)|lo)/32768.0;
            }
            case C.ENCODING_PCM_24BIT:{
                int b0=input.get()&0xFF;int b1=input.get()&0xFF;int b2=input.get();
                int s24=(b2<<16)|(b1<<8)|b0;
                return s24/8388608.0;
            }
            case C.ENCODING_PCM_24BIT_BIG_ENDIAN:{
                int b0=input.get();int b1=input.get()&0xFF;int b2=input.get()&0xFF;
                int s24=(b0<<16)|(b1<<8)|b2;
                return s24/8388608.0;
            }
            case C.ENCODING_PCM_32BIT:
                return input.getInt()/2147483648.0;
            case C.ENCODING_PCM_32BIT_BIG_ENDIAN:{
                int b0=input.get()&0xFF;int b1=input.get()&0xFF;int b2=input.get()&0xFF;int b3=input.get()&0xFF;
                int s32=(b0<<24)|(b1<<16)|(b2<<8)|b3;
                return s32/2147483648.0;
            }
            case C.ENCODING_PCM_FLOAT:
                return input.getFloat();
            case C.ENCODING_PCM_FLOAT_BIG_ENDIAN:{
                int b0=input.get()&0xFF;int b1=input.get()&0xFF;int b2=input.get()&0xFF;int b3=input.get()&0xFF;
                return Float.intBitsToFloat((b0<<24)|(b1<<16)|(b2<<8)|b3);
            }
            default:
                throw new IllegalArgumentException("unsupported PCM encoding "+encoding);
        }
    }
    private long measuredFrames=0,measuredNanos=0;private int slowWindows=0;
    private int ramp,progress;private double[] in=new double[0],cur=new double[0],prev=new double[0];
    private final SpectrumTap spectrum=new SpectrumTap();
    private volatile long spectrumActiveUntilMs=0L;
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
    public double[] spectrumDb(int bins){spectrumActiveUntilMs=System.currentTimeMillis()+5000L;return spectrum.analyze(fs,bins);}
    public DspMeters meters(){return new DspMeters(peak,rms,clips,fs,ch,pcm,outPcm,fir,firReason);}
    @Override protected AudioProcessor.AudioFormat onConfigure(AudioProcessor.AudioFormat fmt)throws AudioProcessor.UnhandledAudioFormatException{
        if(!isSupportedInputEncoding(fmt.encoding)||fmt.sampleRate<4000||fmt.sampleRate>768000||fmt.channelCount<1||fmt.channelCount>32)throw new AudioProcessor.UnhandledAudioFormatException(fmt);
        int targetEncoding;
        if(forceInt16Output)targetEncoding=C.ENCODING_PCM_16BIT;
        else if(preferFloatOutput)targetEncoding=C.ENCODING_PCM_FLOAT;
        else targetEncoding=fmt.encoding==C.ENCODING_PCM_16BIT?C.ENCODING_PCM_16BIT:C.ENCODING_PCM_FLOAT;
        return new AudioProcessor.AudioFormat(fmt.sampleRate,fmt.channelCount,targetEncoding);
    }
    @Override protected synchronized void onFlush(AudioProcessor.StreamMetadata metadata){
        fs=Math.max(0,inputAudioFormat.sampleRate);ch=Math.max(0,inputAudioFormat.channelCount);pcm=inputAudioFormat.encoding;outPcm=outputAudioFormat.encoding;
        if(fs>0&&ch>0){active=chain(preset,effects,replayDb,impulse,irGain,trim,false);in=new double[ch];cur=new double[ch];prev=new double[ch];}
        else active=null;
        old=null;pending.set(null);measuredFrames=measuredNanos=0;slowWindows=0;ramp=Math.max(1,fs/50);progress=0;peak=rms=0;clips=0;spectrum.clear();
        fir=active!=null&&active.firActive;firReason=active==null?"":active.firReason;
    }
    @Override protected synchronized void onReset(){active=old=null;pending.set(null);fs=ch=pcm=outPcm=0;in=cur=prev=new double[0];peak=rms=0;clips=0;spectrum.clear();fir=false;firReason="";}
    @Override public void queueInput(ByteBuffer input){
        int size=input.remaining();if(size==0)return;
        if(active==null)throw new IllegalStateException("unconfigured DSP");
        int inWidth=bytesPerSample(pcm);
        int outWidth=outPcm==C.ENCODING_PCM_FLOAT?4:2;
        if(size%(inWidth*ch)!=0)throw new IllegalArgumentException("unaligned PCM buffer");
        int frames=size/(inWidth*ch);
        int outSize=frames*ch*outWidth;
        input.order(ByteOrder.nativeOrder());ByteBuffer out=replaceOutputBuffer(outSize).order(ByteOrder.nativeOrder());
        // At most two live banks during a 20-ms transition. Coalesce faster updates.
        // Nonblocking transfer: a control-thread FFT build never stalls the audio callback.
        if(old==null){Job p=pending.getAndSet(null);
            if(p!=null){slowWindows=0;measuredFrames=measuredNanos=0;old=active;active=p.chain;progress=0;fir=active.firActive;firReason=active.firReason;}}
        long startNanos=active.firRunning()&&fir?System.nanoTime():0;double max=0,power=0;long clipped=0;
        final boolean tapSpectrum=System.currentTimeMillis()<=spectrumActiveUntilMs;
        final int encoding=pcm;
        final boolean floatOut=outWidth==4;
        if(tapSpectrum)spectrum.begin();
        if(old==null&&active.identity){
            for(int f=0;f<frames;f++){
                for(int c=0;c<ch;c++){
                    double x;
                    if(encoding==C.ENCODING_PCM_16BIT)x=input.getShort()/32768.0;
                    else if(encoding==C.ENCODING_PCM_24BIT){int b0=input.get()&0xFF;int b1=input.get()&0xFF;int b2=input.get();x=((b2<<16)|(b1<<8)|b0)/8388608.0;}
                    else if(encoding==C.ENCODING_PCM_FLOAT)x=input.getFloat();
                    else x=readNormalizedSample(input,encoding);
                    if(Double.isNaN(x)||Double.isInfinite(x))x=0;
                    double absX=Math.abs(x);
                    if(absX>max)max=absX;
                    power+=x*x;
                    if(x>1||x< -1)clipped++;
                    if(x>1)x=1;else if(x< -1)x=-1;
                    if(tapSpectrum&&c==0)spectrum.append(x);
                    if(floatOut)out.putFloat((float)x);else out.putShort((short)Math.max(-32768,Math.min(32767,Math.round(x*32768.0))));
                }
            }
        }else{
            while(input.hasRemaining()){
                for(int c=0;c<ch;c++){
                    double x;
                    if(encoding==C.ENCODING_PCM_16BIT)x=input.getShort()/32768.0;
                    else if(encoding==C.ENCODING_PCM_24BIT){int b0=input.get()&0xFF;int b1=input.get()&0xFF;int b2=input.get();x=((b2<<16)|(b1<<8)|b0)/8388608.0;}
                    else if(encoding==C.ENCODING_PCM_FLOAT)x=input.getFloat();
                    else x=readNormalizedSample(input,encoding);
                    in[c]=Double.isNaN(x)||Double.isInfinite(x)?0:x;
                }
                active.frame(in,cur);if(old!=null){old.frame(in,prev);double w=(++progress)/(double)ramp;
                    if(w>=1)old=null;else for(int c=0;c<ch;c++)cur[c]=prev[c]+(cur[c]-prev[c])*w;}
                for(int c=0;c<ch;c++){double x=cur[c];double absX=Math.abs(x);if(absX>max)max=absX;power+=x*x;
                    if(x>1||x< -1)clipped++;if(x>1)x=1;else if(x< -1)x=-1;
                    if(tapSpectrum&&c==0)spectrum.append(x);if(floatOut)out.putFloat((float)x);else out.putShort((short)Math.max(-32768,Math.min(32767,Math.round(x*32768.0))));
                }
            }
        }
        if(tapSpectrum)spectrum.end();peak=max;rms=Math.sqrt(power/((double)frames*ch));clips+=clipped;out.flip();
        // Observe this device, not just a tap-count estimate. Three consecutive 250-ms windows
        // using >70% of real-time budget request a smooth FIR-only bypass; never silently truncate the IR.
        if(startNanos!=0){
            measuredFrames+=frames;measuredNanos+=System.nanoTime()-startNanos;
            if(measuredFrames>=fs/4){double budget=1e9*measuredFrames/fs;slowWindows=measuredNanos>.70*budget?slowWindows+1:0;
                measuredFrames=measuredNanos=0;if(slowWindows>=3){active.reduceLoad();fir=false;firReason="FIR CPU budget exceeded; bypassed";}}
        }
    }
}
