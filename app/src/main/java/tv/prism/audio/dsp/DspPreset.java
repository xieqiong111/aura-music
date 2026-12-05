package tv.prism.audio.dsp;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Immutable PCM configuration. Source metadata, output capability and DSP are separate concepts. */
public final class DspPreset {
    public enum Type { PEAK, LOW_SHELF, HIGH_SHELF, LOW_PASS, HIGH_PASS, NOTCH, BAND_PASS }
    public static final class Band {
        public final Type type;
        public final double hz, gainDb, q;
        public final boolean enabled;
        public Band(Type type, double hz, double gainDb, double q, boolean enabled) {
            this.type=Objects.requireNonNull(type); this.hz=valid(hz,20,20000,"frequency (Hz)");
            this.gainDb=valid(gainDb,-24,24,"gain (dB)"); this.q=valid(q,.1,20,"Q"); this.enabled=enabled;
        }
    }
    public final List<Band> bands;
    public final double preampDb;
    public DspPreset(List<Band> bands,double preampDb) {
        if (bands==null || bands.size()>32) throw new IllegalArgumentException("max 32 EQ bands");
        for (Band b:bands) Objects.requireNonNull(b);
        this.bands=Collections.unmodifiableList(new ArrayList<>(bands)); this.preampDb=valid(preampDb,-30,12,"preamp");
    }
    public static DspPreset flat() { return new DspPreset(Collections.emptyList(),0); }
    public static double valid(double v,double lo,double hi,String label) {
        if (!(v>=lo && v<=hi)) throw new IllegalArgumentException(label+" outside ["+lo+", "+hi+"]");
        return v;
    }
    public double responseDb(int sampleRate,double frequency) {
        valid(frequency,0,sampleRate*.5,"probe frequency"); double db=preampDb;
        for (Band b:bands) if (b.enabled) db+=Biquad.design(b,sampleRate).responseDb(2*Math.PI*frequency/sampleRate);
        return db;
    }
    /** Estimate across a dense log grid plus band centers. Does not guarantee against all music intersample peaks. */
    public double suggestedPreampDb(int sampleRate) {
        double max=0, hi=Math.min(20000,sampleRate*.499);
        List<Biquad> filters=new ArrayList<>(); for(Band b:bands) if(b.enabled) filters.add(Biquad.design(b,sampleRate));
        for(int i=0;i<=2049+bands.size();i++) {
            double f=i==0?0:i<=2048?10*Math.pow(hi/10,(i-1)/2047.0):i==2049?sampleRate*.5:Math.min(hi,bands.get(i-2050).hz);
            double db=0; for(Biquad c:filters) db+=c.responseDb(2*Math.PI*f/sampleRate);
            max=Math.max(max,db);
        }
        return -Math.min(30,max);
    }

