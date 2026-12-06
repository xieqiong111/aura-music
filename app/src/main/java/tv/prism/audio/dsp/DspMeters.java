package tv.prism.audio.dsp;

/** Peak/RMS for the most recently processed buffer; clips cumulative since flush. Not true-peak metering. */
public final class DspMeters {
    public final double peak,rms;public final long clippedSamples;
    public final int sampleRate,channels,pcmEncoding,outputPcmEncoding;
    public final boolean firActive;public final String firReason;
    DspMeters(double peak,double rms,long clipped,int fs,int n,int pcm,boolean fir,String why){
        this(peak,rms,clipped,fs,n,pcm,pcm,fir,why);
    }
    DspMeters(double peak,double rms,long clipped,int fs,int n,int inPcm,int outPcm,boolean fir,String why){
        this.peak=peak;this.rms=rms;this.clippedSamples=clipped;sampleRate=fs;channels=n;pcmEncoding=inPcm;outputPcmEncoding=outPcm;firActive=fir;firReason=why;
    }
}
