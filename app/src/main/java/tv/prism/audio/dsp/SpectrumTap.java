package tv.prism.audio.dsp;

/** Last 2048 output frames, first channel. Writer is the playback thread. Read-side analysis is on demand only. */
final class SpectrumTap {
    private static final int SIZE=2048,MASK=SIZE-1;
    private final float[] ring=new float[SIZE];private int pos,count;private volatile long sequence;
    void begin(){sequence++;}
    void append(double v){ring[pos]=(float)v;pos=(pos+1)&MASK;if(count<SIZE)count++;}
    void end(){sequence++;}
    void clear(){begin();pos=count=0;end();}
    /** Hann-window Goertzel probes on a log axis; relative dBFS, not calibrated acoustic measurements. */
    double[] analyze(int rate,int bins){
        DspPreset.valid(bins,8,64,"spectrum bins");if(rate<=0)return new double[0];float[] samples=new float[SIZE];boolean ok=false;
        for(int k=0;k<3&&!ok;k++){long stamp=sequence;if((stamp&1)!=0)continue;int p=pos,n=count;if(n<SIZE)return new double[0];
            for(int j=0;j<SIZE;j++)samples[j]=ring[(p+j)&MASK];ok=stamp==sequence;}
        if(!ok)return new double[0];double window=0;for(int j=0;j<SIZE;j++){double w=.5-.5*Math.cos(2*Math.PI*j/(SIZE-1));samples[j]*=w;window+=w;}
        double min=Math.max(20.0,rate/(double)SIZE),max=Math.min(20000.0,rate*.49);double[] db=new double[bins];
        for(int i=0;i<bins;i++){double omega=2*Math.PI*min*Math.pow(max/min,(double)i/(bins-1))/rate,k=2*Math.cos(omega),d1=0,d2=0;
            for(float x:samples){double d=x+k*d1-d2;d2=d1;d1=d;}double mag=2*Math.sqrt(Math.max(0,d1*d1+d2*d2-k*d1*d2))/window;db[i]=20*Math.log10(Math.max(mag,1e-6));}return db;
    }
}
