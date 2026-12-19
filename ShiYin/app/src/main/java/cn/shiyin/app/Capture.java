package cn.shiyin.app;

import android.app.*;
import android.content.*;
import android.media.*;
import android.media.projection.*;
import android.media.session.*;
import android.os.*;
import java.util.*;

public class Capture extends Service {
    static volatile boolean active;
    static volatile String status="准备就绪";
    static volatile int changed;
    volatile boolean stop,interrupted;
    MediaProjection projection;
    final Handler main=new Handler(Looper.getMainLooper());
    public IBinder onBind(Intent i){return null;}
    public int onStartCommand(Intent i,int flags,int id){
        if("stop".equals(i.getAction())){
            stop=true;
            if(!active)stopSelf();
            return START_NOT_STICKY;
        }
        if(active)return START_NOT_STICKY;
        active=true;stop=false;interrupted=false;status="正在启动";
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("record","音乐采集",NotificationManager.IMPORTANCE_LOW));
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,Main.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent pause=PendingIntent.getService(this,1,new Intent(this,Capture.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
        try {
            startForeground(1,new Notification.Builder(this,"record").setSmallIcon(R.drawable.wave)
                .setContentTitle("拾音正在采集媒体声音").setContentText("点按返回拾音").setContentIntent(open)
                .setOngoing(true).addAction(new Notification.Action.Builder(null,"暂停并保存",pause).build()).build());
            Intent token=i.getParcelableExtra("token");
            projection=getSystemService(MediaProjectionManager.class).getMediaProjection(Activity.RESULT_OK,token);
            projection.registerCallback(new MediaProjection.Callback(){public void onStop(){if(!stop){interrupted=true;stop=true;}}},main);
            new Thread(this::record,"AudioCapture").start();
        }catch(Exception e){done("无法启动，请重新授权");}
        return START_NOT_STICKY;
    }
    void done(String result){
        if(projection!=null)projection.stop();
        status=result;changed++;active=false;
        stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
    }
    public void onDestroy(){stop=true;super.onDestroy();}
    static String value(MediaMetadata m,String key,String alt){
        String v=m.getString(key);return v==null||v.trim().isEmpty()?alt:v.trim();
    }
    Splitter.Song readSong(){
        try {
            Splitter.Song fallback=null;
            for(MediaController mc:getSystemService(MediaSessionManager.class).getActiveSessions(new ComponentName(this,Listener.class))){
                if(getPackageName().equals(mc.getPackageName()))continue;
                MediaMetadata m=mc.getMetadata();
                PlaybackState p=mc.getPlaybackState();
                if(m==null||p==null)continue;
                String title=value(m,MediaMetadata.METADATA_KEY_TITLE,value(m,MediaMetadata.METADATA_KEY_DISPLAY_TITLE,""));
                if(title.isEmpty())continue;
                boolean paused=p.getState()!=PlaybackState.STATE_PLAYING;
                Splitter.Song s=new Splitter.Song(mc.getPackageName(),title,value(m,MediaMetadata.METADATA_KEY_ARTIST,
                    value(m,MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE,"未知歌手")),paused);
                if(!paused)return s;
                if(p.getState()==PlaybackState.STATE_PAUSED&&fallback==null)fallback=s;
            }
            return fallback;
        } catch(SecurityException e){return null;}
    }
    @android.annotation.SuppressLint("MissingPermission")
    void record(){
        Library db=new Library(this);
        Splitter split=new Splitter(getFilesDir(),db);
        AudioRecord recorder=null;
        String error=null;
        try {
            AudioPlaybackCaptureConfiguration config=new AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA).excludeUid(android.os.Process.myUid()).build();
            AudioFormat format=new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build();
            recorder=new AudioRecord.Builder().setAudioFormat(format).setBufferSizeInBytes(192000)
                .setAudioPlaybackCaptureConfig(config).build();
            recorder.startRecording();
            byte[] block=new byte[3840];
            Splitter.Song current=null,pending=null;
            int switchAt=0,missing=0,published=0;
            for(int k=0;!stop;k++){
                int size=recorder.read(block,0,block.length);
                if(size!=block.length){if(stop)break;throw new java.io.IOException("内录中断");}
                // Session metadata can lead the playback queue by several blocks.
                if(k%4==0){
                    Splitter.Song next=readSong();
                    if(next!=null&&next.paused()&&(split.song==null||!next.key().equals(split.song.key())))next=null;
                    if(next==null){
                        pending=null;
                        if(++missing>=12){
                            if(split.song!=null)split.finish();
                            current=null;
                        }
                    }else{
                        missing=0;
                        if(split.song!=null&&!next.key().equals(split.song.key())&&split.out!=null){
                            if(pending==null||!pending.key().equals(next.key()))switchAt=k+7;
                            pending=next;
                        }else{
                            pending=null;
                            current=next;
                        }
                    }
                }
                if(pending!=null&&k>=switchAt){current=pending;pending=null;}
                split.accept(block,current);
                if(split.saved!=published){published=split.saved;changed++;}
                if(k%25==0){
                    if(getFilesDir().getUsableSpace()<24L*1024*1024)throw new java.io.IOException("存储空间不足");
                    long now=SystemClock.elapsedRealtime();
                    String label=split.song==null?"未命名音频":split.song.title();
                    status=split.lastSound==0||now-split.lastSound>3000?"未检测到声音，请播放音乐或检查内录限制":label+"  ·  已保存 "+split.saved+" 首";
                }
            }
        } catch(Exception e){error="采集停止 · "+e.getMessage();android.util.Log.e("ShiYin","record",e);}
        finally {
            if(recorder!=null)recorder.release();
            try{split.finish();}catch(Exception e){error="最后一段保存失败";android.util.Log.e("ShiYin","save",e);}
            db.close();
            String result=error!=null?error:split.saved==0?"未录到声音，播放器可能限制内录":"本次已保存 "+split.saved+" 首";
            main.post(()->done(interrupted?"系统已结束内录，需重新授权 · "+result:result));
        }
    }
}



