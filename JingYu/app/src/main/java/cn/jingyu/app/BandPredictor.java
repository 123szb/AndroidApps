package cn.jingyu.app;

import java.util.Arrays;

/**
 * Silent walk-forward test of independent low-frequency lines. No audio output.
 * Each model is fitted before inspecting any sample in the scored block.
 */
final class BandPredictor {
    static final class Result {
        final double beforeDb, afterDb, coverage, peakHz;
        // Same 50 ms blocks starting at sample 96000. PCM16 sample units squared.
        final double[] residualPower;
        final boolean[] active;
        Result(double beforeDb, double afterDb, double coverage, double peakHz,
               double[] residualPower,boolean[] active) {
            this.beforeDb=beforeDb;
            this.afterDb=afterDb;
            this.coverage=coverage;
            this.peakHz=peakHz;
            this.residualPower=residualPower;
            this.active=active;
        }
    }

    private static final int RATE=48000, START=2*RATE, STEP=RATE/20;
    private static final int STRIDE=12, FS=RATE/STRIDE, TAPS=144, N=4096, QUARTER=N/4;
    private static final double TAU=2*Math.PI, BIN=FS/(double)N;
    private static final int LO=40, HI=400, MAX_TONES=4;
    private static final double[] FILTER=lowPass();
    private final double[] re=new double[N], im=new double[N], power=new double[N/2];
    private final double[] hann=new double[N], small=new double[QUARTER];
    private final double[] x=new double[4], y=new double[4], predicted=new double[STEP];
    private final double[] weight=new double[HI+1], frequencySum=new double[HI+1];
    private final double[] cos=new double[N/2], sin=new double[N/2];
    private final int[] reverse=new int[N];

    private BandPredictor() {
        for (int i=0;i<N;i++) {
            hann[i]=1-Math.cos(TAU*i/N);
            reverse[i]=Integer.reverse(i) >>> (32-Integer.numberOfTrailingZeros(N));
        }
        for (int i=0;i<N/2;i++) {
            cos[i]=Math.cos(TAU*i/N);
            sin[i]=-Math.sin(TAU*i/N);
        }
        for (int i=0;i<QUARTER;i++) small[i]=1-Math.cos(TAU*i/QUARTER);
    }

    static Result evaluate(short[] pcm,int aheadMs) {
        if (pcm.length<=START || aheadMs<0 || aheadMs>500)
            throw new IllegalArgumentException("Need >2 s of 48 kHz PCM and 0–500 ms lead");
        return new BandPredictor().run(pcm,aheadMs*48);
    }

    private Result run(short[] pcm,int lead) {
        // Ring entries are delayed FIR outputs. The newest raw sample included
        // in any fitting window is always target - lead - 1, even for lead=0.
        double[] ring=new double[N];
        double[] residualPower=new double[(pcm.length-START+STEP-1)/STEP];
        boolean[] active=new boolean[residualPower.length];
        int filtered=0, used=0;
        double before=0, after=0;
        for (int target=START;target<pcm.length;target+=STEP) {
            int stop=target-lead;
            while (filtered*STRIDE+TAPS<=stop) {
                int first=filtered*STRIDE;
                double sum=0;
                for (int j=0;j<TAPS;j++) sum+=pcm[first+j]*FILTER[j];
                ring[filtered&(N-1)]=sum;
                filtered++;
            }
            int base=filtered&(N-1);
            for (int i=0;i<N;i++) re[reverse[i]]=ring[(base+i)&(N-1)]*hann[i];
            Arrays.fill(im,0);
            fft();
            for (int i=0;i<power.length;i++) power[i]=re[i]*re[i]+im[i]*im[i];

            int count=Math.min(STEP,pcm.length-target);
            Arrays.fill(predicted,0);
            int accepted=0;
            double origin=(filtered-N)*STRIDE+(TAPS-1)*0.5;
            for (int k=(int)(LO/BIN);k<=Math.ceil(HI/BIN) && accepted<MAX_TONES;k++) {
                if (power[k]<0.25*N*N || power[k]<=power[k-1] || power[k]<power[k+1]) continue;
                double floor=0;
                for (int d=3;d<=12;d++) floor+=power[k-d]+power[k+d];
                if (power[k]<floor) continue; // Require 20x mean local power.
                double l=Math.sqrt(power[k-1]), r=Math.sqrt(power[k+1]);
                double f=BIN*(k+2*(r-l)/(l+2*Math.sqrt(power[k])+r));
                if (fit(ring,base,f,(target-origin)/RATE,count)) {
                    accepted++;
                    k+=5;
                }
            }
            int block=(target-START)/STEP;
            active[block]=accepted>0;
            if (active[block]) used+=count;
            double blockSum=0;
            for (int i=0;i<count;i++) {
                double actual=pcm[target+i], residual=actual-predicted[i];
                before+=actual*actual;
                blockSum+=residual*residual;
            }
            residualPower[block]=blockSum/count;
            after+=blockSum;
        }
        int n=pcm.length-START, strongest=0;
        for (int i=LO;i<=HI;i++) if (weight[i]>weight[strongest]) strongest=i;
        double hz=strongest==0?0:frequencySum[strongest]/weight[strongest];
        return new Result(db(before/n),db(after/n),used/(double)n,hz,residualPower,active);
    }

