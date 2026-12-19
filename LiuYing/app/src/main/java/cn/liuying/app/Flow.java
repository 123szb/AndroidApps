package cn.liuying.app;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.*;
import android.hardware.input.InputManager;
import android.media.projection.*;
import android.opengl.GLSurfaceView;
import android.os.*;
import android.view.*;
import android.widget.*;
import static android.view.WindowManager.LayoutParams.*;

public class Flow extends Service {
    static boolean running;
    final Handler ui=new Handler(Looper.getMainLooper());
    Context screen;
    WindowManager wm;
    MediaProjection mp;
    VirtualDisplay vd;
    Surface input;
    GLSurfaceView layer;
    Engine engine;
    TextView ball;
    WindowManager.LayoutParams bp,lp;
    volatile boolean enabled=true,video,right,hidden,compact,panel,visible=true,closed;
    volatile int fps,w,h,density;
    String axis;
    float opacity;
    SharedPreferences prefs;
    public IBinder onBind(Intent i){return null;}
    public int onStartCommand(Intent i,int flags,int id){
        if("end".equals(i.getAction())){stopSelf();return START_NOT_STICKY;}
        if(running)return START_NOT_STICKY;
        try{
            getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("flow","流影运行状态",NotificationManager.IMPORTANCE_LOW));
            PendingIntent end=PendingIntent.getService(this,1,new Intent(this,Flow.class).setAction("end"),PendingIntent.FLAG_IMMUTABLE);
            startForeground(8,new Notification.Builder(this,"flow").setSmallIcon(R.drawable.flow)
                .setContentTitle("流影正在处理画面").setContentText("点按停止共享和补帧")
                .setOngoing(true).setContentIntent(end).build());
            running=true;
            video=i.getBooleanExtra("video",false);fps=i.getIntExtra("fps",120);
            mp=getSystemService(MediaProjectionManager.class).getMediaProjection(Activity.RESULT_OK,i.getParcelableExtra("grant",Intent.class));
            mp.registerCallback(new MediaProjection.Callback(){
                public void onStop(){stopSelf();}
                public void onCapturedContentResize(int width,int height){if(!closed)resize(width,height);}
                public void onCapturedContentVisibilityChanged(boolean b){
                    if(closed)return;
                    visible=b;
                    if(layer!=null){lp.alpha=b&&enabled&&!passthrough?opacity:0;wm.updateViewLayout(layer,lp);}
                    if(ball!=null)ball.setVisibility(b?View.VISIBLE:View.INVISIBLE);
                }
            },ui);
            screen=createWindowContext(getSystemService(DisplayManager.class).getDisplay(0),TYPE_APPLICATION_OVERLAY,null);
            wm=screen.getSystemService(WindowManager.class);
            prefs=getSharedPreferences("flow",0);
            density=getResources().getDisplayMetrics().densityDpi;
            Rect bounds=bounds();resize(bounds.width(),bounds.height());
            opacity=video?1f:Math.max(0,getSystemService(InputManager.class).getMaximumObscuringOpacityForTouch()-.01f);
            layer=new GLSurfaceView(screen);
            layer.setEGLContextClientVersion(3);layer.setEGLConfigChooser(8,8,8,8,0,0);
            layer.setZOrderOnTop(true);layer.getHolder().setFormat(PixelFormat.TRANSLUCENT);
            screenHz=Math.round(screen.getDisplay().getRefreshRate());
            engine=new Engine(this);layer.setRenderer(engine);
            layer.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY);
            lp=params(-1,-1);lp.flags|=FLAG_NOT_TOUCHABLE|FLAG_LAYOUT_NO_LIMITS;
            lp.layoutInDisplayCutoutMode=LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            lp.setFitInsetsTypes(0);lp.alpha=opacity;lp.preferredRefreshRate=fps;
            for(Display.Mode m:screen.getDisplay().getSupportedModes()){
                if(Math.abs(m.getRefreshRate()-fps)<.5 && m.getPhysicalWidth()==screen.getDisplay().getMode().getPhysicalWidth())
                    lp.preferredDisplayModeId=m.getModeId();
            }
            wm.addView(layer,lp);
            makeBall();ui.post(tick);
            Choreographer.getInstance().postFrameCallback(pulse);
        }catch(RuntimeException e){fail(e);}
        return START_NOT_STICKY;
    }

    void fail(Exception e){
        android.util.Log.e("LiuYing","Session stopped",e);
        ui.post(()->{Toast.makeText(this,"无法处理画面，请检查悬浮窗和共享授权",Toast.LENGTH_LONG).show();stopSelf();});
    }
    Rect bounds(){return wm.getMaximumWindowMetrics().getBounds();}
    void resize(int width,int height){
        if(width<=0||height<=0)return;
        float scale=prefs.getBoolean("native",Build.MODEL.equalsIgnoreCase("NX809J"))
            ?1f:Math.min(1f,720f/Math.min(width,height));
        w=Math.round(width*scale);h=Math.round(height*scale);
        if(vd!=null && engine.source!=null){engine.source.setDefaultBufferSize(w,h);vd.resize(w,h,density);}
    }
    void attach(SurfaceTexture s){
        if(closed||s!=engine.source)return;
        try{
            s.setDefaultBufferSize(w,h);
            if(input!=null)input.release();
            input=new Surface(s);
            if(vd==null)vd=mp.createVirtualDisplay("Flow",w,h,density,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,input,null,ui);
            else vd.setSurface(input);
        }catch(RuntimeException e){fail(e);}
    }
    long next;
    final Choreographer.FrameCallback pulse=new Choreographer.FrameCallback(){
        public void doFrame(long t){
            if(closed)return;
            long step=1000000000L/fps;
            if(visible && engine.needsFrame() && t+300000>=next){
                if(next==0||t-next>step)next=t;
                next+=step;layer.requestRender();
            }
            Choreographer.getInstance().postFrameCallback(this);
        }
    };
    WindowManager.LayoutParams params(int width,int height){
        WindowManager.LayoutParams p=new WindowManager.LayoutParams(width,height,TYPE_APPLICATION_OVERLAY,
            FLAG_NOT_FOCUSABLE|FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
        p.gravity=Gravity.TOP|Gravity.LEFT;return p;
    }
    int dp(int n){return Math.round(n*density/160f);}
    void makeBall(){
        ball=new TextView(screen);ball.setGravity(Gravity.CENTER);ball.setTypeface(Typeface.DEFAULT_BOLD);
        ball.setElevation(dp(4));bp=params(1,1);
        GestureDetector detector=new GestureDetector(screen,new GestureDetector.SimpleOnGestureListener(){
            public boolean onDown(MotionEvent e){return true;}
            public boolean onSingleTapConfirmed(MotionEvent e){
                if(closed)return true;
                if(hidden)hidden=false;
                else if(panel && e.getY()>dp(120)){stopSelf();return true;}
                else panel=!panel;
                layout();return true;
            }
            public boolean onDoubleTap(MotionEvent e){
                if(!closed){enabled=!enabled;engine.enabled=enabled;panel=false;hidden=false;
                    lp.alpha=enabled&&visible&&!passthrough?opacity:0;wm.updateViewLayout(layer,lp);layout();}
                return true;
            }
        });
        detector.setIsLongpressEnabled(false);
        ball.setOnTouchListener(new View.OnTouchListener(){
            float x,y;int dx,dy;boolean drag;
            public boolean onTouch(View v,MotionEvent e){
                int a=e.getActionMasked();
                if(a==0){ui.removeCallbacks(shrink);x=e.getRawX();y=e.getRawY();dx=bp.x;dy=bp.y;drag=false;}
                float mx=e.getRawX()-x,my=e.getRawY()-y;
                if(a==2 && Math.hypot(mx,my)>dp(7))drag=true;
                detector.onTouchEvent(e);
                if(drag && a==2){
                    Rect r=bounds();
                    bp.x=Math.max(0,Math.min(r.width()-bp.width,dx+(int)mx));
                    bp.y=Math.max(dp(30),Math.min(r.height()-bp.height-dp(32),dy+(int)my));
                    wm.updateViewLayout(ball,bp);
                }
                if(a==1||a==3)ui.postDelayed(shrink,5000);
                if(drag && (a==1||a==3)){
                    Rect r=bounds();right=bp.x+bp.width/2>r.width()/2;
                    hidden=(right?mx:-mx)>dp(12) && (right?bp.x+bp.width>=r.width()-dp(6):bp.x<=dp(6));
                    panel=false;
                    prefs.edit().putBoolean(axis+"R",right).putFloat(axis+"Y",(float)bp.y/r.height()).apply();
                    layout();
                }
                return true;
            }
        });
        wm.addView(ball,bp);layout();
    }
    final Runnable shrink=()->{
        if(!closed&&!hidden&&!panel){compact=true;place();}
    };
    void layout(){
        compact=false;ui.removeCallbacks(shrink);ui.postDelayed(shrink,5000);place();
    }
    void place(){
        Rect r=bounds();axis=r.width()>r.height()?"wide":"tall";
        right=prefs.getBoolean(axis+"R",true);
        bp.width=dp(hidden?32:panel?210:compact?42:56);bp.height=dp(panel?164:compact?40:56);
        bp.x=right?r.width()-bp.width:0;
        bp.y=Math.max(dp(32),Math.min(r.height()-bp.height-dp(32),Math.round(r.height()*prefs.getFloat(axis+"Y",.34f))));
        ball.setSystemGestureExclusionRects(java.util.List.of(new Rect(0,0,bp.width,bp.height)));
        ball.setTextSize(panel?15:compact?12:13);wm.updateViewLayout(ball,bp);paint();
    }
    volatile boolean passthrough;
    volatile int screenHz=60;
    int in,out;
    void paint(){
        int color=!enabled||passthrough?Main.WHITE:out<fps*.9?0xffffbd73:Main.MINT;
        GradientDrawable bg=new GradientDrawable();bg.setColor(0xee101d30);bg.setStroke(dp(1),color);
        bg.setCornerRadius(dp(panel?18:30));ball.setBackground(bg);ball.setTextColor(color);
        ball.setText(hidden?"│":panel?(video?"视频":"游戏")+"  ·  目标 "+fps+"\n屏幕 "+screenHz+" Hz  ·  "+w+"×"+h+"\n采集 "+in+(passthrough&&enabled?"   原画":"   提交 "+out)+
            "\n双击"+(enabled?"关闭":"开启")+"补帧\n停止共享":compact?String.valueOf(enabled&&!passthrough?out:in):(enabled&&!passthrough?out:in)+"\n"+(enabled&&!passthrough?"输出":"采集"));
    }
    long last=SystemClock.elapsedRealtime();
    final Runnable tick=new Runnable(){
        public void run(){
            screenHz=Math.round(screen.getDisplay().getRefreshRate());
            long now=SystemClock.elapsedRealtime(),dt=Math.max(1,now-last);last=now;
            in=Math.round(engine.received.getAndSet(0)*1000f/dt);out=Math.round(engine.sent.getAndSet(0)*1000f/dt);
            int limit=Math.min(screenHz,fps);
            boolean direct=enabled && in>=limit*(passthrough?.85:.94);
            if(direct!=passthrough){
                passthrough=direct;
                lp.alpha=visible&&enabled&&!direct?opacity:0;
                wm.updateViewLayout(layer,lp);
            }
            paint();ui.postDelayed(this,1000);
        }
    };
    public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);if(ball!=null)ui.post(this::layout);}
    public void onDestroy(){
        closed=true;running=false;ui.removeCallbacksAndMessages(null);
        Choreographer.getInstance().removeFrameCallback(pulse);
        if(vd!=null)vd.release();
        if(input!=null)input.release();
        if(mp!=null)mp.stop();
        if(ball!=null&&ball.isAttachedToWindow())wm.removeViewImmediate(ball);
        if(layer!=null&&layer.isAttachedToWindow())wm.removeViewImmediate(layer);
        if(engine!=null&&engine.source!=null)engine.source.release();
        super.onDestroy();
    }
}
