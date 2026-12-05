package tv.prism.audio.signal;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Map;

public final class SignalFactsTest {
    @Test public void formatIsNotProofOfPresentation() {
        assertTrue(SignalFacts.objectMetadata("audio/eac3-joc",null).contains("未证实"));
        assertTrue(SignalFacts.objectMetadata("audio/true-hd",null).contains("未核实"));
        assertFalse(SignalFacts.objectMetadata("audio/eac3",null).contains("Dolby Atmos"));
        assertTrue(SignalFacts.objectMetadata("audio/vnd.dts.hd",null).contains("未核实"));
        assertFalse(SignalFacts.objectMetadata(null,"foo.Atmos.mkv").contains("Dolby Atmos"));
    }
    @Test public void pathRequiresRuntimeEvidence() {
        assertTrue(SignalFacts.trackPath(false,true,false,false,"PCM").contains("未知"));
        assertTrue(SignalFacts.trackPath(true,true,false,false,"24 bit").startsWith("PCM"));
        assertTrue(SignalFacts.trackPath(true,false,false,true,"E-AC-3").contains("不等同"));
        assertTrue(SignalFacts.trackPath(true,false,true,false,"encoded").contains("载波"));
    }
    @Test public void albumModeNeverSilentlySwitchesToTrackGain() {
        Map<String,String> t=Map.of("REPLAYGAIN_TRACK_GAIN","-6.60 dB","REPLAYGAIN_TRACK_PEAK","1.01");
        assertFalse(SignalFacts.gain(t,"ALBUM").present);
        assertTrue(SignalFacts.gain(t,"TRACK").present);
        assertEquals(-6.6,SignalFacts.gain(t,"TRACK").db,0.00001);
        assertEquals(1.01,SignalFacts.gain(t,"TRACK").peak,0.00001);
        assertFalse(SignalFacts.gain(Map.of("REPLAYGAIN_TRACK_GAIN","NaN"),"TRACK").present);
        assertFalse(SignalFacts.gain(t,"OFF").present);
    }
}
