package tv.prism.audio.dsp;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import java.nio.*;
import java.util.Collections;

/** JVM exercise of actual Media3 BaseAudioProcessor lifecycle on in-memory PCM. No AudioTrack hardware. */
public final class Media3AdapterCheck {
    static void ck(boolean b,String s){if(!b)throw new AssertionError(s);}
    static void near(double a,double b,double abs,String s){ck(Double.isFinite(a)&&Math.abs(a-b)<=abs,s+" "+a+" <> "+b);}
    static ByteBuffer buf(int n){return ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder());}
    public static void main(String[] args)throws Exception{
        AuraAudioProcessor p=new AuraAudioProcessor();AudioProcessor.AudioFormat fmt=new AudioProcessor.AudioFormat(48000,2,C.ENCODING_PCM_16BIT);
        p.configure(fmt);p.flush();ck(p.isActive(),"DSP sink active");
        ByteBuffer b=buf(65536*2);for(int i=-32768;i<=32767;i++)b.putShort((short)i);b.flip();
        p.queueInput(b);ByteBuffer o=p.getOutput();for(int i=-32768;i<=32767;i++)ck(o.getShort()==i,"flat PCM16 changed "+i);
        System.out.println("PASS all 65,536 PCM16 integer codes through real Media3 BaseAudioProcessor");
        p.setConfiguration(new DspPreset(Collections.emptyList(),-12),DspEffects.off(),0,0,true,null,0,0);
        b=buf(4800*4);for(int i=0;i<4800*2;i++)b.putShort((short)10000);b.flip();p.queueInput(b);o=p.getOutput();int last=10000,maxStep=0;
        for(int i=0;i<4800;i++){int now=o.getShort();ck(o.getShort()==now,"stereo changed");maxStep=Math.max(maxStep, Math.abs(now-last));last=now;}
        near(last,10000*Math.pow(10,-.6),1,"target after transition");ck(maxStep<=9,"gain changed abruptly");System.out.println("PASS live -12 dB transition: max sample delta "+maxStep+"/32768 (20 ms)");
        p.setPreset(new DspPreset(Collections.emptyList(),12));p.configure(new AudioProcessor.AudioFormat(44100,1,C.ENCODING_PCM_FLOAT));p.flush();
        p.spectrumDb(32); // Arm on-demand spectrum tap before feeding audio.
        b=buf(4*4096);for(int i=0;i<4096;i++)b.putFloat((float)(.8*Math.sin(2*Math.PI*1000*i/44100)));b.flip();p.queueInput(b);
        o=p.getOutput();while(o.hasRemaining())ck(Math.abs(o.getFloat())<=1,"overload unbounded");
        DspMeters m=p.meters();ck(m.channels==1&&m.sampleRate==44100&&m.clippedSamples>100&&m.peak>3&&m.rms>1,"meter");
        double[] spec=p.spectrumDb(32);ck(spec.length==32,"spectrum unavailable");
        System.out.println("PASS PCM-float meters, clipping and spectrum after real Media3 format change");
        boolean rejected=false;try{p.configure(new AudioProcessor.AudioFormat(48000,2,C.ENCODING_AC3));}catch(AudioProcessor.UnhandledAudioFormatException exception){rejected=true;}
        ck(rejected,"encoded AC-3 must not enter PCM DSP");p.queueEndOfStream();ck(p.isEnded(),"EOS");p.reset();ck(p.meters().sampleRate==0,"stale meters");
        System.out.println("PASS encoded input rejected, EOS and reset; no simulated hardware claims.");

        AuraAudioProcessor hiRes=new AuraAudioProcessor(true);
        AudioProcessor.AudioFormat out24=hiRes.configure(new AudioProcessor.AudioFormat(96000,2,C.ENCODING_PCM_24BIT));
        ck(out24.encoding==C.ENCODING_PCM_FLOAT,"24-bit input must upgrade to Float32 output");
        hiRes.flush();
        int[] samples24={1,-1,257,-257,0x123456,-0x123456};
        ByteBuffer b24=buf(samples24.length*3);
        for(int v:samples24){
            b24.put((byte)(v&0xFF));b24.put((byte)((v>>8)&0xFF));b24.put((byte)((v>>16)&0xFF));
        }
        b24.flip();
        hiRes.queueInput(b24);
        ByteBuffer f24=hiRes.getOutput();
        ck(f24.remaining()==samples24.length*4,"3-byte 24-bit input must produce 4-byte float output");
        for(int v:samples24){
            float got=f24.getFloat();
            double expected=v/8388608.0;
            near(got,expected,1e-7,"24-bit LSB lost in Float32 path for "+v);
        }
        ck(hiRes.meters().pcmEncoding==C.ENCODING_PCM_24BIT && hiRes.meters().outputPcmEncoding==C.ENCODING_PCM_FLOAT,"24-bit -> Float32 meters mismatch");
        System.out.println("PASS 24-bit LE -> Float32 output preserves LSB (< 1e-7) without 16-bit truncation");

        AudioProcessor.AudioFormat out24Be=hiRes.configure(new AudioProcessor.AudioFormat(96000,1,C.ENCODING_PCM_24BIT_BIG_ENDIAN));
        ck(out24Be.encoding==C.ENCODING_PCM_FLOAT,"24-bit BE input must upgrade to Float32");
        hiRes.flush();
        int vBe=0x010203;
        ByteBuffer b24Be=buf(3);
        b24Be.put((byte)((vBe>>16)&0xFF));b24Be.put((byte)((vBe>>8)&0xFF));b24Be.put((byte)(vBe&0xFF));
        b24Be.flip();
        hiRes.queueInput(b24Be);
        near(hiRes.getOutput().getFloat(),vBe/8388608.0,1e-7,"24-bit BE LSB mismatch");
        System.out.println("PASS 24-bit BE -> Float32 output preserves LSB (< 1e-7)");
    }
}
