package cn.qingswipe.app;

import java.util.Arrays;

public final class ProgressChecks {
    public static void main(String[] args) {
        check(true, .63f,.71f,.8f,.9f,.98f,.03f);
        check(true, .7f,.8f,.9f,1f,1f);
        check(false, .71f,.8f,.89f,.9f,.9f,.9f,.9f);
        check(false, .13f,.2f,.94f,.01f);
        check(false, .15f,.21f,.32f,.43f,.02f);
        check(false, .92f,.01f);
        check(false, .43f,.45f,.47f,.99f,.99f,.99f);
        PlaybackTracker t = new PlaybackTracker();
        t.sample(.8f,500,true);
        t.sample(.89f,1000,true);
        t.sample(.96f,1500,true);
        if (t.sample(.02f,5500,true)) throw new AssertionError("stale window");
        if (!Arrays.equals(PlaybackTracker.times("01:12 / 03:20"),new int[]{72,200})
                || PlaybackTracker.times("01:82 / 05:50") != null
                || PlaybackTracker.times("00:00 / 00:00") != null)
            throw new AssertionError("time labels");
        int[] pixels = new int[1000*80];
        if (BarReader.fraction(pixels,1000,80) != -1) throw new AssertionError("blank");
        for (int y=0;y<80;y++) for (int x=0;x<1000;x++) {
            if (Math.abs(y-40)<3) pixels[y*1000+x]=0xff686868;
            if ((x-500)*(x-500)+(y-40)*(y-40)<42) pixels[y*1000+x]=0xfffafafa;
        }
        if (Math.abs(BarReader.fraction(pixels,1000,80)-.5f)>.01f) throw new AssertionError("thumb");
        System.out.println("Playback checks passed");
    }

    private static void check(boolean expected, float... sequence) {
        PlaybackTracker t = new PlaybackTracker();
        boolean fired = false;
        for (int i=0;i<sequence.length;i++) {
            fired=t.sample(sequence[i],500L*i,true);
            if (fired && i<sequence.length-1) throw new AssertionError("early");
        }
        if (expected != fired) throw new AssertionError(Arrays.toString(sequence));
    }
}
