package tv.prism.audio.signal;

import java.util.Locale;
import java.util.Map;

/** Pure interpretation rules; never promote an inferred container label into an end-to-end claim. */
public final class SignalFacts {
    private SignalFacts() {}
    public static String objectMetadata(String parsedMime, String codec) {
        String mime = parsedMime == null ? "" : parsedMime.toLowerCase(Locale.ROOT);
        String cc = codec == null ? "" : codec.toLowerCase(Locale.ROOT).trim();
        if ("audio/eac3-joc".equals(mime) || "ec+3".equals(cc)) return "轨道标记 E-AC-3 JOC（Dolby Atmos）；终端呈现未证实";
        if ("audio/true-hd".equals(mime) || "audio/truehd".equals(mime)) return "TrueHD；未核实 Atmos 对象元数据";
        if ("audio/vnd.dts.uhd;profile=p2".equals(mime)) return "轨道标记 DTS-UHD P2；终端呈现未证实";
        if (mime.contains("dts")) return "DTS 音轨；未核实 DTS:X 对象元数据";
        return "未检测到对象标记（不等于没有）";
    }
    public static String trackPath(boolean initialized, boolean pcm, boolean iec61937, boolean offload, String label) {
        if (!initialized) return "未知（尚无有效 AudioTrack）";
        if (pcm) return "PCM · " + label;
        if (iec61937) return "IEC 61937 载波 · 不推测 AVR 解码格式";
        if (offload) return "压缩音频 Offload · " + label + "（不等同 HDMI 直通）";
        return "压缩音频 · " + label + "（应用端；功放接收未验证）";
    }
    public static final class FourLayerInput {
        public String sourceOriginNote = "";
        public String containerMime = "未知";
        public String sampleMime = "未知";
        public String codec = "";
        public String sourceSpecSummary = "未知";
        public String catalogSummary = "";
        public String decoderName = "";
        public String decoderType = "未知";
        public String sinkInputSummary = "未知或未产生 PCM";
        public String modeName = "";
        public String dspSummary = "旁路";
        public String replayGainSummary = "关闭";
        public String dspMetersSummary = "";
        public String audioTrackSummary = "未知（尚无有效 AudioTrack）";
        public String sampleRateChangeSummary = "未知";
        public String routeLabel = "未知";
        public String trackPassthroughSummary = "未知";
        public String routeCapabilitiesSummary = "";
        public String publicError = "";
    }

    public static String formatFourLayerReport(FourLayerInput in) {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("【1. 源格式】").append('\n');
        sb.append("音源：").append(in.sourceOriginNote).append('\n');
        sb.append("容器：").append(in.containerMime).append("   音频编码：").append(in.sampleMime).append('\n');
        sb.append("源轨：").append(in.sourceSpecSummary).append('\n');
        if (in.catalogSummary != null && !in.catalogSummary.isEmpty()) {
            sb.append("曲库登记（非输出）：").append(in.catalogSummary).append('\n');
        }
        sb.append("对象标记：").append(objectMetadata(in.sampleMime, in.codec)).append('\n');

        sb.append("【2. 解码格式】").append('\n');
        String decLabel = (in.decoderName != null && !in.decoderName.isEmpty())
            ? in.decoderName + " · " + in.decoderType
            : "未知 / 可能未经过解码器（直通路径）";
        sb.append("实际解码器：").append(decLabel).append('\n');
        sb.append("进入音频输出前：").append(in.sinkInputSummary).append('\n');

        sb.append("【3. 应用输出】").append('\n');
        sb.append("模式：").append(in.modeName).append(" · 应用 DSP：").append(in.dspSummary).append('\n');
        sb.append("ReplayGain：").append(in.replayGainSummary).append('\n');
        if (in.dspMetersSummary != null && !in.dspMetersSummary.isEmpty()) {
            sb.append(in.dspMetersSummary).append('\n');
        }
        sb.append("应用 AudioTrack：").append(in.audioTrackSummary).append('\n');
        sb.append("应用采样率变化：").append(in.sampleRateChangeSummary).append('\n');
        sb.append("AudioTrack 实际路由：").append(in.routeLabel)
            .append("；此轨直通能力：").append(in.trackPassthroughSummary).append('\n');
        if (in.routeCapabilitiesSummary != null && !in.routeCapabilitiesSummary.isEmpty()) {
            sb.append("设备能力矩阵：").append(in.routeCapabilitiesSummary).append('\n');
        }
        if (in.publicError != null && !in.publicError.isEmpty()) {
            sb.append("播放错误：").append(in.publicError).append('\n');
        }

        sb.append("【4. 终端实际输入】").append('\n');
        sb.append("未知（Android 应用层无法读取功放/回音壁/电视音频 DSP 实际输入；电视厂商音效、eARC 协商后的最终位深/采样率及 Atmos/DTS:X 对象呈现需以功放或电视面板显示为准，不能据此认定 bit-perfect）。");
        return sb.toString();
    }

    public static final class Gain {
        public final double db, peak;
        public final boolean present;
        Gain(double db, double peak, boolean present){ this.db=db; this.peak=peak; this.present=present; }
    }
    public static Gain gain(Map<String,String> tags,String mode) {
        if (!"ALBUM".equals(mode) && !"TRACK".equals(mode)) return new Gain(0,0,false);
        String k="REPLAYGAIN_"+mode+"_";
        try {
            String s=tags.get(k+"GAIN");
            if(s==null) return new Gain(0,0,false);
            double db=Double.parseDouble(s.replaceAll("(?i)\\s*dB\\s*$","").trim());
            if(!Double.isFinite(db) || Math.abs(db)>60) return new Gain(0,0,false);
            double p=0;
            try { String pv=tags.get(k+"PEAK"); if(pv!=null) p=Double.parseDouble(pv.trim()); } catch(NumberFormatException ignored) {}
            if(!Double.isFinite(p)||p<0||p>64) p=0;
            return new Gain(db,p,true);
        } catch (NumberFormatException bad) { return new Gain(0,0,false); }
    }
}
