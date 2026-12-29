package cn.daojiang.app;

import android.app.Activity;
import android.app.KeyguardManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.TextView;

public final class Wake extends Activity {
    private boolean requested;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        IslandService s=IslandService.instance;
        if(s==null||!s.waking){finish();return;}
        TextView t=new TextView(this);
        t.setGravity(Gravity.CENTER);
        KeyguardManager k=getSystemService(KeyguardManager.class);
        t.setText(Edition.NAME+(k.isKeyguardSecure()?"正在等待手动解锁":"正在唤醒屏幕"));
        setContentView(t);
        new Handler(Looper.getMainLooper()).postDelayed(this::finishAndRemoveTask,1600);
    }
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(!focused||requested)return;
        IslandService s=IslandService.instance;
        if(s==null||!s.waking){finishAndRemoveTask();return;}
        KeyguardManager k=getSystemService(KeyguardManager.class);
        if(k.isKeyguardLocked()&&!k.isKeyguardSecure()&&!k.isDeviceSecure()){
            requested=true;
            k.requestDismissKeyguard(this,null);
        }
    }
}
