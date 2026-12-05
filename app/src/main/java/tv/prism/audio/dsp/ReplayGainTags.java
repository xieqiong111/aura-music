package tv.prism.audio.dsp;

import java.util.Locale;
import java.util.Map;

/** Read existing REPLAYGAIN_* tags only: does not claim to scan loudness. */
public final class ReplayGainTags {
    public enum Mode { OFF, TRACK, ALBUM }
    public final boolean hasGain, hasPeak;
    public final double gainDb,linearPeak;
    private ReplayGainTags(boolean g,Double db,Double p){hasGain=g;gainDb=db==null?0:db;hasPeak=p!=null;linearPeak=p==null?0:p;}
    public static ReplayGainTags read(Map<String,String> tags,Mode mode){
        if(mode==Mode.OFF||tags==null)return new ReplayGainTags(false,null,null);
        String prefix="REPLAYGAIN_"+(mode==Mode.ALBUM?"ALBUM":"TRACK");Double db=null,peak=null;
        for(Map.Entry<String,String> kv:tags.entrySet()) {
            if(kv.getKey()==null||kv.getValue()==null)continue;
            String k=kv.getKey().trim().toUpperCase(Locale.ROOT),v=kv.getValue().trim();
            if(v.length()>48)continue;
            try{
                if(k.equals(prefix+"_GAIN")){double z=Double.parseDouble(v.replaceFirst("(?i)\\s*dB$","").trim());if(z>=-60&&z<=30)db=z;}
                if(k.equals(prefix+"_PEAK")){double z=Double.parseDouble(v);if(z>0&&z<=32)peak=z;}
            }catch(NumberFormatException ignored){}
        }
        // Do not silently fall from album normalization to per-track gain.
        return new ReplayGainTags(db!=null,db,peak);
    }
    public static double effectiveDb(double gainDb,double peak,boolean guard) {
        DspPreset.valid(gainDb,-60,30,"ReplayGain dB");DspPreset.valid(peak,0,32,"ReplayGain linear peak");
        return guard&&peak>0?Math.min(gainDb,-20*Math.log10(peak)):gainDb;
    }
}
