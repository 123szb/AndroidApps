package cn.jingyu.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.*;
import android.os.SystemClock;
import java.util.Random;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.Consumer;

final class Experiment {
    private static final int RATE=48000, HOP=1024;
    private final AudioManager audio;
    volatile boolean stopped;

    static final class Snapshot {
        final SpectrumAnalyzer.Frame frame;
        final double[] gain=new double[6];
        final double time, coverage;
        Snapshot(SpectrumAnalyzer.Frame frame, Forecast model, int samples) {
            this.frame=frame;
            time=samples/(double)RATE;
            for (int i=0; i<3; i++) {
                gain[i*2]=model.result(i).gain(false);
                gain[i*2+1]=model.result(i).gain(true);
            }
            Forecast.History h=model.result(1);
            coverage=h.used/(double)Math.max(1,h.count);
        }
    }

    Experiment(Context context) {
        audio=context.getSystemService(AudioManager.class);
    }

    // Permission is requested by Main before entering the real-input branch.
    String report;
    SceneReport scenes;
    @SuppressLint("MissingPermission")
    String run(boolean demo, Consumer<Snapshot> show, Runnable analyzing) {
        AudioRecord mic=null;
        short[] take=new short[10*RATE];
        try {
            if (!demo) {
                if (audio.getMode()!=AudioManager.MODE_NORMAL) return "通话或语音聊天中，暂不采集";
                int channel=AudioFormat.CHANNEL_IN_MONO, format=AudioFormat.ENCODING_PCM_16BIT;
                int min=AudioRecord.getMinBufferSize(RATE,channel,format);
                if (min<=0) return "当前设备不支持 48 kHz 单声道采样";
                mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,RATE,channel,format,
                        Math.max(16384,min*2));
                if (stopped) return "已停止";
                mic.startRecording();
                if (mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING) return "麦克风启动失败";
            }
            Random random=new Random(27);
            SpectrumAnalyzer spectrum=new SpectrumAnalyzer(RATE);
            Forecast model=new Forecast(RATE);
            short[] pcm=new short[HOP];
            float[] levels=new float[RATE*10/HOP+1];
            int frames=0;
            double energy=0;
            int silent=0;
            long start=SystemClock.elapsedRealtime();
            for (int n=0; n<RATE*10 && !stopped; n+=HOP) {
                if (demo) {
                    for (int i=0; i<HOP; i++) {
                        double t=(n+i)/(double)RATE;
                        double w=2*Math.PI*180*t;
                        double noise=random.nextGaussian();
                        double v;
                        if (t<3.5) v=1500*Math.sin(w)+350*Math.cos(2*w)+20*noise;
                        else if (t<5.5) v=180*noise;
                        else if (t<7.5) v=(280+240*Math.sin(3*Math.PI*t))*noise;
                        else if (t>8.04 && t<8.1) v=850*noise;
                        else if (t>8.85 && t<8.98) v=340*noise;
                        else v=4*noise;
                        pcm[i]=(short)Math.round(v);
                    }
                    long wait=start+(n+HOP)*1000L/RATE-SystemClock.elapsedRealtime();
                    if (wait>0) SystemClock.sleep(wait);
                } else {
                    int used=0;
                    while (used<HOP && !stopped) {
                        int read=mic.read(pcm,used,HOP-used,AudioRecord.READ_BLOCKING);
                        if (read<=0) return "麦克风采集中断";
                        used+=read;
                    }
                    if (stopped) break;
                    AudioDeviceInfo route=mic.getRoutedDevice();
                    if (route==null || route.getType()!=AudioDeviceInfo.TYPE_BUILTIN_MIC)
                        return "未确认使用手机内置麦克风，采集已停止";
                    if (audio.getMode()!=AudioManager.MODE_NORMAL) return "通话中，已停止采集";
                    boolean zero=true;
                    for (short value:pcm) if (value!=0) { zero=false; break; }
                    silent=zero ? silent+HOP : 0;
                    if (silent>RATE) return "仅收到静音，请检查麦克风开关或其他应用占用";
                    if (SystemClock.elapsedRealtime()-start>11000) return "采集超时，已停止";
                }
                System.arraycopy(pcm,0,take,n,Math.min(HOP,take.length-n));
                SpectrumAnalyzer.Frame frame=spectrum.push(pcm,HOP);
                model.push(pcm,frame);
                if (frame!=null) {
                    levels[frames++]=frame.rmsDb;
                    energy+=Math.pow(10,frame.rmsDb/10);
                }
                if (frame!=null && (n/HOP%4==0 || n+HOP>=RATE*10))
                    show.accept(new Snapshot(frame,model,n+HOP));
            }
            if (!stopped && frames>0) {
                if (mic!=null) {
                    mic.release();
                    mic=null;
                }
                analyzing.run();
                scenes=SceneReport.analyze(take,()->stopped);
                Arrays.sort(levels,0,frames);
                report=String.format(Locale.CHINA,
                        "%s平均电平 %.1f dBFS，90%% 与 10%% 分位差 %.1f dB。图中保留最后一帧。",
                        demo?"合成信号":"本次采集",10*Math.log10(energy/frames),
                        levels[frames*9/10]-levels[frames/10]);
            }
            return demo ? "模拟完成  ·  混合场景" : "采集完成  ·  手机内置麦克风  /  48 kHz";
        } catch (RuntimeException e) {
            return mic==null ? "本次分析未完成，请重试" : "采集失败，请检查麦克风权限与设备占用";
        } finally {
            Arrays.fill(take,(short)0);
            if (mic!=null) mic.release();
        }
    }
}
