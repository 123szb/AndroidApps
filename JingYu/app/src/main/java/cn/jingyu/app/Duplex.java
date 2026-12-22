package cn.jingyu.app;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioRouting;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** One explicitly confirmed experiment, run on a foreground worker. */
final class Duplex {
    interface Processor {
        /** Synchronous 48 kHz mono blocks. Return false to discard output and end. */
        boolean step(short[] input, short[] output);
    }

    private static final int RATE=48000, BLOCK=1024, LIMIT=260;
    private static final int IN=AudioFormat.CHANNEL_IN_MONO, OUT=AudioFormat.CHANNEL_OUT_MONO;
    private static final int PCM=AudioFormat.ENCODING_PCM_16BIT, MUSIC=AudioManager.STREAM_MUSIC;
    private final Context app;
    private final AudioManager audio;
    private final boolean worn;
    private final AtomicBoolean started=new AtomicBoolean();
    private volatile boolean cancelled, rerouted;
    private long deadline;
    private int volume, sink, source, underruns;

    Duplex(Context context,boolean worn) {
        this.worn=worn;
        app=context.getApplicationContext();
        audio=app.getSystemService(AudioManager.class);
    }

    void cancel() { cancelled=true; }

    void run(Processor processor) throws Exception {
        if (!started.compareAndSet(false,true)) throw new Exception("请重新发起实验");
        deadline=SystemClock.elapsedRealtime()+25000;
        try {
            // Let the confirmation-button click finish before checking other players.
            for (int i=0;i<10;i++) { checkTime(); SystemClock.sleep(25); }
            volume=audio.getStreamVolume(MUSIC);
            sink=onlyBluetooth();
            checkSession(false);
            int input=AudioRecord.getMinBufferSize(RATE,IN,PCM);
            int output=AudioTrack.getMinBufferSize(RATE,OUT,PCM);
            if (input<=0 || output<=0) throw new Exception("不支持 48 kHz 双向音频");
            if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                throw new Exception("需要麦克风权限");
            AudioRecord mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    RATE,IN,PCM,Math.max(input,16*BLOCK));
            try {
                AudioTrack player=new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                        .setAudioFormat(new AudioFormat.Builder().setEncoding(PCM).setSampleRate(RATE)
                                .setChannelMask(OUT).build())
                        .setBufferSizeInBytes(Math.max(output,10*BLOCK))
                        .setTransferMode(AudioTrack.MODE_STREAM).build();
                try {
                    checkSession(false);
                    mic.startRecording();
                    if (mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)
                        throw new Exception("麦克风启动失败");
                    player.play();
                    stream(mic,player,processor);
                } finally {
                    try {
                        if (player.getPlayState()==AudioTrack.PLAYSTATE_PLAYING) player.pause();
                        player.flush();
                    } finally { player.release(); }
                }
            } finally { mic.release(); }
        } catch (RuntimeException e) {
            throw new Exception("音频设备不可用，已停止实验",e);
        }
    }

    private void stream(AudioRecord mic, AudioTrack player, Processor processor) throws Exception {
        short[] input=new short[BLOCK], output=new short[BLOCK];
        try {
            // Warm both queues independently, sending silence only. After the lock,
            // never insert/drop samples to repair a stall: that would change phase.
            long start=SystemClock.elapsedRealtime();
            int received=0;
            while (SystemClock.elapsedRealtime()-start<600 || received<RATE/3
                    || player.getPlaybackHeadPosition()==0) {
                checkTime();
                if (SystemClock.elapsedRealtime()-start>1500) throw new Exception("录放启动超时");
                int read=mic.read(input,0,BLOCK,AudioRecord.READ_NON_BLOCKING);
                int written=player.write(output,0,BLOCK,AudioTrack.WRITE_NON_BLOCKING);
                if (read<0 || written<0) throw new Exception("无法建立稳定的录放通道");
                received+=read;
                if (read<BLOCK && written<BLOCK) SystemClock.sleep(2);
            }
            underruns=player.getUnderrunCount();
            AudioRouting.OnRoutingChangedListener listener=route->rerouted=true;
            Handler handler=new Handler(Looper.getMainLooper());
            mic.addOnRoutingChangedListener(listener,handler);
            player.addOnRoutingChangedListener(listener,handler);
            try {
                checkLive(mic,player);
                while (true) {
                    long limit=SystemClock.elapsedRealtime()+150;
                    int read=0;
                    while (read<BLOCK) {
                        checkProgress(limit);
                        int count=mic.read(input,read,BLOCK-read,AudioRecord.READ_NON_BLOCKING);
                        if (count<0) throw new Exception("麦克风读取失败");
                        read+=count;
                        if (count==0) SystemClock.sleep(2);
                    }
                    boolean silent=true;
                    for (short value:input) if (value!=0) { silent=false; break; }
                    if (silent) throw new Exception("麦克风返回静音，已停止实验");
                    Arrays.fill(output,(short)0);
                    if (!processor.step(input,output)) return;
                    int cap=worn ? 80 : LIMIT;
                    for (int i=0;i<BLOCK;i++)
                        output[i]=(short)Math.max(-cap,Math.min(cap,output[i]));
                    int written=0;
                    do {
                        checkLive(mic,player);
                        checkProgress(limit);
                        int count=player.write(output,written,BLOCK-written,AudioTrack.WRITE_NON_BLOCKING);
                        if (count<0) throw new Exception("耳机播放中断");
                        written+=count;
                        if (count==0) SystemClock.sleep(2);
                    } while (written<BLOCK);
                }
            } finally {
                player.removeOnRoutingChangedListener(listener);
                mic.removeOnRoutingChangedListener(listener);
            }
        } finally {
            Arrays.fill(input,(short)0);
            Arrays.fill(output,(short)0);
        }
    }

    private void checkTime() throws Exception {
        if (cancelled || Thread.currentThread().isInterrupted()) throw new Exception("已停止实验");
        if (rerouted) throw new Exception("音频路由变化，已停止");
        if (SystemClock.elapsedRealtime()>=deadline) throw new Exception("已达 25 秒实验上限");
    }

    private void checkProgress(long limit) throws Exception {
        checkTime();
        if (SystemClock.elapsedRealtime()>=limit) throw new Exception("录放中断，无法保持同步");
    }

    private void checkSession(boolean live) throws Exception {
        checkTime();
        if (audio.getMode()!=AudioManager.MODE_NORMAL) throw new Exception("请先结束通话或语音聊天");
        if ((!live && audio.isMusicActive()) || audio.getActivePlaybackConfigurations().size()>(live?1:0)
                || audio.getActiveRecordingConfigurations().size()>(live?1:0))
            throw new Exception("请先暂停其他播放和录音");
        if (audio.isMicrophoneMute()) throw new Exception("麦克风已静音");
        if (volume<=0 || volume*10>audio.getStreamMaxVolume(MUSIC)*(worn?2:3) || audio.isStreamMute(MUSIC))
            throw new Exception(worn ? "请用最低非静音媒体音量，且不超过 20%" : "请先摘下耳机，媒体音量设为非静音且不超过 30%");
        if (audio.getStreamVolume(MUSIC)!=volume) throw new Exception("音量变化，已停止实验");
    }

    private int onlyBluetooth() throws Exception {
        int id=0;
        for (AudioDeviceInfo device:audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            if (!bluetooth(device)) continue;
            if (id!=0) throw new Exception("请仅连接一副蓝牙耳机");
            id=device.getId();
        }
        if (id==0) throw new Exception("请先连接蓝牙耳机并选择媒体输出");
        return id;
    }

    private static boolean bluetooth(AudioDeviceInfo d) {
        return d.getType()==AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                || (Build.VERSION.SDK_INT>=31 && d.getType()==AudioDeviceInfo.TYPE_BLE_HEADSET);
    }

    private void checkLive(AudioRecord mic, AudioTrack player) throws Exception {
        checkSession(true);
        if (player.getUnderrunCount()!=underruns || player.getPlayState()!=AudioTrack.PLAYSTATE_PLAYING
                || mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)
            throw new Exception("音频缓冲中断，无法保持同步");
        AudioDeviceInfo in,out;
        if (Build.VERSION.SDK_INT>=36) {
            List<AudioDeviceInfo> inputs=mic.getRoutedDevices(), outputs=player.getRoutedDevices();
            if (inputs.size()!=1 || outputs.size()!=1) throw new Exception("无法确认唯一录音和播放通道");
            in=inputs.get(0);
            out=outputs.get(0);
        } else {
            // Older systems expose only the primary live route. Also reject
            // ambiguous Bluetooth endpoints; mirrored outputs may be invisible.
            if (onlyBluetooth()!=sink) throw new Exception("蓝牙耳机连接变化，已停止");
            in=mic.getRoutedDevice();
            out=player.getRoutedDevice();
        }
        if (in==null || in.getType()!=AudioDeviceInfo.TYPE_BUILTIN_MIC || (source!=0 && source!=in.getId()))
            throw new Exception("未持续使用同一手机内置麦克风，已停止");
        source=in.getId();
        if (out==null || !bluetooth(out) || out.getId()!=sink)
            throw new Exception("实际媒体输出未持续使用同一蓝牙耳机，已停止");
    }
}
