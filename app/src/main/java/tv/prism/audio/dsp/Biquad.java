package tv.prism.audio.dsp;

/** Real, normalized second-order transfer H(z)=(b0+b1 z^-1+b2 z^-2)/(1+a1 z^-1+a2 z^-2). */
final class Biquad {
    final double b0,b1,b2,a1,a2;
    Biquad(double b0,double b1,double b2,double a0,double a1,double a2){this.b0=b0/a0;this.b1=b1/a0;this.b2=b2/a0;this.a1=a1/a0;this.a2=a2/a0;}
    static Biquad design(DspPreset.Band b,int fs){
        DspPreset.valid(fs,4000,768000,"sample rate");
        double w=2*Math.PI*Math.min(.49*fs,b.hz)/fs,c=Math.cos(w),s=Math.sin(w),h=s/(2*b.q),A=Math.pow(10,b.gainDb/40),v=2*Math.sqrt(A)*h;
        switch(b.type){
            case PEAK:return new Biquad(1+h*A,-2*c,1-h*A,1+h/A,-2*c,1-h/A);
            case LOW_SHELF:return new Biquad(A*((A+1)-(A-1)*c+v),2*A*((A-1)-(A+1)*c),A*((A+1)-(A-1)*c-v),(A+1)+(A-1)*c+v,-2*((A-1)+(A+1)*c),(A+1)+(A-1)*c-v);
            case HIGH_SHELF:return new Biquad(A*((A+1)+(A-1)*c+v),-2*A*((A-1)+(A+1)*c),A*((A+1)+(A-1)*c-v),(A+1)-(A-1)*c+v,2*((A-1)-(A+1)*c),(A+1)-(A-1)*c-v);
            case LOW_PASS:return new Biquad((1-c)*.5,1-c,(1-c)*.5,1+h,-2*c,1-h);
            case HIGH_PASS:return new Biquad((1+c)*.5,-(1+c),(1+c)*.5,1+h,-2*c,1-h);
            case NOTCH:return new Biquad(1,-2*c,1,1+h,-2*c,1-h);
            case BAND_PASS:return new Biquad(h,0,-h,1+h,-2*c,1-h);
            default:throw new AssertionError();
        }
    }
    double responseDb(double w){
        double c=Math.cos(w),c2=Math.cos(2*w),s=Math.sin(w),s2=Math.sin(2*w);
        double nr=b0+b1*c+b2*c2,ni=b1*s+b2*s2,dr=1+a1*c+a2*c2,di=a1*s+a2*s2;
        return 10*Math.log10(Math.max(1e-24,(nr*nr+ni*ni)/(dr*dr+di*di)));
    }
}
