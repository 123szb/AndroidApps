package cn.jingyu.app;

import java.util.Arrays;
import java.util.Random;

/** Closed loop in memory. No microphone, Android services, or audio output. */
public final class ToneTrialTest {
    private static final int RATE=48000, HOP=1024, DELAY=12000;
    private enum Scene { STABLE, NO_PATH, SILENT, WHITE, CLIP, FREQ_STEP, LOST, PATH_STEP, WORN }

    public static void main(String[] args) {
        simulate(Scene.STABLE, DELAY, -1);
        simulate(Scene.STABLE, DELAY+87, -1); // Same noise, different secondary-path phase.
        for (Scene scene : Scene.values()) {
            if (scene!=Scene.STABLE) simulate(scene, DELAY, -1);
        }
        for (int phase=0; phase<4; phase++) simulate(Scene.WORN, DELAY, phase);
        System.out.println("ToneTrialTest passed");
    }

    private static void simulate(Scene scene, int delay, int phase) {
        boolean worn=scene==Scene.WORN;
        ToneTrial trial=new ToneTrial(worn);
        Random random=new Random(97);
        short[] in=new short[HOP], out=new short[HOP], line=new short[delay];
        boolean asked=false, done=false;
        int first=-1, last=-1, peak=0, reduced=0, longest=0;
        double expectedEnergy=0, emittedEnergy=0, correlation=0;
        String label=scene+" delay="+delay+" phase="+phase;
        for (int start=0; start<22*RATE; start+=HOP) {
            double observed=0, ambient=0;
            for (int i=0; i<HOP; i++) {
                int t=start+i;
                boolean change=t>=4*RATE;
                double frequency=scene==Scene.FREQ_STEP && change ? 223.7 : 150.03;
                double sample=400*Math.sin(2*Math.PI*t*frequency/RATE)+random.nextGaussian()*3;
                if (scene==Scene.SILENT || (scene==Scene.LOST && change)) sample=0;
                if (scene==Scene.WHITE) sample=random.nextGaussian()*300;
                if (scene==Scene.CLIP && t==0) sample=Short.MIN_VALUE;
                double path=scene==Scene.NO_PATH || worn ? 0 : 0.8;
                if (scene==Scene.PATH_STEP && change) path=-path;
                in[i]=(short)Math.round(sample+path*line[t%delay]);
                ambient+=sample*sample;
                observed+=(double)in[i]*in[i];
            }
            // Check actual attenuation of the synthesized input independently of trial.gain.
            reduced=observed<0.79*ambient ? reduced+HOP : 0;
            longest=Math.max(longest,reduced);
            if (worn && phase<0) {
                trial.audition(-1);
                trial.audition(4);
            }
            if (worn && phase>=0 && !asked && trial.ready) {
                trial.audition(phase);
                asked=true;
            }
            Arrays.fill(out,(short)0);
            boolean keepGoing=trial.step(in,out);
            for (int i=0; i<HOP; i++) {
                line[(start+i)%delay]=out[i];
                if (out[i]==0) continue;
                if (first<0) first=start+i;
                last=start+i;
                peak=Math.max(peak,Math.abs((int)out[i]));
                require(!worn || asked,label+" unrequested output");
                if (worn) {
                    double expected=-Math.sin(2*Math.PI*(start+i)*150.03/RATE+phase*Math.PI/2);
                    expectedEnergy+=expected*expected;
                    emittedEnergy+=(double)out[i]*out[i];
                    correlation+=expected*out[i];
                }
            }
            require(peak<=(worn?80:260),label+" exceeded PCM cap");
            if (!keepGoing) {
                done=true;
                break;
            }
        }
        String result=label+" "+trial.status;
        require(done,result+" timeout");
        if (scene==Scene.STABLE) {
            require(trial.verified && Double.isFinite(trial.gain) && trial.gain>1,result);
            require(longest>=RATE/4,result+" no sustained physical reduction in model");
        } else {
            require(!trial.verified,result+" false verification");
        }
        if (scene==Scene.WHITE || scene==Scene.SILENT || scene==Scene.CLIP)
            require(first<0,result+" spurious output");
        if (worn && phase>=0) {
            require(asked && first>=0,result+" missing audition");
            require(last-first<2*RATE,result+" audition too long");
            require(correlation>0.95*Math.sqrt(expectedEnergy*emittedEnergy),result+" wrong phase");
        }
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
