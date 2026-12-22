package cn.jingyu.app;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.SystemClock;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** One foreground, explicitly confirmed, off-ear experiment. No audio files or volume changes. */
public final class AcousticProbe {
    private static final int RATE = ProbeSignal.RATE;
    private static final int PCM = AudioFormat.ENCODING_PCM_16BIT;
    private static final int IN = AudioFormat.CHANNEL_IN_MONO;
    private static final int OUT = AudioFormat.CHANNEL_OUT_MONO;
    private static final String CANCELLED = "本次测量已停止";
    private final Context context;
    private final AudioManager audio;
    private final AtomicBoolean used = new AtomicBoolean();
    private volatile boolean cancelled;

    public AcousticProbe(Context context) {
        this.context = context.getApplicationContext();
        audio = this.context.getSystemService(AudioManager.class);
    }

    public void cancel() {
        cancelled = true;
    }

    /** Synchronous. Call once on a worker thread, after off-ear confirmation. */
    public String measure() {
        if (!used.compareAndSet(false, true)) return "请重新发起测量";
        if (cancelled) return CANCELLED;
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) return "请先允许使用麦克风";
        short[][] recordings = { new short[RATE], new short[RATE], new short[RATE] };
        // Store the arrival timestamp at the end of each nonblocking read.
        long[][] arrivals = new long[3][RATE];
        long[] sent = new long[3];
        try {
            // Let the system's confirmation-button click finish before checking audio occupancy.
            for (int i = 0; i < 10 && !cancelled; i++) SystemClock.sleep(25);
            if (cancelled) return CANCELLED;
            if (audio.isMusicActive()) return "请先暂停正在播放的音乐或视频";
            boolean connected = false;
            for (AudioDeviceInfo d : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                if (bluetooth(d)) connected = true;
            }
            if (!connected) return "请先连接蓝牙耳机，选择耳机作为媒体输出";
            checkAudio(false);
            acquire(recordings, arrivals, sent);
            double[] ms = new double[3];
            for (int i = 0; i < 3; i++) {
                if (cancelled) return CANCELLED;
                ms[i] = ProbeSignal.delayMs(i, recordings[i], arrivals[i], sent[i]);
                if (Double.isNaN(ms[i])) {
                    return "未获得三次清晰回声，无法估计延迟。请保持耳机离耳，将一只耳机的出音孔靠近手机麦克风，在安静处重试。";
                }
            }
            if (cancelled) return CANCELLED;
            String samples = String.format(Locale.CHINA, "%.0f / %.0f / %.0f", ms[0], ms[1], ms[2]);
            Arrays.sort(ms);
            return String.format(Locale.CHINA,
                    "声学回环中位数约 %.0f ms，极差 %.0f ms\n三次结果为 %s ms\n含应用缓冲、蓝牙播放、声传播和手机采集，无法单独推算蓝牙单向延迟。",
                    ms[1], ms[2] - ms[0], samples);
        } catch (Aborted e) {
            return e.getMessage();
        } catch (RuntimeException e) {
            return cancelled ? CANCELLED : "无法使用音频设备，请检查麦克风权限和音频占用";
        } finally {
            for (short[] recording : recordings) Arrays.fill(recording, (short) 0);
        }
    }

    private void acquire(short[][] recordings, long[][] arrivals, long[] sent) throws Aborted {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            throw new Aborted("麦克风权限已关闭");
        int input = AudioRecord.getMinBufferSize(RATE, IN, PCM);
        int output = AudioTrack.getMinBufferSize(RATE, OUT, PCM);
        if (input <= 0 || output <= 0) throw new Aborted("当前设备不支持 48 kHz 回环采样");
        AudioRecord mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,
                RATE, IN, PCM, Math.max(input, RATE / 4));
        try {
            AudioTrack player = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder().setEncoding(PCM).setSampleRate(RATE)
                            .setChannelMask(OUT).build())
                    .setBufferSizeInBytes(Math.max(output, RATE / 5))
                    .setTransferMode(AudioTrack.MODE_STREAM).build();
            try {
                checkAudio(false);
                mic.startRecording();
                if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
                    throw new Aborted("无法启动手机麦克风");
                player.play();
                // First verify the live route while streaming zeros only.
                short[] silence = new short[RATE / 10];
                short[] warmup = new short[RATE / 2];
                try {
                    stream(mic, player, silence, null, warmup, null, -1);
                } finally {
                    Arrays.fill(warmup, (short) 0);
                }
                int device = checkRoute(mic, player);
                int underruns = player.getUnderrunCount();
                for (int i = 0; i < 3; i++) {
                    sent[i] = stream(mic, player, silence, ProbeSignal.sweep(i),
                            recordings[i], arrivals[i], device);
                    if (player.getUnderrunCount() != underruns)
                        throw new Aborted("播放缓冲发生中断，请稍后重试");
                }
            } finally {
                try {
                    if (player.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) player.pause();
                    player.flush();
                } finally {
                    player.release();
                }
            }
        } finally {
            mic.release();
        }
    }

    private long stream(AudioRecord mic, AudioTrack player, short[] silence, short[] sweep,
                        short[] recording, long[] arrivals, int device) throws Aborted {
        long start = 0, nextCheck = 0, deadline = SystemClock.elapsedRealtime() + 2000;
        int n = 0, written = 0;
        while (n < recording.length) {
            if (cancelled || Thread.currentThread().isInterrupted()) throw new Aborted(CANCELLED);
            long now = SystemClock.elapsedRealtime();
            if (now > deadline) throw new Aborted("录音超时，请检查麦克风是否被占用");
            if (now >= nextCheck) {
                checkAudio(true);
                if (device != -1 && checkRoute(mic, player) != device)
                    throw new Aborted("耳机已切换，测量已中止");
                nextCheck = now + 25;
            }
            boolean sending = sweep != null && written < sweep.length;
            short[] data = sending ? sweep : silence;
            int offset = sending ? written : 0;
            long submitted = System.nanoTime();
            if (cancelled) throw new Aborted(CANCELLED);
            int count = player.write(data, offset, data.length - offset, AudioTrack.WRITE_NON_BLOCKING);
            if (count < 0) throw new Aborted("播放中断，测量已停止");
            if (sending && count > 0) {
                if (written == 0) start = submitted;
                written += count;
            }
            int read = mic.read(recording, n, recording.length - n, AudioRecord.READ_NON_BLOCKING);
            if (read < 0) throw new Aborted("麦克风采集中断，测量已停止");
            n += read;
            if (read > 0 && arrivals != null) arrivals[n - 1] = System.nanoTime();
            if (n < recording.length) SystemClock.sleep(4);
        }
        if (sweep != null && written != sweep.length) throw new Aborted("未能完整播放测试音");
        return start;
    }

    private void checkAudio(boolean started) throws Aborted {
        if (cancelled) throw new Aborted(CANCELLED);
        if (audio.getMode() != AudioManager.MODE_NORMAL)
            throw new Aborted("请结束通话或语音聊天后再测量");
        if (audio.getActivePlaybackConfigurations().size() > (started ? 1 : 0))
            throw new Aborted("请暂停其他音频后再测量");
        int volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        if (volume <= 0 || audio.isStreamMute(AudioManager.STREAM_MUSIC) || volume * 5 > max * 2)
            throw new Aborted("请摘下耳机，将媒体音量设为非静音且不超过 40%");
    }

    private static boolean bluetooth(AudioDeviceInfo d) {
        return d != null && (d.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                || (Build.VERSION.SDK_INT >= 31 && d.getType() == AudioDeviceInfo.TYPE_BLE_HEADSET));
    }

    private static int checkRoute(AudioRecord mic, AudioTrack player) throws Aborted {
        AudioDeviceInfo input = mic.getRoutedDevice();
        if (input == null || input.getType() != AudioDeviceInfo.TYPE_BUILTIN_MIC)
            throw new Aborted("未使用手机内置麦克风，已停止测量");
        AudioDeviceInfo out;
        if (Build.VERSION.SDK_INT >= 36) {
            List<AudioDeviceInfo> devices = player.getRoutedDevices();
            if (devices.size() != 1) throw new Aborted("无法确认唯一的蓝牙媒体输出");
            out = devices.get(0);
        } else {
            out = player.getRoutedDevice();
        }
        if (!bluetooth(out)) throw new Aborted("实际播放未走蓝牙耳机，已停止测量");
        return out.getId();
    }

    private static final class Aborted extends Exception {
        Aborted(String reason) { super(reason); }
    }
}

