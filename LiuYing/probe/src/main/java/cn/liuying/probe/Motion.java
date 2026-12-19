package cn.liuying.probe;
import android.app.Activity;
import android.graphics.*;
import android.view.View;
public class Motion extends Activity {
    int taps;
    public void onCreate(android.os.Bundle state) {
        super.onCreate(state);
        android.view.WindowManager.LayoutParams p0=getWindow().getAttributes();
        p0.preferredRefreshRate=120;
        getWindow().setAttributes(p0);
        View scene = new View(this) {
            final Paint p = new Paint(1);
            int frame,frames,rate;
            long next,last;
            final int target=Math.max(1,Math.min(144,getIntent().getIntExtra("fps",60)));
            protected void onDraw(Canvas c) {
                long now=System.nanoTime();
                if(now-last>=1000000000L){
                    rate=Math.round(frames*1e9f/(now-last));
                    android.util.Log.i("MotionTest","source "+rate+" fps, display "+getDisplay().getRefreshRate());
                    last=now;frames=0;
                }
                frames++;
                c.drawColor(0xff102233);
                p.setColor(0xff62efdc);
                p.setTextSize(60);
                c.drawText(rate+" FPS test   /   taps "+taps,70,300,p);
                float x = 100 + (getWidth()-200)*Math.abs(frame%120-60)/60f;
                c.drawRoundRect(x-90,550,x+90,1250,45,45,p);
                p.setColor(0xff284569);
                c.drawCircle(x,900,50,p);
                frame++;
                long step=1000000000L/target;
                if(next==0||now-next>step)next=now-3000000;
                next+=step;
                android.view.Choreographer.getInstance().postFrameCallback(new android.view.Choreographer.FrameCallback(){
                    public void doFrame(long time){
                        if(!isAttachedToWindow())return;
                        if(time+3000000>=next)invalidate();
                        else android.view.Choreographer.getInstance().postFrameCallback(this);
                    }
                });
            }
        };
        scene.setOnClickListener(v -> android.util.Log.i("MotionTest","touch "+(++taps)));
        setContentView(scene);
    }
}
