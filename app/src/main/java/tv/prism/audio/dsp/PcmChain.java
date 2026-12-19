package tv.prism.audio.dsp;

import java.util.ArrayList;
import java.util.List;

/** Playback-thread-owned DSP state. No allocations in frame() and no file/network calls. */
final class PcmChain {
    final int channels,sampleRate; final boolean firActive; final String firReason;
    final boolean hasFilters, hasDynamics, hasStereoFx, identity;
    private final Biquad[] filters;
    private final double[][] z1,z2;
    private final Convolver[] conv;
    private final double gain;
    private final int[] mapping;
    private final double[] channelGain;
    private final DspEffects effects;
    private final double feedAlpha,limit,release,attack,threshold;
    private double lowL,lowR,env,attenuation=1;
    private int fadeFir=-1; // -1 wet, positive ramp to dry; zero no longer computes convolution
    boolean firRunning(){return firActive&&fadeFir!=0;}
    void reduceLoad(){if(firActive&&fadeFir<0)fadeFir=Math.max(1,sampleRate/100);}
    PcmChain(int rate,int channels,DspPreset preset,DspEffects effects,double replayDb,WavImpulse impulse,double irGain,int trim,boolean rejectInvalidFir){
        this.sampleRate=rate;this.channels=channels;this.effects=effects;
        DspPreset.valid(channels,1,32,"PCM channels");DspPreset.valid(rate,4000,768000,"sample rate");
        List<Biquad> f=new ArrayList<>();for(DspPreset.Band b:preset.bands)if(b.enabled && (b.gainDb!=0||b.type.ordinal()>2))f.add(Biquad.design(b,rate));
        filters=f.toArray(new Biquad[0]); z1=new double[channels][filters.length];z2=new double[channels][filters.length];
        gain=Math.pow(10,(preset.preampDb+replayDb)/20);
        mapping=new int[channels];channelGain=new double[channels];
        for(int c=0;c<channels;c++){mapping[c]=effects.inputChannel(c,channels);channelGain[c]=effects.gain(c,channels);}
        feedAlpha=1-Math.exp(-2*Math.PI*700/rate);limit=Math.pow(10,effects.limiterDb/20);release=Math.exp(-1/(rate*.100));attack=Math.exp(-1/(rate*.010));threshold=Math.pow(10,effects.compressorThresholdDb/20);
        Convolver[] fir=null;String reason="";
        if(impulse!=null)try{
            if(channels>2 || (impulse.channels!=1&&impulse.channels!=channels))throw new IllegalArgumentException("IR channel layout mismatch");
            double[][] taps=impulse.adapt(rate,irGain,trim);fir=new Convolver[channels];
            for(int c=0;c<channels;c++)fir[c]=new Convolver(taps[impulse.channels==1?0:c]);
        }catch(IllegalArgumentException e){if(rejectInvalidFir)throw e;reason=e.getMessage();fir=null;}
        conv=fir;firActive=conv!=null;firReason=reason;
        hasFilters=filters.length>0;
        hasDynamics=effects.compressorRatio!=1||effects.limiter;
        hasStereoFx=channels==2&&(effects.crossfeed!=0||effects.mono);
        boolean identityMap=true;
        boolean unitGain=Math.abs(gain-1.0)<=1e-12;
        for(int c=0;c<channels;c++){
            if(mapping[c]!=c)identityMap=false;
            if(Math.abs(channelGain[c]-1.0)>1e-12)unitGain=false;
        }
        identity=!hasFilters&&!firActive&&!hasStereoFx&&!hasDynamics&&identityMap&&unitGain;
    }
    void frame(double[] input,double[] out){
        double peak=0;
        final boolean runFir=conv!=null&&fadeFir!=0;
        for(int c=0;c<channels;c++){
            double x=input[mapping[c]]*gain*channelGain[c];
            if(hasFilters){
                double[] a=z1[c],b=z2[c];
                for(int k=0;k<filters.length;k++){Biquad h=filters[k];double y=h.b0*x+a[k];a[k]=h.b1*x-h.a1*y+b[k];b[k]=h.b2*x-h.a2*y;x=y;}
            }
            if(runFir){double wet=conv[c].sample(x);x=fadeFir<0?wet:x+(wet-x)*(fadeFir/(double)Math.max(1,sampleRate/100));}
            out[c]=x;
        }
        if(fadeFir>0)fadeFir--;
        if(hasStereoFx){
            double l=out[0],r=out[1];
            if(effects.crossfeed!=0){lowL+=feedAlpha*(l-lowL);lowR+=feedAlpha*(r-lowR);double a=effects.crossfeed*.5;out[0]=(l+a*lowR)/(1+a);out[1]=(r+a*lowL)/(1+a);}
            if(effects.mono){double avg=.5*(out[0]+out[1]);out[0]=out[1]=avg;}
        }
        if(hasDynamics){
            for(int c=0;c<channels;c++)peak=Math.max(peak,Math.abs(out[c]));
            double g=1;
            if(effects.compressorRatio!=1){double t=peak>env?attack:release;env=t*env+(1-t)*peak;
                if(env>threshold)g=Math.pow(env/threshold,1/effects.compressorRatio-1);}
            if(effects.limiter){double bound=peak*g>limit?limit/(peak*g):1;
                attenuation=bound<attenuation?bound:release*attenuation+(1-release)*bound;g*=attenuation;}
            for(int c=0;c<channels;c++)out[c]*=g;
        }
    }
}
