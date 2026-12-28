package cn.daojiang.app;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.*;

public final class Standby extends Activity {
    private long last;
    static boolean visible;
    @Override public void onResume(){super.onResume();visible=true;}
    @Override public void onPause(){visible=false;super.onPause();}
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams p=getWindow().getAttributes();
        p.screenBrightness=0.01f;getWindow().setAttributes(p);
        View black=new View(this);black.setBackgroundColor(Color.BLACK);
        black.setOnClickListener(v->{long now=IslandService.now();if(now-last<480)finish();last=now;});
        setContentView(black);
        WindowInsetsController c=getWindow().getInsetsController();
        if(c!=null){c.hide(WindowInsets.Type.systemBars());c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);}
    }
}
