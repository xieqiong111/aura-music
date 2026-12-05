package tv.prism.audio.dsp;

import java.util.*;
import java.nio.*;
/** Dependency-free reproducible numerical tests. A pass is NOT listening or TV HDMI evidence. */
public final class DspSelfTest {
    static int suites=0; static void suite(String s){suites++;System.out.println("PASS "+s);}
    static void ck(boolean ok,String s){if(!ok)throw new AssertionError(s);}
    static void near(double a,double b,double tol,String s){ck(Double.isFinite(a)&&Math.abs(a-b)<=tol,s+": "+a+" vs "+b);}
    interface Action {void go();}
    static void invalid(Action a){try{a.go();throw new AssertionError("must reject invalid request");}catch(IllegalArgumentException ignored){}}
    static byte[] impulse(float[][] v,int fs){
        int n=v[0].length,ch=v.length,data=n*ch*4;ByteBuffer b=ByteBuffer.allocate(44+data).order(ByteOrder.LITTLE_ENDIAN);
        b.put(new byte[]{'R','I','F','F'}).putInt(36+data).put(new byte[]{'W','A','V','E','f','m','t',' '}).putInt(16).putShort((short)3).putShort((short)ch).putInt(fs).putInt(fs*ch*4).putShort((short)(ch*4)).putShort((short)32).put(new byte[]{'d','a','t','a'}).putInt(data);
        for(int i=0;i<n;i++)for(int c=0;c<ch;c++)b.putFloat(v[c][i]);return b.array();
    }
    static PcmChain bank(int fs,int ch,DspPreset p,DspEffects e,WavImpulse ir){return new PcmChain(fs,ch,p,e,0,ir,0,0,true);}
    static double measuredDb(DspPreset p,int rate,double f){int total=rate/2;double[] i={0},o={0};PcmChain c=bank(rate,1,p,DspEffects.off(),null);double x=0,y=0;
        for(int k=0;k<total;k++){i[0]=.01*Math.sin(2*Math.PI*f*k/rate);c.frame(i,o);if(k>=total/2){x+=i[0]*i[0];y+=o[0]*o[0];}}
        return 10*Math.log10(y/x);
    }
    public static void main(String[] a) {
        String apo="Preamp: -3.1 dB\nFilter 1: ON PK Fc 1000 Hz Gain 6 dB Q 1\nFilter 2: OFF HSC Fc 9000 Hz Gain -4 dB Q 0.71";
        DspPreset p=DspPreset.parseApo(apo);near(p.responseDb(48000,1000),2.9,1e-7,"peak gain");near(p.suggestedPreampDb(48000),-6,1e-8,"headroom");
        near(DspPreset.parseApo(p.toApo()).responseDb(96000,1000),2.9,1e-8,"roundtrip");suite("APO + actual biquad amplitude + gain recommendation");
        invalid(()->DspPreset.parseApo("Include: secret.txt"));invalid(()->DspPreset.parseApo("Preamp: NaN dB"));invalid(()->DspPreset.parseApo("Filter: ON PK Fc 0 Hz Gain 0 dB Q 1"));
        invalid(()->DspPreset.parseApo("Preamp: 0 dB\nPreamp: -20 dB")); invalid(()->DspPreset.parseApo(String.join("\n",Collections.nCopies(33,"Filter: ON PK Fc 100 Hz Gain 0 dB Q 1"))));suite("malformed, oversized, unsupported imports rejected atomically");
        double worst=0;for(int fs:new int[]{32000,44100,48000,96000,192000,384000})for(DspPreset.Type t:DspPreset.Type.values()){
            DspPreset band=new DspPreset(Arrays.asList(new DspPreset.Band(t,2500,9,1.1,true)),-1.25);
            for(double f:new double[]{500,1500,3500,7000}){
                double target=band.responseDb(fs,f),meas=measuredDb(band,fs,f);
                near(meas,target,.025,"sine-grid "+t+"/"+fs+"/"+f);worst=Math.max(worst,Math.abs(meas-target));
            }
        }suite("168 sine transfer probes: all 7 filters × 6 sample rates × 4 frequencies, max error "+worst+" dB");
        for(int n:new int[]{10,15,31})for(String name:DspPreset.GEQ_NAMES){DspPreset s=DspPreset.geq(name,n);ck(s.bands.size()==n,"GEQ size");
            for(double f:new double[]{30,120,1000,10000})ck(Double.isFinite(s.responseDb(44100,f)),"GEQ finite");}
        suite("27 GEQ banks (10, 15 and 31 bands × 9 editable shapes)");
        DspPreset high=new DspPreset(Collections.singletonList(new DspPreset.Band(DspPreset.Type.PEAK,20000,24,20,true)),0);
        near(measuredDb(high,32000,6000),high.responseDb(32000,6000),.003,"Nyquist");suite("Nyquist clamp under 32 kHz stream");
        double[] in={.35,-.6},out=new double[2];PcmChain flat=bank(48000,2,DspPreset.flat(),DspEffects.off(),null);flat.frame(in,out);
        near(out[0],in[0],0,"flat L");near(out[1],in[1],0,"flat R");suite("flat PCM identity / channel independence");
        Random rng=new Random(42);double err=0;
        for(int len:new int[]{1,127,128,129,255,256,257,1025,3001}){
            double[] h=new double[len],x=new double[4600];for(int j=0;j<len;j++)h[j]=rng.nextGaussian()*.01;for(int j=0;j<x.length;j++)x[j]=rng.nextGaussian()*.1;
            Convolver v=new Convolver(h);for(int j=0;j<x.length;j++){double y=0;for(int k=0;k<=Math.min(j,len-1);k++)y+=h[k]*x[j-k];err=Math.max(err,Math.abs(y-v.sample(x[j])));}
        }near(err,0,1e-11,"FFT versus reference direct convolution");suite("zero-latency partitioned FFT vs linear reference (9 lengths), max error "+err);
        float[][] ir={{1,0,.25f},{0,.75f,0}};WavImpulse wav=WavImpulse.read(impulse(ir,48000));ck(wav.channels==2&&wav.frames==3,"WAV");
        PcmChain conv=bank(48000,2,DspPreset.flat(),DspEffects.off(),wav);in[0]=in[1]=1;conv.frame(in,out);near(out[0],1,0,"FIR L");near(out[1],0,0,"FIR R zero");in[0]=in[1]=0;conv.frame(in,out);near(out[0],0,0,"FIR L zero");near(out[1],.75,0,"FIR R");conv.frame(in,out);near(out[0],.25,0,"FIR tail");
        for(int rate:new int[]{24000,44100,96000}){double[][] res=wav.adapt(rate,0,0);near(Arrays.stream(res[0]).sum(),1.25,1e-12,"DC L");near(Arrays.stream(res[1]).sum(),.75,1e-12,"DC R");}
        near(wav.adapt(48000,0,1)[1][0],.75,0,"explicit source delay compensation");suite("stereo IR WAV, gain preservation, sample-rate adaptation + optional delay trim");
        invalid(()->WavImpulse.read(Arrays.copyOf(impulse(ir,48000),45)));invalid(()->WavImpulse.read(impulse(new float[][]{{Float.NaN}},48000)));
        float[][] many={new float[12000]};many[0][0]=1;WavImpulse big=WavImpulse.read(impulse(many,48000));invalid(()->big.adapt(96000,0,0));
        ck(!new PcmChain(48000,6,DspPreset.flat(),DspEffects.off(),0,wav,0,0,false).firReason.isEmpty(),"FIR unsupported route explicit");
        suite("malformed IR/nonfinite/CPU budget failure & explicit channel mismatch");
        Map<String,String> tags=Map.of("replaygain_track_gain","+8.0 dB","ReplayGain_Track_Peak","0.8","REPLAYGAIN_ALBUM_GAIN","-4.3 dB");
        ReplayGainTags tg=ReplayGainTags.read(tags,ReplayGainTags.Mode.TRACK),ag=ReplayGainTags.read(tags,ReplayGainTags.Mode.ALBUM);near(tg.gainDb,8,0,"track");near(ag.gainDb,-4.3,0,"album");
        near(ReplayGainTags.effectiveDb(tg.gainDb,tg.linearPeak,true),-20*Math.log10(.8),1e-12,"prevent track clip");
        ck(!ReplayGainTags.read(Map.of("REPLAYGAIN_TRACK_GAIN","4 dB"),ReplayGainTags.Mode.ALBUM).hasGain,"no silent per-track album fallback");suite("ReplayGain track/album separation & peak guarded gain");
        DspEffects eq=new DspEffects(0,false,0,new int[]{1,0},new double[]{0,-6},new boolean[]{true,false},false,-1,-18,1);
        PcmChain swap=bank(48000,2,DspPreset.flat(),eq,null);in[0]=.1;in[1]=.5;swap.frame(in,out);near(out[0],-.5,0,"swap+polarity");near(out[1],.1*Math.pow(10,-6/20.0),1e-14,"gain");
        PcmChain lim=bank(48000,2,DspPreset.flat(),new DspEffects(0,true,0,null,null,null,true,-6,-18,1),null);in[0]=3;in[1]=2;lim.frame(in,out);near(out[0],Math.pow(10,-6/20.0),1e-12,"instant linked limiter ceiling");near(out[0],out[1],0,"mono");suite("mapping, polarity, independent gain, mono and no-lookahead limiter ceiling");
        PcmChain drc=bank(48000,1,DspPreset.flat(),new DspEffects(0,false,0,null,null,null,false,-1,-20,4),null);double[] one={1},yo={0};for(int k=0;k<48000;k++)drc.frame(one,yo);near(20*Math.log10(yo[0]),-15,.001,"compressor static level");
        PcmChain feed=bank(48000,2,DspPreset.flat(),new DspEffects(0,false,1,null,null,null,false,-1,-18,1),null);in[0]=1;in[1]=0;for(int k=0;k<1000;k++)feed.frame(in,out);near(out[1],1.0/3,.001,"crossfeed low frequency coupling");suite("linked DRC transfer and bounded stereo crossfeed");
        SpectrumTap tap=new SpectrumTap();int bins=32,at=14;double minimum=Math.max(20,48000.0/2048),freq=minimum*Math.pow(20000/minimum,at/(bins-1.0));tap.begin();for(int i=0;i<4096;i++)tap.append(.5*Math.sin(2*Math.PI*i*freq/48000));tap.end();
        double[] db=tap.analyze(48000,bins);near(db[at],20*Math.log10(.5),.02,"spectrum amplitude");tap.clear();ck(tap.analyze(48000,32).length==0,"stale spectrum");suite("on-demand spectral dBFS and flush");
        DspPreset table=DspPreset.parseApo("frequency,gain,q\n1000,2.5,1.2");near(table.responseDb(48000,1000),2.5,1e-9,"compact PEQ");
        PcmChain load=bank(48000,1,DspPreset.flat(),DspEffects.off(),WavImpulse.read(impulse(new float[][]{{.5f}},48000)));load.reduceLoad();double[] xx={1},vv={0};load.frame(xx,vv);near(vv[0],.5,1e-12,"load fade starts wet");for(int i=0;i<480;i++)load.frame(xx,vv);near(vv[0],1,1e-12,"load fallback dry");ck(!load.firRunning(),"overload bypassed");suite("compact PEQ table and overload FIR-only transition");
        System.out.println("TOTAL "+suites+" suites; CPU/JVM only, not TV/hardware validation.");
    }
}