    private boolean fit(double[] data,int base,double f,double time,int count) {
        // Demodulate separately in four disjoint historical subwindows.
        // A lone transient or changing fundamental must not pass as a steady line.
        double w=TAU*f/FS, c=Math.cos(w), s=Math.sin(w), u=1, v=0;
        double ax=0, ay=0;
        for (int q=0;q<4;q++) {
            double a=0,b=0;
            for (int j=0;j<QUARTER;j++) {
                double sample=data[(base+q*QUARTER+j)&(N-1)]*small[j];
                a+=sample*u;
                b-=sample*v;
                double next=c*u-s*v;
                v=s*u+c*v;
                u=next;
            }
            ax+=(x[q]=2*a/QUARTER);
            ay+=(y[q]=2*b/QUARTER);
        }
        ax*=0.25;
        ay*=0.25;
        double mag=ax*ax+ay*ay;
        if (mag<1) return false;
        double error=0;
        for (int q=0;q<4;q++) {
            double dx=x[q]-ax, dy=y[q]-ay;
            double e=(dx*dx+dy*dy)/mag;
            if (e>0.16) return false;
            error+=e;
        }
        if (error>0.24 || f<LO-0.02 || f>HI+0.02) return false;
        // The longer Hann windows give little weight to a recent abrupt stop.
        // Recheck the last available 64 ms, never the future scoring block.
        double tailX=0,tailY=0;
        for (int i=0;i<256;i++) {
            double next=c*u+s*v;
            v=c*v-s*u;
            u=next;
            double value=data[(base-1-i)&(N-1)]/128;
            tailX+=value*u;
            tailY-=value*v;
        }
        double dx=tailX-ax, dy=tailY-ay;
        if (dx*dx+dy*dy>0.32*mag) return false;
        double scale=0.95-error;
        int bin=(int)Math.round(f);
        double energy=mag*scale*scale*count;
        weight[bin]+=energy;
        frequencySum[bin]+=energy*f;
        // Advance the line from its actual FIR centre time through the requested
        // lead. All predicted samples are committed before scoring this block.
        w=TAU*f/RATE;
        c=Math.cos(w); s=Math.sin(w);
        u=Math.cos(TAU*f*time); v=Math.sin(TAU*f*time);
        for (int j=0;j<count;j++) {
            predicted[j]+=scale*(ax*u-ay*v);
            double next=c*u-s*v;
            v=s*u+c*v;
            u=next;
        }
        return true;
    }

    private static double db(double meanSquare) {
        return 10*Math.log10(Math.max(1e-12,meanSquare/(32768.0*32768.0)));
    }

    // Blackman-Harris windowed sinc, symmetric delay of 71.5 input samples.
    private static double[] lowPass() {
        double[] taps=new double[TAPS];
        double total=0;
        for (int i=0;i<TAPS;i++) {
            double d=i-(TAPS-1)*0.5, w=TAU*i/(TAPS-1);
            double window=0.35875-0.48829*Math.cos(w)+0.14128*Math.cos(2*w)-0.01168*Math.cos(3*w);
            taps[i]=window*Math.sin(TAU*1500*d/RATE)/(Math.PI*d);
            total+=taps[i];
        }
        for (int i=0;i<TAPS;i++) taps[i]/=total;
        return taps;
    }

    private void fft() {
        for (int half=1;half<N;half*=2) {
            int stride=N/(half*2);
            for (int start=0;start<N;start+=half*2) {
                for (int i=start,k=0;i<start+half;i++,k+=stride) {
                    int j=i+half;
                    double a=re[j]*cos[k]-im[j]*sin[k], b=re[j]*sin[k]+im[j]*cos[k];
                    re[j]=re[i]-a;
                    im[j]=im[i]-b;
                    re[i]+=a;
                    im[i]+=b;
                }
            }
        }
    }
}
