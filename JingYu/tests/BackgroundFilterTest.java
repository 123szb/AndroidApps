package cn.jingyu.app;

import java.util.Arrays;
import java.util.Locale;
import java.util.Random;

/** Synthetic recordings with known clean targets, no microphone or playback. */
public final class BackgroundFilterTest {
    private static final int RATE=48000;

    public static void main(String[] args) {
        short[] empty=new short[0];
        require(BackgroundFilter.process(empty).length==0,"empty");
        short[] quiet=new short[RATE+19];
        require(Arrays.equals(quiet,BackgroundFilter.process(quiet)),"silence");
        short[] shortClip={10,-112,32767,-32768};
        require(Arrays.equals(shortClip,BackgroundFilter.process(shortClip)),"short input");
        short[] edges=new short[2*RATE+91];
        edges[0]=Short.MAX_VALUE;
        edges[edges.length/2]=Short.MIN_VALUE;
        edges[edges.length-1]=Short.MAX_VALUE;
        require(Arrays.equals(edges,BackgroundFilter.process(edges)),"impulse alignment");
        mixture(true);
        mixture(false);
        System.out.println("BackgroundFilterTest passed");
    }

    private static void mixture(boolean tonal) {
        Random random=new Random(319);
        short[] in=new short[RATE*10];
        double[] clean=new double[in.length];
        for (int i=0;i<in.length;i++) {
            double t=i/(double)RATE, u=t%1.5;
            // A changing, brief chirp over slow changes in the noise level.
            if (u>0.4 && u<0.7) {
                double x=u-0.4;
                clean[i]=2100*Math.sin(Math.PI*x/0.3)*Math.sin(2*Math.PI*(650*x+1300*x*x));
            }
            double bg=225*random.nextGaussian();
            if (tonal) bg+=650*Math.sin(2*Math.PI*143.4*t);
            in[i]=(short)Math.round(clean[i]+bg*(t<5 ? 1 : 1.7));
        }
        short[] original=in.clone();
        long start=System.nanoTime();
        short[] out=BackgroundFilter.process(in);
        double ms=(System.nanoTime()-start)/1e6;
        require(out.length==in.length && out!=in && Arrays.equals(in,original),"input mutation");
        double oldEnergy=0,newEnergy=0,dot=0,target=0,preError=0,postError=0;
        for (int i=0;i<in.length;i++) {
            if (clean[i]==0) {
                oldEnergy+=(double)in[i]*in[i];
                newEnergy+=(double)out[i]*out[i];
            } else {
                dot+=clean[i]*out[i];
                target+=clean[i]*clean[i];
                preError+=(in[i]-clean[i])*(in[i]-clean[i]);
                postError+=(out[i]-clean[i])*(out[i]-clean[i]);
            }
        }
        double reduction=10*Math.log10(oldEnergy/newEnergy);
        double retention=dot/target;
        double improvement=10*Math.log10(preError/postError);
        System.out.printf(Locale.ROOT,
                "tonal=%s  background %.2f dB  target amplitude %.3f  active SNR change %.2f dB  %.0f ms%n",
                tonal,reduction,retention,improvement,ms);
        require(reduction>5 && reduction<18,"background attenuation");
        require(retention>0.83 && retention<1.05,"target preservation");
        require(improvement>3,"target interval SNR");
    }

    private static void require(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }
}
