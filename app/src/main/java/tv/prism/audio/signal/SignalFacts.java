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
