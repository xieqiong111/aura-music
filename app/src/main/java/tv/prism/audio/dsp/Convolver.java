package tv.prism.audio.dsp;

/** Zero added buffering latency: direct 128-tap head, overlap-add frequency-domain partitioned tail. */
final class Convolver {
    private static final int B=128,N=2*B;
    private static final double[] COS=new double[B],SIN=new double[B];
    static{for(int i=0;i<B;i++){COS[i]=Math.cos(2*Math.PI*i/N);SIN[i]=Math.sin(2*Math.PI*i/N);}}
    private static void fft(double[] re,double[] im,boolean inverse){
        for(int i=1,j=0;i<N;i++){int bit=N>>1;for(; (j&bit)!=0;bit>>=1)j^=bit;j^=bit;if(i<j){double t=re[i];re[i]=re[j];re[j]=t;t=im[i];im[i]=im[j];im[j]=t;}}
        for(int len=2;len<=N;len*=2){int half=len/2,step=N/len;for(int i=0;i<N;i+=len){for(int j=0,k=0;j<half;j++,k+=step){double wr=COS[k],wi=inverse?SIN[k]:-SIN[k];int a=i+j,b=a+half;
            double tr=wr*re[b]-wi*im[b],ti=wr*im[b]+wi*re[b];re[b]=re[a]-tr;im[b]=im[a]-ti;re[a]+=tr;im[a]+=ti;
        }}}
        if(inverse)for(int i=0;i<N;i++){re[i]/=N;im[i]/=N;}
    }
    private final double[] head,history=new double[B],future=new double[B],overlap=new double[B],yr=new double[N],yi=new double[N];
    private final double[][] hr,hi,xr,xi;
    private int write=0,slot=0;
    Convolver(double[] taps){
        head=java.util.Arrays.copyOf(taps,Math.min(B,taps.length));int parts=(taps.length-1)/B;
        hr=new double[parts][N];hi=new double[parts][N];xr=new double[parts][N];xi=new double[parts][N];
        for(int p=0;p<parts;p++){int off=(p+1)*B;System.arraycopy(taps,off,hr[p],0,Math.min(B,taps.length-off));fft(hr[p],hi[p],false);}
    }
    double sample(double x){
        history[write]=x;double y=future[write];int n=write;for(double v:head){y+=v*history[n];n=(n-1)&(B-1);}
        if(++write==B){write=0;if(hr.length!=0)advance();}return y;
    }
    private void advance(){
        int pcount=hr.length;
        double[] r=xr[slot],i=xi[slot];System.arraycopy(history,0,r,0,B);java.util.Arrays.fill(r,B,N,0);java.util.Arrays.fill(i,0);
        fft(r,i,false);java.util.Arrays.fill(yr,0);java.util.Arrays.fill(yi,0);
        int index=slot;
        for(int p=0;p<pcount;p++){double[] a=xr[index],b=xi[index],c=hr[p],d=hi[p];
            for(int k=0;k<N;k++){yr[k]+=a[k]*c[k]-b[k]*d[k];yi[k]+=a[k]*d[k]+b[k]*c[k];}if(--index<0)index=pcount-1;
        }
        fft(yr,yi,true);for(int n=0;n<B;n++){future[n]=overlap[n]+yr[n];overlap[n]=yr[n+B];}
        if(++slot==pcount)slot=0;
    }
}
