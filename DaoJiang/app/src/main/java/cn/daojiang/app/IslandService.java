package cn.daojiang.app;

import android.accessibilityservice.*;
import android.app.KeyguardManager;
import android.content.*;
import android.graphics.*;
import android.hardware.HardwareBuffer;
import android.os.*;
import android.util.Log;
import android.view.*;
import android.view.accessibility.*;
import java.util.concurrent.*;


public final class IslandService extends AccessibilityService {
    static IslandService instance;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Reader reader=new Reader();
    private final BroadcastReceiver unlocked=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            if(awaitUnlock&&running&&!locked()){awaitUnlock=false;later(1200,IslandService.this::enter);}
        }
    };
    Plan plan;
    private TaskBar badge;
    private String launcher="";
    private final Runnable settleOverlay=this::syncOverlay;
    private VisitSchedule schedule=new VisitSchedule();
    private boolean pausePending;
    private Visit visit;
    private int mode,epoch;
    private long started;
    private String previous="",message="";
    private String previewKey="";
    private boolean wasOff,awaitUnlock,inGame,standby,delayedPreview;
    boolean running,waking;
    private PowerManager.WakeLock cpu;

    @Override protected void onServiceConnected(){
        instance=this;
        plan=new Plan(this);
        registerReceiver(unlocked,new IntentFilter(Intent.ACTION_USER_PRESENT));
        cpu=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"DaoJiang:Visit");
        cpu.setReferenceCounted(false);
        long due=plan.p.getLong("next",0);
        if(due>0&&plan.p.getBoolean("active",false)&&plan.p.getInt("mode",-1)==Rules.LOOP
                &&plan.p.getInt("boot",-1)==boot()){
            mode=Rules.LOOP;
            if(showBar()){running=true;VisitTimer.start(this);waitUntil(due,"恢复计时");}
        }else if(plan.p.getBoolean("active",false))stop("服务重新连接，请手动开始");
    }
    private int boot(){return android.provider.Settings.Global.getInt(getContentResolver(),"boot_count",-2);}
    private boolean locked(){
        KeyguardManager k=getSystemService(KeyguardManager.class);
        return k.isKeyguardLocked()||k.isDeviceLocked();
    }
    private boolean awake(){return getSystemService(PowerManager.class).isInteractive();}
    static long now(){return SystemClock.elapsedRealtime();}
    private String current(){
        AccessibilityNodeInfo node=getRootInActiveWindow();
        return node==null||node.getPackageName()==null?"":node.getPackageName().toString();
    }
    private void later(long delay,Runnable r){
        int token=epoch;
        main.postDelayed(()->{if(token==epoch&&running&&!schedule.paused())r.run();},delay);
    }
    String status(){
        if(schedule.paused())return "已暂停";
        if(pausePending)return "核对后暂停";
        if(schedule.alarm()>0)return message+" · "+remaining();
        return message;
    }
    private String remaining(){return Rules.duration(Math.max(0,(schedule.alarm()-now()+999)/1000));}
    private void render(){
        if(badge==null)return;
        String label=schedule.alarm()>0&&mode==Rules.LOOP?remaining():status();
        badge.render(label,schedule.paused(),pausePending,schedule.canCheck());
    }
    void say(String s){
        message=s;
        Log.i("DaoJiang",s);
        render();
    }
    void updateTransparency(int percent){
        if(badge==null)return;
        badge.setAlpha(Rules.barAlpha(percent));
        // The slider belongs to this app. Never leave an invisible touch target above it.
        if(badge.getVisibility()==View.VISIBLE)syncOverlay();
    }
    private String focusedPackage(){
        // A tap on our non-focusable strip may change the active accessibility
        // root temporarily. Follow the focused application underneath instead.
        for(AccessibilityWindowInfo window:getWindows()){
            if(!window.isFocused())continue;
            if(window.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION)return "";
            AccessibilityNodeInfo root=window.getRoot();
            if(root!=null&&root.getPackageName()!=null)return root.getPackageName().toString();
        }
        return current();
    }
    void syncOverlay(){
        if(badge==null||!running)return;
        String front=badge.getAlpha()>0&&awake()&&!locked()?focusedPackage():"";
        boolean desktop=!launcher.isEmpty()&&launcher.equals(front);
        boolean visible=desktop||Edition.GAME.equals(front);
        WindowManager.LayoutParams params=(WindowManager.LayoutParams)badge.getLayoutParams();
        int flags=visible?params.flags&~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE:
                params.flags|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        if(!visible)badge.setVisibility(View.GONE);
        WindowManager wm=getSystemService(WindowManager.class);
        int top=0;
        if(desktop){
            float dp=getResources().getDisplayMetrics().density;
            int inset=wm.getMaximumWindowMetrics().getWindowInsets().getInsetsIgnoringVisibility(
                    WindowInsets.Type.statusBars()|WindowInsets.Type.displayCutout()).top;
            top=Math.max(inset,Math.round(24*dp))+Math.round(6*dp);
        }
        if(params.flags!=flags||params.y!=top){
            params.flags=flags;
            params.y=top;
            try{wm.updateViewLayout(badge,params);}
            catch(WindowManager.BadTokenException|WindowManager.InvalidDisplayException|
                    IllegalArgumentException|SecurityException e){
                stop("顶部操作条连接已断开，请重新启动任务");return;
            }
        }
        if(visible)badge.setVisibility(View.VISIBLE);
    }
    private void refreshOverlay(){
        if(!running||badge==null)return;
        syncOverlay();
        // Focus and rotation sometimes settle after the first window event.
        main.removeCallbacks(settleOverlay);
        main.postDelayed(settleOverlay,220);
    }
    private boolean showBar(){
        if(this!=instance)return false;
        if(badge!=null&&badge.isAttachedToWindow())return true;
        ComponentName home=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .resolveActivity(getPackageManager());
        launcher=home==null||"android".equals(home.getPackageName())?"":home.getPackageName();
        TaskBar t=new TaskBar(this,this::togglePause,this::checkNow,()->stop("已手动停止"));
        t.setVisibility(View.GONE);
        t.setAlpha(Rules.barAlpha(plan.transparency()));
        WindowManager.LayoutParams p=new WindowManager.LayoutParams(-2,-2,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        |WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT);
        p.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;
        p.setFitInsetsTypes(0); // Apply a display-relative offset on the launcher only.
        try{
            getSystemService(WindowManager.class).addView(t,p);
            badge=t;main.post(this::refreshOverlay);return true;
        }catch(WindowManager.BadTokenException|WindowManager.InvalidDisplayException|SecurityException e){
            // A detached accessibility window must never start an unattended task.
            badge=null;stop("顶部操作条暂不可用，请等待无障碍重新连接后再启动");
            return false;
        }
    }
    void start(int runMode){
        if(running||!prepare(runMode,false))return;
        say("准备检查主岛");later(1250,this::enter);
    }
    private boolean prepare(int runMode,boolean delayed){
        if(!showBar())return false;
        previewKey="";delayedPreview=delayed;
        mode=runMode;running=true;epoch++;
        plan.p.edit().putBoolean("active",true).putInt("mode",mode).remove("next").apply();
        VisitTimer.start(this);
        return true;
    }
    void previewAfterDelay(){
        if(running||!prepare(Rules.PREVIEW,true))return;
        waitUntil(now()+12000,"灭屏预演");
    }
    void previewBuilding(String key){
        if(running||!Plan.BUILDINGS.contains(key))return;
        start(Rules.PREVIEW);previewKey=key;
    }
    private void cancelWork(){
        epoch++;awaitUnlock=false;waking=false;pausePending=false;visit=null;
        main.removeCallbacksAndMessages(null);
        Bell.cancel(this);
        if(cpu!=null&&cpu.isHeld())cpu.release();
        plan.p.edit().remove("next").apply();
    }
    boolean paused(){return schedule.paused();}
    boolean canCheck(){return running&&!pausePending&&schedule.canCheck();}
    void togglePause(){
        if(!running||pausePending)return;
        if(schedule.paused()){
            long due=schedule.resume(now());
            if(due>0)waitUntil(due,delayedPreview?"灭屏预演":"计时中");
            else enter();
        }else if(visit!=null&&visit.needsResolution()){
            // Finish checking a submitted action, or cancel a pending placement.
            // Do not discard the receipt and start a second upgrade on resume.
            pausePending=true;
            render();
        }else pauseNow();
    }
    boolean pausing(){return pausePending;}
    private void pauseNow(){
        cancelWork();
        schedule.pause();
        say("已暂停");
    }
    void checkNow(){
        if(!running||pausePending||!schedule.checkNow())return;
        cancelWork();
        enter();
    }
    void stop(String reason){
        running=false;
        cancelWork();
        schedule=new VisitSchedule();
        VisitTimer.stop(this);
        if(badge!=null){
            try{getSystemService(WindowManager.class).removeView(badge);}
            catch(IllegalArgumentException ignored){ /* Android already removed the overlay. */ }
            badge=null;
        }
        plan.p.edit().putBoolean("active",false).putString("last",reason).apply();
        Log.i("DaoJiang",reason);
    }
    private void tick(){
        long wakeAt=schedule.alarm();
        if(wakeAt==0)return;
        if(now()>=wakeAt){onBell();return;}
        render();
        later(Math.min(1000,wakeAt-now()),this::tick);
    }
    private void waitUntil(long due,String note){
        epoch++;
        long wakeAt=Math.max(due,now()+250);
        schedule.waitUntil(wakeAt);
        if(schedule.paused()||pausePending){pauseNow();return;}
        plan.p.edit().putLong("next",wakeAt).putInt("boot",boot()).apply();
        say(note);
        Bell.schedule(this,wakeAt);tick();
    }
    void onBell(){
        if(!running||schedule.alarm()==0)return;
        if(!schedule.fire(now())){Bell.schedule(this,schedule.alarm());return;}
        epoch++;Bell.cancel(this);enter();
    }
    private void enter(){
        if(!running||schedule.paused())return;
        if(previewKey.isEmpty()&&plan.selected()==0){stop("没有勾选项目");return;}
        wasOff=!awake();
        previous=current();
        standby=Standby.visible;
        if(wasOff){
            // Keep the CPU awake between the wakeup alarm and the game launch.
            // The separate Wake activity requests display power from Android.
            cpu.acquire(12000L);
            say("正在唤醒屏幕");
            waking=true;
            try{startActivity(new Intent(this,Wake.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}
            catch(RuntimeException ignored){waking=false;wakeFailed();return;}
            later(2050,()->afterWake(10));
        }else open();
    }
    private void afterWake(int remaining){
        String front=current();
        if(remaining>0&&(!awake()||locked()||front.isBlank()||front.equals("com.android.systemui"))){
            later(300,()->afterWake(remaining-1));return;
        }
        waking=false;
        if(!awake()){wakeFailed();return;}
        // An off display may have no accessibility root. After Wake closes,
        // use the actual foreground task instead of guessing a package.
        if(!locked()&&!front.isBlank()&&!front.equals("com.android.systemui")){
            previous=front;standby=Standby.visible;
        }
        open();
    }
    private void wakeFailed(){
        if(cpu.isHeld())cpu.release();
        if(mode==Rules.LOOP)waitUntil(now()+300000,"未能亮屏，稍后再试");
        else stop("未能自动亮屏，请检查后台启动权限");
    }
    private void open(){
        if(!awake()||locked()){
            if(cpu.isHeld())cpu.release();
            awaitUnlock=true;
            say("等待解锁");return;
        }
        // A transient system window or a different app does not prevent launching
        // this edition. capture() and gestureTo() independently require its game.
        try{
            String version=getPackageManager().getPackageInfo(Edition.GAME,0).versionName;
            if(!Edition.VERSION.equals(version)){stop("游戏版本变化，请重新适配");return;}
            Intent game=getPackageManager().getLaunchIntentForPackage(Edition.GAME);
            if(game==null){stop("未找到"+Edition.SERVER);return;}
            inGame=false;started=now();
            cpu.acquire(195000L);
            plan.p.edit().remove("next").apply();
            visit=new Visit(this,mode,previewKey,schedule.manual());
            say("等待主岛");startActivity(game.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
            read(1150);
        }catch(Exception e){stop("无法打开"+Edition.SERVER);}
    }
    void finishVisit(String note,long due){
        epoch++;visit=null;
        plan.p.edit().putString("last",note).apply();
        if(mode==Rules.LOOP)Log.i("DaoJiang",note);
        if(pausePending){pauseNow();return;}
        if(Edition.GAME.equals(current())&&!locked()){
            boolean goHome=true;
            if(Edition.GAME.equals(previous))goHome=false;
            else if(!previous.isBlank()&&!previous.equals("com.android.systemui")){
                try{
                    Intent back=standby?new Intent(this,Standby.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                            :getPackageManager().getLaunchIntentForPackage(previous);
                    if(back!=null){startActivity(back.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            |Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));goHome=false;}
                }catch(RuntimeException ignored){}
            }
            if(goHome){
                ComponentName home=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .resolveActivity(getPackageManager());
                previous=home==null?"":home.getPackageName();
                performGlobalAction(GLOBAL_ACTION_HOME);
            }
        }
        say("本轮结束");
        later(850,()->restoreScreen(note,due,6));
    }
    private void restoreScreen(String note,long due,int remaining){
        if(wasOff&&awake()){
            // The user may have switched tasks. Never lock an unrelated app.
            if(!previous.isBlank()&&previous.equals(current())&&!locked()){
                if(performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)){
                    later(600,()->completeVisit(note,due));return;
                }
            }else if(remaining>0){
                later(300,()->restoreScreen(note,due,remaining-1));return;
            }
        }
        completeVisit(note,due);
    }
    private void completeVisit(String note,long due){
        if(cpu.isHeld())cpu.release();
        if(mode==Rules.LOOP)waitUntil(due,"计时中");
        else if(delayedPreview)stop(note+(wasOff?(awake()?" · 已唤醒，未恢复灭屏":" · 已唤醒并恢复灭屏"):" · 到点时屏幕已亮"));
        else stop(note);
    }
    private Rect window(int id){
        AccessibilityNodeInfo n=getRootInActiveWindow();
        if(n==null||!Edition.GAME.contentEquals(String.valueOf(n.getPackageName()))||
                n.getWindowId()!=id||!awake()||locked())return null;
        Rect bounds=new Rect();n.getBoundsInScreen(bounds);
        Rect screen=getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds();
        if(!bounds.equals(screen)||!Rules.viewport(bounds.width(),bounds.height()))return null;
        for(AccessibilityWindowInfo w:getWindows()){
            if(w.getType()==AccessibilityWindowInfo.TYPE_INPUT_METHOD)return null;
        }
        return bounds;
    }
    private boolean retryNetwork(AccessibilityNodeInfo root){
        if(visit==null||!visit.canRetryNetwork())return false;
        if(root.findAccessibilityNodeInfosByText("连接中断").isEmpty()
                ||root.findAccessibilityNodeInfosByText("与服务器连接中断，请检查您的网络连接并重试。").isEmpty())return false;
        for(AccessibilityNodeInfo node:root.findAccessibilityNodeInfosByText("重试")){
            if("重试".contentEquals(String.valueOf(node.getText()))&&node.isVisibleToUser()&&node.isEnabled()
                    &&node.isClickable()&&"android.widget.Button".contentEquals(String.valueOf(node.getClassName()))
                    &&Edition.GAME.equals(current())&&awake()&&!locked()
                    &&node.performAction(AccessibilityNodeInfo.ACTION_CLICK)){
                visit.reconnecting();say("重新连接游戏");read(4100);return true;
            }
        }
        return false;
    }
    private int windowId;
    private long frameTime;
    private Rect frame;
    void read(long delay){later(delay,this::capture);}
    private void capture(){
        if(visit==null)return;
        if(now()-started>185000){visit.fail("本轮超时");return;}
        AccessibilityNodeInfo n=getRootInActiveWindow();
        if(n==null||!Edition.GAME.contentEquals(String.valueOf(n.getPackageName()))){
            if(!inGame&&now()-started<18000){read(720);return;}
            if(visit.needsResolution()){visit.fail("核对期间离开了游戏");return;}
            if(!awake()||locked()){awaitUnlock=true;say("等待解锁");return;}
            if(inGame&&mode==Rules.LOOP){
                long due=visit.recheckAt();
                visit=null;if(cpu.isHeld())cpu.release();
                waitUntil(due,"已离开游戏");
            }else if(inGame)stop("已离开游戏，操作停止");
            else visit.fail("未能回到游戏");
            return;
        }
        inGame=true;
        if(retryNetwork(n))return;
        int id=n.getWindowId();
        Rect rect=window(id);
        if(rect==null){
            if(now()-started<10000){read(800);return;}
            visit.fail("请在横屏全屏状态下运行游戏");return;
        }
        int ticket=epoch;
        boolean checkIdle=visit.checkIdle();
        String buildTarget=visit.buildTarget();
        long time=now();
        TakeScreenshotCallback cb=new TakeScreenshotCallback(){
            @Override public void onSuccess(ScreenshotResult result){
                Reader.Result data=null;
                try(HardwareBuffer buffer=result.getHardwareBuffer()){
                    Bitmap hardware=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
                    if(hardware!=null){
                        Bitmap raw=hardware.copy(Bitmap.Config.ARGB_8888,false);hardware.recycle();
                        if(raw!=null)try{
                            if(raw.getWidth()==rect.width()&&raw.getHeight()==rect.height())
                                data=reader.analyze(raw,checkIdle,buildTarget);
                        }finally{raw.recycle();}
                    }
                }catch(Exception e){Log.w("DaoJiang","读取失败 "+e.getClass().getSimpleName());}
                complete(data);
            }
            @Override public void onFailure(int code){complete(null);}
            private void complete(Reader.Result result){
                main.post(()->{
                    if(ticket!=epoch||!running||visit==null)return;
                    if(!rect.equals(window(id))){read(500);return;}
                    if(result==null||now()-time>3200){visit.retry("画面过期或无法截取");return;}
                    windowId=id;frameTime=time;frame=rect;
                    visit.process(result,time);
                });
            }
        };
        later(7000,()->{if(frameTime<time&&visit!=null)visit.fail("读取超时");});
        try{
            if(Build.VERSION.SDK_INT>=34)takeScreenshotOfWindow(id,worker,cb);
            else takeScreenshot(Display.DEFAULT_DISPLAY,worker,cb);
        }catch(RuntimeException e){visit.fail("无法读取游戏画面");}
    }
    void gesture(int x,int y,int endY,long duration,long settle){
        gestureTo(x,y,x,endY,duration,settle);
    }
    void slideCatalog(){
        gestureTo(920,425,340,425,740,1000);
    }
    void rewindCatalog(){
        gestureTo(340,425,920,425,740,1000);
    }
    private void gestureTo(int x,int y,int endX,int endY,long duration,long settle){
        if(visit==null||!running)return;
        if(!frame.equals(window(windowId))||now()-frameTime>1200){visit.fail("操作前画面已变化");return;}
        if(!(endX==x?visit.allows(x,y,endY):visit.canSlideCatalog())){visit.fail("已阻止不匹配的操作");return;}
        Path path=new Path();
        float px=Scene.screenX(x,frame.width(),frame.height()),sy=frame.height()/(float)Scene.H;
        if(px<4||px>=frame.width()-4){visit.fail("目标在可视范围外");return;}
        path.moveTo(px,y*sy);if(endY!=y||endX!=x)path.lineTo(Scene.screenX(endX,frame.width(),frame.height()),endY*sy);
        GestureDescription gesture=new GestureDescription.Builder().addStroke(
                new GestureDescription.StrokeDescription(path,0,duration)).build();
        int ticket=epoch;
        if(!dispatchGesture(gesture,new GestureResultCallback(){
            @Override public void onCompleted(GestureDescription d){if(ticket==epoch&&running)read(settle);}
            @Override public void onCancelled(GestureDescription d){if(ticket==epoch&&running)stop("手势中断，已停止");}
        },main))stop("系统未接受手势");
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e){
        refreshOverlay();
        if(awaitUnlock&&running&&awake()&&!locked()){awaitUnlock=false;later(1100,this::enter);}
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration configuration){
        super.onConfigurationChanged(configuration);
        refreshOverlay();
    }
    @Override public void onInterrupt(){if(running)stop("服务被中断");}
    @Override public void onDestroy(){
        if(instance==this)instance=null;
        if(running)stop("无障碍已关闭");
        unregisterReceiver(unlocked);worker.execute(reader::close);worker.shutdown();
        super.onDestroy();
    }
}
