package tv.prism.audio.dsp;

/** Optional PCM-only channel/level shaping. All OFF by default; doesn't create surround/object audio. */
public final class DspEffects {
    public final double balance,crossfeed,limiterDb,compressorThresholdDb,compressorRatio;
    public final boolean mono,limiter;
    private final int[] map;
    private final double[] gains;
    private final boolean[] inverted;
    public static DspEffects off(){return new DspEffects(0,false,0,null,null,null,false,-1,-18,1);}
    public DspEffects(double balance,boolean mono,double crossfeed,int[] channelMap,double[] gainDb,boolean[] polarity,boolean limiter,double limiterDb,double compressorThresholdDb,double compressorRatio){
        this.balance=DspPreset.valid(balance,-1,1,"balance");this.mono=mono;this.crossfeed=DspPreset.valid(crossfeed,0,1,"crossfeed");
        this.limiter=limiter;this.limiterDb=DspPreset.valid(limiterDb,-30,0,"limiter ceiling");this.compressorThresholdDb=DspPreset.valid(compressorThresholdDb,-60,0,"threshold");this.compressorRatio=DspPreset.valid(compressorRatio,1,20,"compression ratio");
        map=channelMap==null?new int[0]:channelMap.clone();gains=gainDb==null?new double[0]:gainDb.clone();inverted=polarity==null?new boolean[0]:polarity.clone();
        if(map.length>32||gains.length>32||inverted.length>32)throw new IllegalArgumentException("max 32 channels");
        for(int i:map)if(i<0||i>=map.length)throw new IllegalArgumentException("channel map outside layout");
        for(int i=0;i<gains.length;i++)gains[i]=Math.pow(10,DspPreset.valid(gains[i],-60,12,"channel gain")/20);
    }
    int inputChannel(int out,int count){return map.length==count?map[out]:out;}
    double gain(int out,int count){
        double g=(gains.length==count?gains[out]:1)*(inverted.length==count&&inverted[out]?-1:1);
        if(count==2){if(out==0&&balance>0)g*=1-balance;if(out==1&&balance<0)g*=1+balance;}return g;
    }
}
