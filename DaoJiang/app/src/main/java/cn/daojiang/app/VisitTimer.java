package cn.daojiang.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

/** Keeps the active user-requested session visible. Bell owns the deadlines. */
public final class VisitTimer extends Service {
    private static final String CHANNEL="island_visits";
    private static final String STOP="cn.daojiang.app.STOP_VISITS";
    private static final int ID=45;

    static void start(Context context){
        try{context.startForegroundService(new Intent(context,VisitTimer.class));}
        catch(RuntimeException e){
            // A background reconnect can be ineligible. Bell remains scheduled.
            Log.w("DaoJiang","系统未允许启动前台计时 "+e.getClass().getSimpleName());
        }
    }
    static void stop(Context context){
        context.stopService(new Intent(context,VisitTimer.class));
    }
    private Notification notification(){
        NotificationChannel channel=new NotificationChannel(CHANNEL,"任务计时",NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
        Intent open=new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                |Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent home=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_IMMUTABLE);
        PendingIntent cancel=PendingIntent.getService(this,1,new Intent(this,VisitTimer.class)
                .setAction(STOP),PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder=new Notification.Builder(this,CHANNEL)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(Edition.NAME+"任务进行中")
                .setContentText("点此查看检查进度和剩余时间")
                .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setContentIntent(home)
                .addAction(new Notification.Action.Builder(Icon.createWithResource(this,
                        android.R.drawable.ic_delete),"立即停止",cancel).build());
        if(Build.VERSION.SDK_INT>=31)builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return builder.build();
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        IslandService island=IslandService.instance;
        if(intent!=null&&STOP.equals(intent.getAction())){
            if(island!=null&&island.running)island.stop("已从通知栏停止");
            stopSelf();
            return START_NOT_STICKY;
        }
        try{
            Notification n=notification();
            if(Build.VERSION.SDK_INT>=34)startForeground(ID,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(ID,n);
            if(island==null||!island.running)stopSelf(startId);
        }catch(RuntimeException e){
            Log.w("DaoJiang","无法显示前台计时 "+e.getClass().getSimpleName());
            stopSelf(startId);
        }
        return START_NOT_STICKY;
    }
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public void onDestroy(){
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
