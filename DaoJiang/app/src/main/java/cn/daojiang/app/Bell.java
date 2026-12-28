package cn.daojiang.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public final class Bell extends BroadcastReceiver {
    private static PendingIntent intent(Context c){
        return PendingIntent.getBroadcast(c,1,new Intent(c,Bell.class),PendingIntent.FLAG_IMMUTABLE);
    }
    static boolean precise(Context c){
        return Build.VERSION.SDK_INT<31||c.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }
    static void cancel(Context c){ c.getSystemService(AlarmManager.class).cancel(intent(c)); }
    static void schedule(Context c,long elapsed){
        AlarmManager a=c.getSystemService(AlarmManager.class);
        if(precise(c)){
            try{a.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,elapsed,intent(c));return;}
            catch(SecurityException ignored){ /* Access was revoked during scheduling. */ }
        }
        a.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,elapsed,intent(c));
    }
    @Override public void onReceive(Context context,Intent intent){
        IslandService s=IslandService.instance;
        if(s!=null)s.onBell();
    }
}
