package cn.jingyu.app;

import java.util.Arrays;
import java.util.Random;

/** Deterministic, synthetic PCM only. No Android dependencies. */
public final class BandPredictorTest {
    private static final int RATE=48000, START=2*RATE, STEP=RATE/20;
    private static final double RAD=2*Math.PI/RATE;

    private static void require(boolean ok,String detail) {
        if (!ok) throw new AssertionError(detail);
    }

    private static BandPredictor.Result check(short[] data,int lead,String scenario) {
        short[] original=data.clone();
        BandPredictor.Result r=BandPredictor.evaluate(data,lead);
        require(Arrays.equals(original,data),"Modified PCM");
        require(r.active.length==160 && r.residualPower.length==160,"Block count");
        double before=0,after=0;
        int used=0;
        for (int b=0;b<160;b++) {
            int start=START+b*STEP;
            double sum=0;
            for (int i=start;i<start+STEP;i++) sum+=(double)data[i]*data[i];
            if (r.active[b]) used++;
            else require(r.residualPower[b]==sum/STEP,"Bypass changed source power");
            before+=sum/STEP;
            after+=r.residualPower[b];
        }
        require(r.coverage==used/160.0,"Coverage");
        require(Math.abs(r.beforeDb-db(before/160))<1e-8,"Input level");
        require(Math.abs(r.afterDb-db(after/160))<1e-8,"Output level");
        System.out.printf("%s %d ms: %.3f dB gain, %.1f%% active, %.2f Hz%n",
                scenario,lead,r.beforeDb-r.afterDb,100*r.coverage,r.peakHz);
        return r;
    }

    private static double db(double power) {
        return 10*Math.log10(Math.max(1e-12,power/(32768.0*32768.0)));
    }

    public static void main(String[] args) {
        short[] data=new short[10*RATE];
        Random rng=new Random(137);
        require(check(data,150,"silence").coverage==0,"Silent activation");
        for (int i=0;i<data.length;i++) data[i]=(short)(500*rng.nextGaussian());
        require(check(data,50,"white").coverage==0,"Noise activation");
        for (int i=0;i<data.length;i++)
            data[i]=(short)(7000*Math.sin(RAD*i*3890.0)); // would alias to 110 Hz
        require(check(data,250,"out-of-band").coverage==0,"High-frequency alias");
        for (int i=0;i<data.length;i++)
            data[i]=(short)(32760*Math.sin(RAD*i*3600.0));
        require(check(data,150,"near full-scale").coverage==0,"Band-edge alias");
        for (int i=0;i<data.length;i++)
            data[i]=(short)(i>3*RATE && i<3.2*RATE ? 1700*Math.sin(RAD*i*190) : 0);
        require(check(data,250,"transient").coverage==0,"Short transient activation");
        for (int i=0;i<data.length;i++)
            data[i]=(short)(2000*Math.sin(RAD*i*(90+6.0*i/RATE)));
        require(check(data,10,"chirp").coverage==0,"Unstable tone activation");
        for (int i=0;i<data.length;i++) {
            data[i]=(short)(200*Math.sin(RAD*i*50.17)+340*Math.sin(RAD*i*136.26)
                    +180*Math.cos(RAD*i*318.72)+rng.nextGaussian()*10);
        }
        for (int lead:new int[]{10,50,150,250}) {
            BandPredictor.Result r=check(data,lead,"three lines");
            require(r.coverage==1 && r.beforeDb-r.afterDb>18,"Weak cancellation");
            require(Math.abs(r.peakHz-136.26)<0.1,"Wrong peak");
        }
        for (int i=0;i<data.length;i++) {
            data[i]=(short)(9*Math.sin(RAD*i*83.73)+rng.nextGaussian()*4
                    +200*Math.cos(RAD*i*1280));
        }
        BandPredictor.Result weak=check(data,250,"weak tone below stronger interference");
        require(weak.coverage>0.98 && weak.beforeDb>weak.afterDb,"Weak tone missed");

        // The final scored block starts at 9.95 s. With a 250 ms lead,
        // nothing at or after 9.70 s may affect a decision or its phase.
        for (int i=0;i<data.length;i++) data[i]=(short)(1100*Math.sin(RAD*i*122));
        BandPredictor.Result control=check(data,250,"stable to end");
        for (int i=RATE*97/10;i<data.length;i++) data[i]*=-1;
        BandPredictor.Result reversed=check(data,250,"last 300 ms inverted");
        require(Arrays.equals(control.active,reversed.active) && control.peakHz==reversed.peakHz,
                "Future data changed model");
        require(reversed.residualPower[159]>1800000,"Unexpected lookahead");
        for (int i=0;i<data.length;i++)
            data[i]=(short)(1000*Math.sin(RAD*i*122)*(i<START?1:-1));
        BandPredictor.Result flip=check(data,250,"phase reversal at validation start");
        require(flip.residualPower[0]>1500000,"Unfavourable block not counted");
        Arrays.fill(data,START,data.length,(short)0);
        BandPredictor.Result cut=check(data,250,"stopped at validation start");
        require(cut.beforeDb<cut.afterDb && cut.coverage>0 && cut.coverage<0.2,
                "Residual after tone stopped must count as added noise");
        System.out.println("BandPredictorTest passed");
    }
}
