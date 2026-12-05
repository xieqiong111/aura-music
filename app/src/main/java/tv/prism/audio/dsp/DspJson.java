package tv.prism.audio.dsp;

import org.json.*;
import java.util.*;

/** Private portable EQ schema; no executable APO commands or filesystem references. */
public final class DspJson {
    private DspJson(){}
    private static void only(JSONObject o,String... keys) throws JSONException {
        Set<String> set=new HashSet<>(Arrays.asList(keys)); Iterator<String> i=o.keys();
        while(i.hasNext()) if(!set.contains(i.next())) throw new JSONException("Unknown EQ field");
    }
    private static double numeric(JSONObject o,String key)throws JSONException { Object v=o.get(key); if(!(v instanceof Number))throw new JSONException("Expected number: "+key);return ((Number)v).doubleValue(); }
    public static DspPreset parse(String text) {
        if(text==null||text.length()>65536)throw new IllegalArgumentException("max 64 KiB");
        boolean quoted=false,escaped=false;int depth=0;
        for(int i=0;i<text.length();i++){char c=text.charAt(i);if(quoted){if(escaped)escaped=false;else if(c=='\\')escaped=true;else if(c=='"')quoted=false;}
            else if(c=='"')quoted=true;else if(c=='{'||c=='['){if(++depth>5)throw new IllegalArgumentException("EQ JSON nesting");}
            else if(c=='}'||c==']'){if(--depth<0)throw new IllegalArgumentException("EQ JSON nesting");}}
        if(quoted||depth!=0)throw new IllegalArgumentException("EQ JSON structure");
        try{
            JSONTokener tk=new JSONTokener(text); Object root=tk.nextValue(); if(!(root instanceof JSONObject)||tk.nextClean()!=0)throw new JSONException("Expected one EQ object");
            JSONObject o=(JSONObject)root; only(o,"version","preampDb","bands");
            if(numeric(o,"version")!=1)throw new JSONException("Unsupported EQ version");
            JSONArray bs=o.getJSONArray("bands");if(bs.length()>32)throw new JSONException("max 32 bands");
            List<DspPreset.Band> b=new ArrayList<>();for(int i=0;i<bs.length();i++){
                JSONObject x=bs.getJSONObject(i);only(x,"type","hz","gainDb","q","enabled");
                Object on=x.get("enabled");if(!(on instanceof Boolean))throw new JSONException("Expected enabled boolean");
                b.add(new DspPreset.Band(DspPreset.Type.valueOf(x.getString("type")),numeric(x,"hz"),numeric(x,"gainDb"),numeric(x,"q"),(Boolean)on));
            }
            return new DspPreset(b,numeric(o,"preampDb"));
        }catch(JSONException e){throw new IllegalArgumentException("Invalid EQ JSON: "+e.getMessage(),e);}
    }
    public static String serialize(DspPreset preset){
        try{
            JSONArray a=new JSONArray();
            for(DspPreset.Band b:preset.bands)a.put(new JSONObject().put("type",b.type.name()).put("hz",b.hz).put("gainDb",b.gainDb).put("q",b.q).put("enabled",b.enabled));
            return new JSONObject().put("version",1).put("preampDb",preset.preampDb).put("bands",a).toString();
        }catch(JSONException e){throw new IllegalArgumentException("Invalid EQ",e);}
    }
}
