package cn.daojiang.app;

import android.app.Activity;
import android.app.KeyguardManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.TextView;

public final class Wake extends Activity {
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        IslandService s=IslandService.instance;
        if(s==null||!s.waking){finish();return;}
        TextView t=new TextView(this);
        t.setGravity(Gravity.CENTER);
        t.setText(Edition.NAME+"正在等待解锁\n解锁后会继续检查建筑");
        setContentView(t);
        KeyguardManager k=getSystemService(KeyguardManager.class);
        if(k.isKeyguardLocked()&&!k.isDeviceLocked()) k.requestDismissKeyguard(this,null);
        new Handler(Looper.getMainLooper()).postDelayed(this::finishAndRemoveTask,1600);
    }
}