/** Package-local DSP routines, independent of Android and testable on the JVM. */
final class ProbeSignal {
    static final int RATE = 48000;

    static short[] sweep(int trial) {
        double from = trial == 0 ? 800 : trial == 1 ? 4050 : 1250;
        double to = trial == 0 ? 4050 : trial == 1 ? 800 : 3450;
        short[] pcm = new short[RATE * 32 / 1000];
        for (int i = 0; i < pcm.length; i++) {
            double edge = Math.min(1, Math.min(i, pcm.length - 1 - i) / 192.0);
            double taper = 0.5 - 0.5 * Math.cos(Math.PI * edge);
            double cycles = i / (double) RATE * (from + (to - from) * i / (2 * pcm.length));
            pcm[i] = (short) Math.round(650 * taper * Math.sin(2 * Math.PI * cycles)); // -34 dBFS peak
        }
        return pcm;
    }

    static double delayMs(int trial, short[] recorded, long[] arrivals, long submitted) {
        int peak = match(sweep(trial), recorded);
        if (peak < 0) return Double.NaN;
        // Interpolate within the delivered microphone block. This includes app I/O queues.
        int end = peak;
        while (end < arrivals.length && arrivals[end] == 0) end++;
        if (end >= arrivals.length || end - peak > RATE / 20) return Double.NaN;
        double ms = (arrivals[end] - submitted) / 1e6 - (end + 1 - peak) * 1000.0 / RATE;
        return ms >= 20 && ms <= 900 ? ms : Double.NaN;
    }

    static int match(short[] reference, short[] recorded) {
        // Coarse normalized matched filter. Require a unique peak, even in a quiet room.
        final int step = 3;
        long refEnergy = 0;
        for (int i = 0; i < reference.length; i += step)
            refEnergy += reference[i] * reference[i];
        double[] scores = new double[(recorded.length - reference.length) / step + 1];
        int best = 0;
        for (int k = 0; k < scores.length; k++) {
            long dot = 0, energy = 0;
            for (int i = 0; i < reference.length; i += step) {
                int sample = recorded[k * step + i];
                dot += reference[i] * sample;
                energy += sample * sample;
            }
            if (energy < 9L * reference.length / step) continue;
            scores[k] = Math.abs(dot) / Math.sqrt((double) refEnergy * energy);
            if (scores[k] > scores[best]) best = k;
        }
        if (scores[best] < 0.30) return -1;
        for (int k = 0; k < scores.length; k++) {
            if (Math.abs(k - best) * step > RATE / 125 && scores[k] > scores[best] * 0.75)
                return -1;
        }
        for (int i = 0; i < reference.length; i++)
            if (Math.abs(recorded[best * step + i]) >= 32760) return -1;
        return best * step;
    }
}
