package cn.jingyu.app;

import java.util.Arrays;

/**
 * Offline 48 kHz mono PCM16 reference. Uses surrounding frames, including later
 * ones. Measures digital filtering of a recording, never a causal ANC prediction.
 */
final class BackgroundFilter {
    private static final int N=2048, HOP=N/2, GROUP=8, BINS=HOP+1;
    private final double[] window=new double[N], real=new double[N], imag=new double[N];
    private final double[] cos=new double[HOP], sin=new double[HOP];
    private final int[] reverse=new int[N];
    private final double[] power=new double[BINS], gain=new double[BINS];

    private BackgroundFilter() {
        for (int i=0;i<N;i++) {
            window[i]=Math.sin(Math.PI*(i+0.5)/N);
            reverse[i]=Integer.reverse(i) >>> (32-Integer.numberOfTrailingZeros(N));
        }
        for (int i=0;i<HOP;i++) {
            cos[i]=Math.cos(2*Math.PI*i/N);
            sin[i]=Math.sin(2*Math.PI*i/N);
        }
    }

    static short[] process(short[] pcm) {
        // Insufficient history to establish a background.
        if (pcm.length<48000) return pcm.clone();
        return new BackgroundFilter().filter(pcm);
    }

    private short[] filter(short[] pcm) {
        int frames=1+(pcm.length-N)/HOP;
        int groups=(frames+GROUP-1)/GROUP;
        double[][] means=new double[groups][BINS];
        for (int f=0;f<frames;f++) {
            analyze(pcm,f*HOP);
            double[] mean=means[f/GROUP];
            for (int k=0;k<BINS;k++) mean[k]+=power[k];
        }
        for (int g=0;g<groups;g++) {
            int count=Math.min(GROUP,frames-g*GROUP);
            for (int k=0;k<BINS;k++) means[g][k]/=count;
        }

        short[] result=new short[pcm.length];
        double[] pending=new double[HOP], noise=new double[BINS];
        int last=-1;
        // Half-frame padding on both sides preserves sample alignment at the edges.
        // The squared analysis/synthesis windows add to one at 50% overlap.
        for (int start=-HOP;start<pcm.length;start+=HOP) {
            int g=Math.min(groups-1,Math.max(0,start)/(HOP*GROUP));
            if (g!=last) {
                floor(means,g,noise);
                last=g;
            }
            analyze(pcm,start);
            for (int k=0;k<BINS;k++) {
                int a=Math.max(0,k-1), b=Math.min(HOP,k+1);
                double signal=power[a]+2*power[k]+power[b];
                double floor=noise[a]+2*noise[k]+noise[b];
                double excess=Math.max(0,signal-1.25*floor);
                // Retain a low floor, open quickly on changes, relax more slowly.
                double mask=floor<1e-12 ? 1 : 0.20+0.80*excess/(excess+2*floor);
                if (start<0) gain[k]=mask;
                else gain[k]+=(mask-gain[k])*(mask>gain[k] ? 0.94 : 0.48);
            }
            for (int k=0;k<N;k++) {
                double value=gain[Math.min(k,N-k)];
                real[k]*=value;
                imag[k]*=value;
            }
            fft(true);
            for (int i=0;i<HOP;i++) {
                int pos=start+i;
                if (pos>=0 && pos<pcm.length) {
                    long value=Math.round(pending[i]+real[i]*window[i]/N);
                    result[pos]=(short)Math.max(Short.MIN_VALUE,Math.min(Short.MAX_VALUE,value));
                }
                pending[i]=real[i+HOP]*window[i+HOP]/N;
            }
        }
        return result;
    }

    // Lower quartile of up to nine local block spectra (~1.54 s). A transient
    // raises only a few block means, so it needn't define its own noise floor.
    private static void floor(double[][] means,int at,double[] out) {
        int lo=Math.max(0,at-4), hi=Math.min(means.length,at+5);
        double[] values=new double[hi-lo];
        for (int k=0;k<BINS;k++) {
            for (int g=lo;g<hi;g++) values[g-lo]=means[g][k];
            Arrays.sort(values);
            out[k]=values[values.length/4];
        }
    }

    private void analyze(short[] pcm,int start) {
        for (int i=0;i<N;i++) {
            int pos=start+i;
            real[i]=pos>=0 && pos<pcm.length ? pcm[pos]*window[i] : 0;
        }
        Arrays.fill(imag,0);
        fft(false);
        for (int k=0;k<BINS;k++) power[k]=real[k]*real[k]+imag[k]*imag[k];
    }

    // Both directions are unscaled. Apply 1/N after the inverse transform.
    private void fft(boolean inverse) {
        for (int i=0;i<N;i++) {
            int j=reverse[i];
            if (i>=j) continue;
            double x=real[i],y=imag[i];
            real[i]=real[j]; imag[i]=imag[j]; real[j]=x; imag[j]=y;
        }
        for (int half=1;half<N;half*=2) {
            int step=HOP/half;
            for (int start=0;start<N;start+=2*half) {
                for (int i=start,k=0;i<start+half;i++,k+=step) {
                    int j=i+half;
                    double c=cos[k],s=inverse ? sin[k] : -sin[k];
                    double x=real[j]*c-imag[j]*s, y=real[j]*s+imag[j]*c;
                    real[j]=real[i]-x; imag[j]=imag[i]-y;
                    real[i]+=x; imag[i]+=y;
                }
            }
        }
    }
}
