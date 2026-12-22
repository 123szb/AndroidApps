package cn.jingyu.app;

import java.util.Arrays;
import java.util.function.BooleanSupplier;

/** Offline scoring on one take. Scene tags never enter the causal predictor. */
final class SceneReport {
    static final int QUIET=0, TONE=1, BED=2, CHANGING=3, BURST=4;
    static final String[] NAMES={"安静段","稳定主音","平稳背景","起伏声","短促声"};
    static final int[] DELAYS={10,50,150,250};
    static final int STEP=2400, COUNT=200, WARM=40;
    private static final int FULL_SCALE=32768;
    final int[] kind=new int[COUNT];
    final double[] level=new double[COUNT], filtered=new double[COUNT];
    final Group[] groups=new Group[NAMES.length];
    final Group all=new Group();
    final BandPredictor.Result[] predictions=new BandPredictor.Result[DELAYS.length];
    int events, clipped;

    static final class Group {
        int frames, used, added;
        double original, processed, residual, maxBefore, maxAfter;
        void add(double before,double after,double predicted,boolean active,int peak1,int peak2) {
            frames++;
            original+=before; processed+=after; residual+=predicted;
            if (active) used++;
            if (predicted>Math.max(1,before*1.259)) added++;
            maxBefore=Math.max(maxBefore,peak1); maxAfter=Math.max(maxAfter,peak2);
        }
        double gain(boolean prediction) {
            if (original<=0) return Double.NaN;
            return 10*Math.log10(original/Math.max(1e-10,prediction ? residual:processed));
        }
        double before() { return db(original/frames); }
        double after() { return db(processed/frames); }
    }

    static SceneReport analyze(short[] pcm,BooleanSupplier stopped) {
        if (pcm.length!=STEP*COUNT) throw new IllegalArgumentException("Expected ten seconds");
        SceneReport r=new SceneReport();
        r.classify(pcm);
        if (stopped.getAsBoolean()) return null;
        short[] out=BackgroundFilter.process(pcm);
        try {
            r.limitBursts(out);
            for (int i=0;i<DELAYS.length;i++) {
                if (stopped.getAsBoolean()) return null;
                r.predictions[i]=BandPredictor.evaluate(pcm,DELAYS[i]);
            }
            BandPredictor.Result reference=r.predictions[2];
            for (int i=0;i<NAMES.length;i++) r.groups[i]=new Group();
            for (int i=WARM;i<COUNT;i++) {
                double a=power(pcm,i), b=power(out,i);
                r.filtered[i]=db(b);
                int m=peak(pcm,i), n=peak(out,i);
                double p=reference.residualPower[i-WARM];
                boolean active=reference.active[i-WARM];
                r.groups[r.kind[i]].add(a,b,p,active,m,n);
                r.all.add(a,b,p,active,m,n);
                if (r.kind[i]==BURST && (i==WARM || r.kind[i-1]!=BURST)) r.events++;
            }
            return r;
        } finally { Arrays.fill(out,(short)0); }
    }

    private void classify(short[] pcm) {
        SpectrumAnalyzer spectrum=new SpectrumAnalyzer(48000);
        short[] block=new short[STEP];
        boolean[] tone=new boolean[COUNT];
        for (int i=0;i<COUNT;i++) {
            System.arraycopy(pcm,i*STEP,block,0,STEP);
            SpectrumAnalyzer.Frame f=spectrum.push(block,STEP);
            tone[i]=f!=null && f.tonal;
            level[i]=db(power(pcm,i));
            if (peak(pcm,i)>=32760) clipped++;
        }
        // A short excursion needs both a leading and a trailing quieter flank.
        // Never label a sustained step as an impulse based on its onset alone.
        for (int i=0;i<COUNT;i++) {
            if (level[i]<-65) continue;
            double low=level[i], high=level[i];
            for (int j=Math.max(0,i-4);j<=Math.min(COUNT-1,i+4);j++) {
                low=Math.min(low,level[j]); high=Math.max(high,level[j]);
            }
            int left=i-1,right=i+1;
            while (left>=0 && i-left<=6 && level[left]>level[i]-9) left--;
            while (right<COUNT && right-i<=6 && level[right]>level[i]-9) right++;
            if (left>=0 && right<COUNT && right-left-1<=6
                    && level[left+1]-level[left]>6 && level[right-1]-level[right]>6) kind[i]=BURST;
            else if (high-low>6) kind[i]=CHANGING;
            else kind[i]=tone[i]?TONE:BED;
        }
    }

    // Soft-edged, offline peak compression. Explicitly separate from cancellation.
    private void limitBursts(short[] out) {
        for (int i=0;i<COUNT;i++) {
            if (kind[i]!=BURST) continue;
            int start=i*STEP, end=start+STEP;
            boolean first=i==0 || kind[i-1]!=BURST, last=i+1==COUNT || kind[i+1]!=BURST;
            for (int j=start;j<end;j++) {
                double weight=1;
                if (first) weight=Math.min(weight,(j-start)/240.0);
                if (last) weight=Math.min(weight,(end-1-j)/240.0);
                out[j]=(short)Math.round(out[j]*(1-0.5*weight));
            }
        }
    }

    static double db(double meanSquare) {
        return 10*Math.log10(Math.max(1e-12,meanSquare/FULL_SCALE/FULL_SCALE));
    }
    private static int peak(short[] pcm,int i) {
        int m=0;
        for (int k=i*STEP;k<(i+1)*STEP;k++) m=Math.max(m,Math.abs((int)pcm[k]));
        return m;
    }
    private static double power(short[] pcm,int i) {
        double sum=0;
        for (int k=i*STEP;k<(i+1)*STEP;k++) sum+=(double)pcm[k]*pcm[k];
        return sum/STEP;
    }
}
