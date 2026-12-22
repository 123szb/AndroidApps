package cn.jingyu.app;

import java.util.ArrayDeque;

/** Walk-forward evaluation. No audio output. Sample zero of each target window
 * is exactly horizon samples beyond the training boundary. */
final class Forecast {
    private static final int WINDOW = 8192, BLOCK = 1024;
    private final int rate;
    private final short[] past = new short[WINDOW];
    private final double[] hann = new double[WINDOW];
    private final ArrayDeque<Prediction> queue = new ArrayDeque<>();
    private final History[] stats = {new History(), new History(), new History()};
    private final long[] delay = new long[3];
    private long seen;

    Forecast(int rate) {
        this.rate = rate;
        for (int i=0; i<3; i++) delay[i] = Math.round(rate*(50+100*i)/1000.0);
        for (int i=0; i<WINDOW; i++) hann[i] = 1 - Math.cos(2*Math.PI*i/WINDOW);
    }

    private static final class Prediction {
        final long end;
        final double omega;
        final double[] a = new double[4], b = new double[4];
        int next;
        Prediction(long end, double omega) { this.end=end; this.omega=omega; }
    }

    static final class History {
        // Include unmodified blocks when the model abstained.
        final double[][] sums = new double[480][3];
        final boolean[] active = new boolean[480];
        int cursor, used, count;
        double original, residual, late;
        void add(double ref, double error, double shifted, boolean enabled) {
            double[] prev = sums[cursor];
            original += ref-prev[0];
            residual += error-prev[1];
            late += shifted-prev[2];
            prev[0]=ref; prev[1]=error; prev[2]=shifted;
            if (active[cursor]) used--;
            active[cursor] = enabled;
            if (enabled) used++;
            cursor = (cursor+1)%sums.length;
            count = Math.min(count+1, sums.length);
        }
        double gain(boolean jitter) {
            if (count<10 || used==0 || original < count*BLOCK) return Double.NaN;
            return 10*Math.log10(original/Math.max(1,jitter ? late : residual));
        }
    }

    History result(int i) { return stats[i]; }

    // Fit the detected line and up to three harmonics with Hann-weighted quadrature.
    private Prediction fit(float peak) {
        Prediction p = new Prediction(seen, 2*Math.PI*peak/rate);
        if (peak==0) return p;
        for (int k=1; k<=4 && k*peak<=1800; k++) {
            double w=p.omega*k, c=Math.cos(w), s=Math.sin(w);
            double x=Math.cos(-WINDOW*w), y=Math.sin(-WINDOW*w);
            double a=0,b=0;
            for (int i=0; i<WINDOW; i++) {
                double t=past[(int)(seen+i)&(WINDOW-1)]*hann[i];
                a+=t*x; b+=t*y;
                double nx=c*x-s*y;
                y=s*x+c*y; x=nx;
            }
            if (k>1 && a*a+b*b<0.01*(p.a[0]*p.a[0]+p.b[0]*p.b[0])*WINDOW*WINDOW/4) continue;
            p.a[k-1]=2*a/WINDOW;
            p.b[k-1]=2*b/WINDOW;
        }
        return p;
    }

    private void score(Prediction p, int index) {
        long start = p.end+delay[index];
        double ref=0, err=0, late=0;
        double shift=p.omega*rate/1000;
        double c=Math.cos(p.omega), s=Math.sin(p.omega);
        double x=Math.cos(p.omega*delay[index]), y=Math.sin(p.omega*delay[index]);
        double dc=Math.cos(shift), ds=Math.sin(shift);
        for (int i=0; i<BLOCK; i++) {
            double v=past[(int)(start+i)&(WINDOW-1)];
            double e=v, l=v;
            if (p.omega!=0) {
                e-=synth(p,x,y);
                l-=synth(p,x*dc+y*ds,y*dc-x*ds);
                double nx=c*x-s*y;
                y=s*x+c*y; x=nx;
            }
            ref+=v*v; err+=e*e; late+=l*l;
        }
        stats[index].add(ref,err,late,p.omega!=0);
    }

    private static double synth(Prediction p, double x, double y) {
        double total=0, u=x, v=y;
        for (int i=0; i<4; i++) {
            total+=p.a[i]*u+p.b[i]*v;
            double next=u*x-v*y;
            v=u*y+v*x; u=next;
        }
        return total;
    }

    void push(short[] block, SpectrumAnalyzer.Frame f) {
        if (block.length!=BLOCK) throw new IllegalArgumentException("Expected 1024 samples");
        System.arraycopy(block,0,past,(int)seen&(WINDOW-1),BLOCK);
        seen+=BLOCK;
        for (Prediction p : queue) {
            if (p.end+delay[p.next]+BLOCK<=seen) score(p,p.next++);
        }
        while (!queue.isEmpty() && queue.peek().next==delay.length) queue.remove();
        if (f!=null) {
            boolean active=f.tonal && f.peakHz>=45 && f.peakHz<=900;
            queue.add(fit(active ? f.peakHz : 0));
        }
    }
}
