package tv.prism.audio.dsp;

import static org.junit.Assert.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import java.nio.*;
import java.util.Collections;

/** Can run on an isolated TV/emulator; independent of NAS files or account. */
@RunWith(AndroidJUnit4.class)
public final class DspAndroidTest {
    @Test public void boundedPortableJsonRoundTripsAndRejectsUnknownFeatures() {
        DspPreset p=DspPreset.parseApo("Preamp: -2 dB\nFilter 1: ON HSC Fc 5000 Hz Gain 3 dB Q 0.71");
        DspPreset a=DspJson.parse(DspJson.serialize(p));assertEquals(p.responseDb(48000,7777),a.responseDb(48000,7777),1e-10);
        for(String s:new String[]{"{}","{\"version\":2,\"preampDb\":0,\"bands\":[]}","{\"version\":1,\"preampDb\":0,\"bands\":[],\"include\":\"other\"}","[[[[[[[[[[]]]]]]]]]]"}){
            try{DspJson.parse(s);fail("invalid preset accepted");}catch(IllegalArgumentException expected){}
        }
    }
    @Test public void liveGainSlewsRatherThanStepping()throws Exception{
        AuraAudioProcessor p=new AuraAudioProcessor();p.configure(new AudioProcessor.AudioFormat(48000,2,C.ENCODING_PCM_16BIT));p.flush(AudioProcessor.StreamMetadata.DEFAULT);
        p.setPreset(new DspPreset(Collections.emptyList(),-12));ByteBuffer in=ByteBuffer.allocateDirect(4096*4).order(ByteOrder.nativeOrder());
        for(int i=0;i<8192;i++)in.putShort((short)10000);in.flip();p.queueInput(in);ByteBuffer result=p.getOutput();int last=10000;
        for(int i=0;i<4096;i++){int updated=result.getShort();assertEquals(updated,result.getShort());assertTrue(Math.abs(updated-last)<=9);last=updated;}
        assertEquals(2512,last,1);assertEquals(0,p.meters().clippedSamples);p.reset();
    }
}
