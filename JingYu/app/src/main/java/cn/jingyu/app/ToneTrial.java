package cn.jingyu.app;

import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/** Causal single-tone experiment. Complex amplitudes use Re(z * exp(j*w*n)).
 * The unknown fixed offset between input and output clocks is part of the
 * measured secondary path. It is never reused after a route or session change. */
final class ToneTrial {
    private static final int RATE=48000, N=1024, SEGMENT=60, PILOT=112;
    private static final double TAU=2*Math.PI;
    private static final class Z {
        final double x,y;
        Z(double x,double y) { this.x=x; this.y=y; }
        Z plus(Z b) { return new Z(x+b.x,y+b.y); }
        Z minus(Z b) { return new Z(x-b.x,y-b.y); }
        Z scale(double a) { return new Z(a*x,a*y); }
        Z div(Z b) {
            double d=b.x*b.x+b.y*b.y;
            return new Z((x*b.x+y*b.y)/d,(y*b.x-x*b.y)/d);
        }
        double size() { return Math.hypot(x,y); }
        double angle() { return Math.atan2(y,x); }
    }
    private static final Z ZERO=new Z(0,0);
    private final boolean worn;
    private final SpectrumAnalyzer fft=new SpectrumAnalyzer(RATE);
    private final short[] history=new short[48*N];
    private final AtomicInteger request=new AtomicInteger(-1);
    private final Z[] reading=new Z[9];
    private final double[] power=new double[9];
    private int blocks, origin=-1, shots, pulse=-1;
    private Z baseline, command=ZERO, previous=ZERO, compensation=ZERO, phase=ZERO;
    private double hz, basePower;
    private boolean finished;
    volatile String status="正在寻找 80–350 Hz 的持续主音…";
    volatile boolean ready;
    boolean verified;
    double gain=Double.NaN;

    ToneTrial(boolean worn) { this.worn=worn; }

    synchronized void audition(int quarter) {
        if (worn && ready && quarter>=0 && quarter<4) request.compareAndSet(-1,quarter);
    }

    boolean step(short[] input,short[] output) {
        Arrays.fill(output,(short)0);
        if (finished) return false;
        if (blocks>=980) return end("本轮已结束，未获得可验证的抵消结果。");
        for (short s:input) if (Math.abs((int)s)>32000) return end("麦克风接近削波，已停止。");
        System.arraycopy(input,0,history,blocks*N%history.length,N);
        blocks++;
        if (origin<0) {
            SpectrumAnalyzer.Frame frame=fft.push(input,N);
            if (blocks>=188) return end("未锁定稳定低频，未发送测试音。人声、翻书声和宽带噪声不适用。");
            if (blocks<48 || frame==null || frame.stableSeconds<0.95 || frame.peakHz<80 || frame.peakHz>350)
                return true;
            // Four past subwindows, unwrap local phase and estimate the residual slope.
            hz=frame.peakHz;
            Z last=measure(48,12);
            double slope=0;
            for (int back=36;back>=12;back-=12) {
                Z z=measure(back,12);
                if (last.size()<12 || z.size()<12) return true;
                slope+=z.div(last).angle();
                last=z;
            }
            hz+=slope*RATE/(36*N*TAU);
            if (hz<80 || hz>350) return true;
            baseline=measure(48,48);
            basePower=energy(48);
            if (baseline.size()<14 || baseline.size()*baseline.size()<0.20*basePower) return true;
            for (int back=48;back>0;back-=12)
                if (!close(measure(back,12),baseline,0.13)) return true;
            origin=blocks;
        }
        int age=blocks-origin;
        if (age%4==0 && (!closeEnough() || energy(4)>basePower*6))
            return end("主音消失、环境变化或信号增强，已停止。");
        return worn ? listen(age,output) : calibrate(age,output);
    }

    private boolean closeEnough() {
        double ratio=measure(8,8).size()/baseline.size();
        return ratio>=0.12 && ratio<1.9;
    }

    // The listener selects phase, never the phone's off-ear transfer function.
    // No automatic second burst, no replay of a microphone recording.
    private synchronized boolean listen(int age,short[] out) {
        if (age>=800) return end(shots==0 ? "试听结束，未发声。" : "试听结束。只能根据听感比较，无法推算耳内降噪量。");
        if (age%4==0) {
            Z now=measure(12,12);
            if (!close(now,baseline,0.35)) return end("主音相位或幅度不再稳定，已停止试听。");
            if (pulse<0) phase=now.scale(1/now.size());
        }
        if (pulse<0) {
            if (age>700 || shots>=5) return end("本轮已结束。手机无法测量你耳内的残余声音。");
            ready=true;
            int choice=request.getAndSet(-1);
            if (choice<0) {
                status=fmt("%.1f Hz 已锁定。点一次相位试听约 1.3 秒，留意原有嗡声是否减弱。",hz);
                return true;
            }
            pulse=age;
            shots++;
            ready=false;
            Z p=phase;
            for (int j=0;j<choice;j++) p=new Z(-p.y,p.x);
            command=p.scale(-80);
            status=fmt("%.1f Hz  ·  补偿偏移 %d°  ·  第 %d 次试听",hz,choice*90,shots);
        }
        int offset=age-pulse;
        if (offset<60) write(out,command,command,offset,60);
        else {
            status="已停止发送，等待蓝牙缓冲播放结束。";
            if (offset>=100) pulse=-1;
        }
        return true;
    }