    private static final String N="([+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?:[eE][+-]?\\d+)?)";
    private static final Pattern PRE=Pattern.compile("(?i)^Preamp\\s*:\\s*"+N+"\\s*dB$");
    private static final Pattern FIL=Pattern.compile("(?i)^Filter(?:\\s+\\d+)?\\s*:\\s*(ON|OFF)\\s+([A-Za-z0-9]+)\\s+Fc\\s+"+N+"\\s*Hz(?:\\s+Gain\\s+"+N+"\\s*dB)?(?:\\s+Q\\s+"+N+")?$");
    /** Strict APO/AutoEq subset. No includes, file access, shell commands, or silent feature dropping. */
    public static DspPreset parseApo(String text) {
        if(text==null||text.length()>65536) throw new IllegalArgumentException("max 64 KiB EQ text");
        String lower=text.trim().toLowerCase(Locale.ROOT);if(lower.startsWith("frequency,")||lower.startsWith("frequency ")||lower.startsWith("frequency\t")||lower.startsWith("hz,")||lower.startsWith("hz ")||lower.startsWith("hz\t"))return parseTable(text);
        double pre=0; boolean any=false,sawPre=false; int lineNo=0; List<Band> out=new ArrayList<>();
        for(String raw:text.replace("\ufeff","").split("\\r?\\n")) {
            lineNo++; String s=raw.split("#",2)[0].trim(); if(s.isEmpty())continue;
            Matcher pm=PRE.matcher(s); if(pm.matches()) { if(sawPre) throw new IllegalArgumentException("duplicate preamp"); pre=Double.parseDouble(pm.group(1)); any=sawPre=true; continue; }
            Matcher m=FIL.matcher(s); if(!m.matches()) throw new IllegalArgumentException("unsupported EQ format on line "+lineNo);
            String t=m.group(2).toUpperCase(Locale.ROOT); Type type;
            switch(t) {
                case "PK": case "PEQ": case "PEAK": type=Type.PEAK; break;
                case "LS": case "LSC": type=Type.LOW_SHELF; break;
                case "HS": case "HSC": type=Type.HIGH_SHELF; break;
                case "LP": case "LPQ": type=Type.LOW_PASS; break;
                case "HP": case "HPQ": type=Type.HIGH_PASS; break;
                case "NO": case "NOTCH": type=Type.NOTCH; break;
                case "BP": type=Type.BAND_PASS; break;
                default: throw new IllegalArgumentException("unsupported filter on line "+lineNo);
            }
            if((type==Type.PEAK||type==Type.LOW_SHELF||type==Type.HIGH_SHELF)&&m.group(4)==null) throw new IllegalArgumentException("missing gain on line "+lineNo);
            out.add(new Band(type,Double.parseDouble(m.group(3)),m.group(4)==null?0:Double.parseDouble(m.group(4)),m.group(5)==null?Math.sqrt(.5):Double.parseDouble(m.group(5)),m.group(1).equalsIgnoreCase("ON")));
            if(out.size()>32) throw new IllegalArgumentException("max 32 EQ bands"); any=true;
        }
        if(!any) throw new IllegalArgumentException("empty EQ");
        return new DspPreset(out,pre);
    }
    /** Compact table import: header "frequency,gain,q" (or whitespace), followed by peak filters. */
    public static DspPreset parseTable(String text) {
        if(text==null||text.length()>65536)throw new IllegalArgumentException("max 64 KiB");
        String[] rows=text.trim().split("\\r?\\n");if(rows.length<2)throw new IllegalArgumentException("empty PEQ table");
        if(!rows[0].trim().matches("(?i)(?:frequency|hz)(?:\\s*,\\s*|\\s+)gain(?:db)?(?:\\s*,\\s*|\\s+)q"))throw new IllegalArgumentException("expected frequency,gain,q");
        List<Band> b=new ArrayList<>();for(int i=1;i<rows.length;i++){String line=rows[i].split("#",2)[0].trim();if(line.isEmpty())continue;
            String[] cols=line.split("(?:\\s*,\\s*|\\s+)");if(cols.length!=3)throw new IllegalArgumentException("malformed PEQ table row "+(i+1));
            b.add(new Band(Type.PEAK,Double.parseDouble(cols[0]),Double.parseDouble(cols[1]),Double.parseDouble(cols[2]),true));
            if(b.size()>32)throw new IllegalArgumentException("max 32 EQ bands");}
        if(b.isEmpty())throw new IllegalArgumentException("empty PEQ table");return new DspPreset(b,0);
    }
    public String toApo() {
        StringBuilder sb=new StringBuilder("Preamp: ").append(preampDb).append(" dB\n");
        final String[] types={"PK","LSC","HSC","LPQ","HPQ","NO","BP"}; int n=1;
        for(Band b:bands) sb.append("Filter ").append(n++).append(": ").append(b.enabled?"ON ":"OFF ").append(types[b.type.ordinal()]).append(" Fc ").append(b.hz).append(" Hz").append(b.type.ordinal()<3?" Gain "+b.gainDb+" dB":"").append(" Q ").append(b.q).append('\n');
        return sb.toString();
    }
    public static final String[] GEQ_NAMES={"Flat","Pop","Rock","Jazz","Classical","Vocal","ACG","J-Pop","Bass Boost"};
    private static final double[][] SHAPES={
        {0,0,0,0,0,0,0,0,0,0},{1,2,2,-1,-1,1,2,2,1,0},{3,2,1,-1,-2,0,2,3,2,1},
        {2,1,0,-1,0,1,1,2,2,1},{1,1,0,0,0,0,0,1,1,1},{-2,-2,-1,0,1,2,3,2,0,-1},
        {2,1,0,-1,0,1,2,1,2,1},{2,2,0,-1,0,2,1,2,1,1},{5,4,3,1,0,0,0,0,0,0}};
    public static double[] geqCenters(int n) {
        switch(n){
            case 10:return new double[]{31.5,63,125,250,500,1000,2000,4000,8000,16000};
            case 15:return new double[]{25,40,63,100,160,250,400,630,1000,1600,2500,4000,6300,10000,16000};
            case 31:return new double[]{20,25,31.5,40,50,63,80,100,125,160,200,250,315,400,500,630,800,1000,1250,1600,2000,2500,3150,4000,5000,6300,8000,10000,12500,16000,20000};
            default:throw new IllegalArgumentException("GEQ: 10, 15 or 31 bands");
        }
    }
    public static DspPreset geq(double[] gainDb,double preampDb){
        double[] f=geqCenters(gainDb.length); List<Band> out=new ArrayList<>(); double oct=gainDb.length==10?1:gainDb.length==15?2.0/3:1.0/3;
        double q=Math.sqrt(Math.pow(2,oct))/(Math.pow(2,oct)-1);
        for(int i=0;i<f.length;i++) out.add(new Band(Type.PEAK,f[i],gainDb[i],q,true));
        return new DspPreset(out,preampDb);
    }
    public static DspPreset geq(String name,int n) {
        int k=Arrays.asList(GEQ_NAMES).indexOf(name); if(k<0)throw new IllegalArgumentException("unknown GEQ preset");
        double[] f=geqCenters(n),g=new double[n],s=SHAPES[k];
        for(int i=0;i<n;i++){double pos=Math.max(0,Math.min(9,Math.log(f[i]/31.5)/Math.log(2)));int l=(int)pos;g[i]=s[l]+(s[Math.min(9,l+1)]-s[l])*(pos-l);}
        return geq(g,0);
    }
}
