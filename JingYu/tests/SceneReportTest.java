package cn.jingyu.app;

import java.util.Random;

public class SceneReportTest {
    private static void check(boolean test,String message) {
        if (!test) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        short[] x=new short[480000];
        Random source=new Random(620);
        for (int i=0;i<x.length;i++) {
            double t=i/48000.0;
            double value=0;
            if (t<3.5) value=1500*Math.sin(2*Math.PI*125*t);
            else if (t<5.5) value=source.nextGaussian()*180;
            else if (t<7.5) value=source.nextGaussian()*(280+240*Math.sin(2*Math.PI*1.5*t));
            else if (t>8.04 && t<8.1) value=source.nextGaussian()*850;
            else if (t>8.85 && t<8.98) value=source.nextGaussian()*340;
            x[i]=(short)Math.round(value);
        }
        short[] copy=x.clone();
        SceneReport r=SceneReport.analyze(x,()->false);
        int n=0;
        for (int i=0;i<5;i++) {
            SceneReport.Group g=r.groups[i];
            System.out.printf("scene %d, count %d, filtered %.2f, predicted %.2f%n",i,g.frames,g.gain(false),g.gain(true));
            check(g.frames>0,"missing scene "+i);
            n+=g.frames;
        }
        check(n==160 && r.all.frames==160,"time accounting");
        check(r.events==2,"events "+r.events);
        check(r.groups[SceneReport.BURST].maxBefore>r.groups[SceneReport.BURST].maxAfter,"burst peak");
        check(r.groups[SceneReport.TONE].gain(true)>8,"tone prediction");
        check(r.groups[SceneReport.QUIET].used==0,"quiet");
        check(Math.abs(r.all.gain(true)-(r.predictions[2].beforeDb-r.predictions[2].afterDb))<1e-6,"mismatched power");
        check(java.util.Arrays.equals(copy,x),"input changed");
        check(SceneReport.analyze(x,()->true)==null,"cancel");
        System.out.println("SceneReportTest passed");
    }
}