    private boolean calibrate(int age,short[] out) {
        int part=age/SEGMENT, within=age%SEGMENT;
        if (within==0) {
            if (part>0 && !assess(part-1)) return false;
            if (part==9) return false;
            previous=command;
            if (part<4) {
                command=new Z(part==0 || part==3 ? PILOT : -PILOT,0);
                status=fmt("%.1f Hz  ·  测量耳机到手机的响应  %d / 4",hz,part+1);
            } else {
                boolean on=part==5 || part==7;
                command=on ? compensation : ZERO;
                status=fmt("%.1f Hz  ·  %s  %d / 5",hz,on?"发送反相声":"采集对照",part-3);
            }
        }
        if ((part==5 || part==7) && within>=14 && within%4==0
                && (measure(8,8).size()>1.14*baseline.size() || energy(8)>basePower*1.35))
            return end("检测到声音增强，已停止输出。");
        write(out,previous,command,within,0);
        return true;
    }

    // Discard the first 896 ms of each segment for transport and settling.
    private boolean assess(int i) {
        Z v=reading[i]=measure(18,18);
        power[i]=energy(18);
        if (measure(9,9).minus(measure(18,9)).size()>0.15*baseline.size())
            return end("测量窗口不稳定，无法验证相位。");
        if (i==3) {
            Z a=reading[0].minus(reading[1]).scale(0.5);
            Z b=reading[3].minus(reading[2]).scale(0.5);
            Z response=a.plus(b).scale(0.5);
            Z ambient=reading[0].plus(reading[1]).plus(reading[2]).plus(reading[3]).scale(0.25);
            if (!close(ambient,baseline,0.13) || !close(a,b,0.24)
                    || response.size()<Math.max(5,baseline.size()*0.08))
                return end("两组校准不一致或回声太弱，未发送反相声。请保持离耳并固定位置。");
            // Start conservatively. Limit cancellation to half the ambient amplitude.
            Z correction=ambient.div(response).scale(-0.5*PILOT);
            compensation=correction.scale(Math.min(1,250/correction.size()));
        }
        if (i>=4 && i%2==0 && (!close(v,baseline,0.16) || power[i]>basePower*1.35))
            return end("前后对照差异过大，无法归因于反相声。");
        if ((i==5 || i==7) && (power[i]>power[i-1]*1.05 || v.size()>0.89*reading[i-1].size()))
            return end("本轮未观察到可靠减弱，已停止。");
        if (i==8) {
            double first=reduction(5), second=reduction(7);
            if (Math.min(first,second)<1 || Math.abs(first-second)>1.5)
                return end("两次对照未得到一致的减弱结果。");
            verified=true;
            gain=(first+second)/2;
            return end(fmt("手机麦克风处 %.1f Hz 主音两轮分别减弱 %.1f、%.1f dB。仅限当前测点，不能代表耳内效果。",hz,first,second));
        }
        return true;
    }

    private double reduction(int i) {
        double ref=Math.min(reading[i-1].size(),reading[i+1].size());
        return 20*Math.log10(ref/reading[i].size());
    }

    private void write(short[] out,Z from,Z to,int offset,int length) {
        double omega=TAU*hz/RATE;
        for (int i=0;i<N;i++) {
            int sample=offset*N+i;
            double mix=fade(sample);
            double envelope=length==0 ? 1 : Math.min(mix,fade(length*N-1-sample));
            double theta=omega*((blocks-1)*N+i);
            double real=from.x+(to.x-from.x)*mix, imag=from.y+(to.y-from.y)*mix;
            out[i]=(short)Math.round(envelope*(real*Math.cos(theta)-imag*Math.sin(theta)));
        }
    }

    private static double fade(int sample) {
        return sample>=2*N ? 1 : 0.5-0.5*Math.cos(Math.PI*sample/(2*N));
    }

    private Z measure(int back,int length) {
        int start=(blocks-back)*N, count=length*N;
        double w=TAU*hz/RATE, x=0,y=0, c=Math.cos(w),s=Math.sin(w);
        double u=Math.cos(w*start),v=Math.sin(w*start);
        for (int i=0;i<count;i++) {
            double a=(2.0/count)*(1-Math.cos(TAU*i/count))*history[(start+i)%history.length];
            x+=a*u; y-=a*v;
            double next=c*u-s*v;
            v=s*u+c*v; u=next;
        }
        return new Z(x,y);
    }

    private double energy(int length) {
        double total=0;
        for (int i=(blocks-length)*N;i<blocks*N;i++) {
            double x=history[i%history.length];
            total+=x*x;
        }
        return total/(length*N);
    }

    private static boolean close(Z a,Z b,double tolerance) {
        return a.minus(b).size()<=tolerance*b.size();
    }
    private boolean end(String reason) {
        status=reason; ready=false; finished=true; return false;
    }
    private static String fmt(String f,Object... args) { return String.format(Locale.CHINA,f,args); }
}
