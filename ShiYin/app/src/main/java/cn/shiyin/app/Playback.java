package cn.shiyin.app;

import android.app.*;
import android.content.*;
import android.media.*;
import android.media.session.*;
import android.os.*;
import android.widget.Toast;
import java.util.List;
import static android.media.session.PlaybackState.*;

public class Playback extends Service {
    // Activity and media callbacks all access the player on the main looper.
    private static Playback current;
    private static int revision;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable timeout=this::finish;
    private MediaPlayer player;
    private MediaSession session;
    private Library db;
    private Library.Track track;
    private boolean trash,playing,resumeOnGain,likedOnly;
    private String query="";
    private AudioManager audio;
    private AudioFocusRequest focus;
    private PendingIntent open;
    private final AudioAttributes attrs=new AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    private final BroadcastReceiver unplug=new BroadcastReceiver(){
        public void onReceive(Context c,Intent i){pause(false);}
    };

    static int revision(){return revision;}
    static long id(){return current==null||current.track==null?-1:current.track.id();}
    static boolean playing(){return current!=null&&current.playing;}
    static int position(){return current==null||current.player==null?0:current.player.getCurrentPosition();}
    static void seek(long id,int ms){
        if(current!=null&&id()==id&&current.player!=null){
            current.player.seekTo(ms,MediaPlayer.SEEK_CLOSEST);
            current.state(ms);
        }
    }
    static void stopPlayback(){if(current!=null)current.finish();}
    static void select(Context context,long id,boolean trash,boolean likedOnly,String query){
        if(current!=null&&id()==id){
            current.likedOnly=likedOnly;
            current.query=query;
            if(current.playing)current.pause(false);else current.resume();
        }else context.startForegroundService(new Intent(context,Playback.class)
            .setAction("select").putExtra("id",id).putExtra("trash",trash)
            .putExtra("liked",likedOnly).putExtra("query",query));
    }
    public IBinder onBind(Intent i){return null;}
    public void onCreate(){
        super.onCreate();
        db=new Library(this);
        audio=getSystemService(AudioManager.class);
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener(change->{
                if(change==AudioManager.AUDIOFOCUS_GAIN){if(resumeOnGain)resume();}
                else if(change==AudioManager.AUDIOFOCUS_LOSS)pause(false);
                else if(playing)pause(true);
            },handler).setWillPauseWhenDucked(true).build();
        session=new MediaSession(this,"ShiYin");
        open=PendingIntent.getActivity(this,0,new Intent(this,Main.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE);
        session.setSessionActivity(open);
        session.setCallback(new MediaSession.Callback(){
            public void onPlay(){resume();}
            public void onPause(){pause(false);}
            public void onStop(){finish();}
            public void onSeekTo(long pos){seek(id(),(int)pos);}
            public void onSkipToNext(){step(1);}
            public void onSkipToPrevious(){step(-1);}
            public void onCustomAction(String action,Bundle extras){if("stop".equals(action))finish();}
        },handler);
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel("music","音乐播放",NotificationManager.IMPORTANCE_LOW));
        IntentFilter filter=new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(unplug,filter,RECEIVER_NOT_EXPORTED);
        else registerReceiver(unplug,filter);
    }
    public int onStartCommand(Intent intent,int flags,int startId){
        switch(intent.getAction()){
            case "select":
                trash=intent.getBooleanExtra("trash",false);
                likedOnly=intent.getBooleanExtra("liked",false);
                query=intent.getStringExtra("query");
                long wanted=intent.getLongExtra("id",-1);
                for(var t:db.list(trash))if(t.id()==wanted){load(t);return START_NOT_STICKY;}
                finish();break;
            case "pause":pause(false);break;
            case "play":resume();break;
            case "next":step(1);break;
            case "prev":step(-1);break;
            default:finish();
        }
        if(track==null)stopSelf();
        return START_NOT_STICKY;
    }
    private Notification.Action action(String key,int icon,String title){
        PendingIntent pi=PendingIntent.getService(this,0,new Intent(this,Playback.class).setAction(key),PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this,icon),title,pi).build();
    }
    private void publish(){
        revision++;
        Notification.Builder n=new Notification.Builder(this,"music").setSmallIcon(R.drawable.wave)
            .setContentTitle(track.title()).setContentText(track.artist()).setContentIntent(open)
            .setOngoing(playing).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(action("prev",android.R.drawable.ic_media_previous,"上一首"))
            .addAction(playing?action("pause",android.R.drawable.ic_media_pause,"暂停"):action("play",android.R.drawable.ic_media_play,"继续"))
            .addAction(action("next",android.R.drawable.ic_media_next,"下一首"))
            .addAction(action("stop",android.R.drawable.ic_menu_close_clear_cancel,"停止"))
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0,1,2));
        startForeground(2,n.build());
    }
    private void state(long ms){
        session.setPlaybackState(new PlaybackState.Builder()
            .setActions(ACTION_PLAY|ACTION_PAUSE|ACTION_PLAY_PAUSE|ACTION_SEEK_TO|ACTION_SKIP_TO_NEXT|ACTION_SKIP_TO_PREVIOUS|ACTION_STOP)
            .addCustomAction("stop","停止",android.R.drawable.ic_menu_close_clear_cancel)
            .setState(playing?STATE_PLAYING:STATE_PAUSED,ms,playing?1f:0f).build());
    }
    private void load(Library.Track t){
        handler.removeCallbacks(timeout);
        if(player!=null)player.release();
        current=this;track=t;playing=false;resumeOnGain=false;
        player=new MediaPlayer();
        try{
            publish();
            player.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);
            player.setAudioAttributes(attrs);
            player.setDataSource(t.file().getPath());
            player.prepare();
            player.setOnErrorListener((p,w,e)->{if(p==player)fail();return true;});
            player.setOnCompletionListener(p->{if(p==player){if(trash)finish();else step(1);}});
            session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,t.title())
                .putString(MediaMetadata.METADATA_KEY_ARTIST,t.artist())
                .putLong(MediaMetadata.METADATA_KEY_DURATION,player.getDuration()).build());
            session.setActive(true);
            resume();
        }catch(Exception e){android.util.Log.e("ShiYin","play",e);fail();}
    }
    private void fail(){
        Toast.makeText(this,"无法播放这首录音",Toast.LENGTH_SHORT).show();
        finish();
    }
    private void step(int delta){
        if(track==null)return;
        List<Library.Track> rows=db.list(trash);
        for(int i=0;i<rows.size();i++)if(rows.get(i).id()==track.id()){
            for(int next=i+delta;next>=0&&next<rows.size();next+=delta){
                Library.Track candidate=rows.get(next);
                if((!likedOnly||candidate.liked())&&candidate.matches(query)){
                    load(candidate);
                    return;
                }
            }
            if(delta<0){seek(id(),0);return;}
            break;
        }
        finish();
    }
    private void resume(){
        if(player==null||playing)return;
        handler.removeCallbacks(timeout);
        resumeOnGain=false;
        if(audio.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){
            Toast.makeText(this,"暂时无法获得播放权限，请稍后重试",Toast.LENGTH_SHORT).show();
            finish();return;
        }
        player.start();playing=true;state(player.getCurrentPosition());publish();
    }
    private void pause(boolean temporary){
        if(player==null)return;
        resumeOnGain=temporary;
        if(!temporary)audio.abandonAudioFocusRequest(focus);
        if(!playing)return;
        player.pause();playing=false;state(player.getCurrentPosition());publish();
        handler.postDelayed(timeout,10*60*1000L);
    }
    private void clear(){
        handler.removeCallbacks(timeout);
        if(current==this)current=null;
        if(player!=null){player.release();player=null;}
        playing=false;resumeOnGain=false;track=null;
        audio.abandonAudioFocusRequest(focus);
        session.setActive(false);
        stopForeground(STOP_FOREGROUND_REMOVE);
        revision++;
    }
    private void finish(){clear();stopSelf();}
    public void onDestroy(){
        clear();unregisterReceiver(unplug);session.release();db.close();super.onDestroy();
    }
}
