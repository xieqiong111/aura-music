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

    @Test public void fourLayerReportStrictlySeparatesSourceDecoderAppOutputAndEndpoint() {
        SignalFacts.FourLayerInput input = new SignalFacts.FourLayerInput();
        input.sourceOriginNote = "飞牛原始接口请求；服务端是否转码：未证实";
        input.containerMime = "audio/flac";
        input.sampleMime = "audio/flac";
        input.sourceSpecSummary = "96000 Hz / 2 声道 / 2800 kbps / 未知源位深";
        input.catalogSummary = "50000000 B / 24 bit / 96000 Hz / 2 声道";
        input.decoderName = "c2.android.flac.decoder";
        input.decoderType = "系统软件";
        input.sinkInputSummary = "PCM 24-bit / 96000 Hz / 2 声道 · DSP 输出 Float32";
        input.modeName = "DSP";
        input.dspSummary = "PCM 处理（DSP 输出 Float32）；3 个有效 EQ 滤波器";
        input.audioTrackSummary = "PCM · PCM float · 96000 Hz / 2 声道";
        input.sampleRateChangeSummary = "未观察到";
        input.routeLabel = "HDMI eARC";
        input.trackPassthroughSummary = "系统未声明可用";
        input.routeCapabilitiesSummary = "HDMI eARC（API33+ DirectProfiles）：Dolby TrueHD；多声道/PCM 声明最高 8 声道";

        String report = SignalFacts.formatFourLayerReport(input);
        int i1 = report.indexOf("【1. 源格式】");
        int i2 = report.indexOf("【2. 解码格式】");
        int i3 = report.indexOf("【3. 应用输出】");
        int i4 = report.indexOf("【4. 终端实际输入】");
        assertTrue(i1 >= 0 && i2 > i1 && i3 > i2 && i4 > i3);
        assertTrue(report.contains("曲库登记（非输出）"));
        assertTrue(report.contains("c2.android.flac.decoder"));
        assertTrue(report.contains("DSP 输出 Float32"));
        assertTrue(report.contains("HDMI eARC"));
        assertTrue(report.contains("未知（Android 应用层无法读取功放/回音壁/电视音频 DSP 实际输入"));
        assertTrue(report.contains("不能据此认定 bit-perfect"));
    }
}
