package tv.prism.audio.dsp;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Parses only small uncompressed RIFF/WAVE impulse responses, never music streams. */
public final class WavImpulse {
    public static final int MAX_BYTES=1024*1024, MAX_SOURCE_FRAMES=32768;
    public final int sampleRate, channels, frames;
    private final double[][] taps;
    private WavImpulse(double[][] taps,int sampleRate){this.taps=taps;this.sampleRate=sampleRate;channels=taps.length;frames=taps[0].length;}
    private static void check(boolean ok,String msg){if(!ok)throw new IllegalArgumentException(msg);}
    private static boolean tag(byte[] b,int p,String s){for(int i=0;i<4;i++)if(b[p+i]!=(byte)s.charAt(i))return false;return true;}
    public static WavImpulse read(byte[] bytes){
        check(bytes!=null&&bytes.length>=44&&bytes.length<=MAX_BYTES,"IR size 44 bytes..1 MiB");ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        check(tag(bytes,0,"RIFF") && tag(bytes,8,"WAVE"),"IR requires RIFF/WAVE");
        long riff=(b.getInt(4)&0xffffffffL)+8; check(riff==bytes.length,"invalid WAV RIFF size");
        int format=0,ch=0,rate=0,bits=0,block=0,start=-1,len=0;boolean fmt=false;int p=12;
        while(p+8<=riff){long n=b.getInt(p+4)&0xffffffffL;int base=p+8;check(n<=riff-base,"truncated WAV chunk");int limit=base+(int)n;
            if(tag(bytes,p,"fmt ")){
                check(!fmt&&n>=16,"invalid/duplicate fmt");fmt=true;format=b.getShort(base)&65535;ch=b.getShort(base+2)&65535;rate=b.getInt(base+4);block=b.getShort(base+12)&65535;bits=b.getShort(base+14)&65535;
                check(ch==1||ch==2,"mono/stereo IR only");check(rate>=8000&&rate<=384000,"IR sample rate");
                check((format==1&&(bits==16||bits==24||bits==32))||(format==3&&bits==32),"IR: PCM16/24/32 or IEEE float32 only");
                check(block==ch*(bits/8)&&b.getInt(base+8)==rate*block,"invalid WAV alignment/rate");
            } else if(tag(bytes,p,"data")){check(start<0,"duplicate data");start=base;len=(int)n;}
            p=limit+(int)(n&1);check(p<=riff,"truncated WAV padding");
        }
        check(p==riff && fmt && start>=0 && len>0 && len%block==0 && len/block<=MAX_SOURCE_FRAMES,"invalid or oversized WAV impulse");
        int frames=len/block;double[][] h=new double[ch][frames];b.position(start);double peak=0;
        for(int i=0;i<frames;i++)for(int c=0;c<ch;c++){
            double v;if(format==3)v=b.getFloat();else if(bits==16)v=b.getShort()/32768.0;else if(bits==24){int val=(b.get()&255)|((b.get()&255)<<8)|(b.get()<<16);v=val/8388608.0;}else v=b.getInt()/2147483648.0;
            check(v>=-8&&v<=8,"invalid/nonfinite IR sample");h[c][i]=v;peak=Math.max(peak,Math.abs(v));
        }
        check(peak>0,"silent IR");return new WavImpulse(h,rate);
    }
    /** About 3 million complex band-products/s/channel budget; reject excess instead of silently shortening. */
    public static int maxTaps(int fs){return Math.max(1024,Math.min(16384,8192*48000/Math.max(1,fs)));}
    /** Explicit trim in SOURCE frames. Resample FIR kernels (not input PCM); preserve DC gain. */
    double[][] adapt(int rate,double gainDb,int trim){
        check(trim>=0&&trim<frames,"invalid FIR trim");DspPreset.valid(gainDb,-30,12,"FIR gain");DspPreset.valid(rate,4000,768000,"PCM rate");
        double ratio=(double)rate/sampleRate;int n=(int)Math.ceil((frames-trim)*ratio);
        check(n>0&&n<=maxTaps(rate),"IR exceeds tap budget at "+rate+" Hz (max "+maxTaps(rate)+")");
        double gain=Math.pow(10,gainDb/20);double[][] out=new double[channels][n];
        if(rate==sampleRate){for(int c=0;c<channels;c++)for(int i=0;i<n;i++)out[c][i]=taps[c][trim+i]*gain;return out;}
        // Project each source-time impulse onto a windowed-sinc output grid. Per-tap DC normalization
        // handles source zero-time and finite-end boundaries without changing gain of a unit impulse.
        final double cutoff=Math.min(1,1/ratio), radius=10/cutoff;
        double[] kernel=new double[(int)Math.ceil(2*radius)+3];
        for(int j=trim;j<frames;j++){double t=(j-trim)*ratio,sum=0;int a=Math.max(0,(int)Math.ceil(t-radius)),b=Math.min(n-1,(int)Math.floor(t+radius));
            for(int i=a;i<=b;i++){double d=i-t,x=Math.PI*cutoff*d,win=.5+.5*Math.cos(Math.PI*d/radius),w=Math.abs(x)<1e-12?1:Math.sin(x)/x;kernel[i-a]=cutoff*w*win;sum+=kernel[i-a];}
            if(Math.abs(sum)<1e-10)throw new IllegalArgumentException("IR resampling near singular boundary");
            for(int c=0;c<channels;c++){double v=taps[c][j]*gain/sum;if(v!=0)for(int i=a;i<=b;i++)out[c][i]+=v*kernel[i-a];}
        }
        return out;
    }
}
