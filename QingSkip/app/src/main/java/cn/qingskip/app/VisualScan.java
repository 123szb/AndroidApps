package cn.qingskip.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.annotation.TargetApi;
import android.app.KeyguardManager;
import android.content.SharedPreferences;
import android.graphics.*;
import android.hardware.HardwareBuffer;
import android.os.*;
import android.view.Display;
import android.view.accessibility.AccessibilityNodeInfo;
import android.util.Log;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import java.util.concurrent.*;

@TargetApi(30)
final class VisualScan {
    private final SkipService service;
    private final SharedPreferences prefs, memory;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private TextRecognizer reader;
    private long next, stableAfter;
    void entering(){stableAfter=SystemClock.uptimeMillis()+320;}
    private int epoch,attempts;
    private boolean busy,closed;
    private VisualRules.Hit check;
    private boolean checking;
    private long verifyAfter;


    VisualScan(SkipService s, SharedPreferences p){
        service=s; prefs=p; memory=s.getSharedPreferences("visual_hits",0);
    }

    void cancel(){
        epoch++;
        attempts=0;
        checking=false;
        check=null;
        main.removeCallbacksAndMessages(null);
    }

    void close(){
        cancel();
        closed=true;
        if(!busy) release();
    }

    private void release(){
        if(reader!=null) reader.close();
        worker.shutdown();
    }

    private boolean allowed(String pkg){
        return !closed && service.visualAllowed(pkg) && prefs.getBoolean("visual",false)
                && !service.getSystemService(KeyguardManager.class).isKeyguardLocked()
                && service.getSystemService(PowerManager.class).isInteractive();
    }

    private boolean valid(String pkg,int window,Rect bounds){
        if(!allowed(pkg)) return false;
        AccessibilityNodeInfo root=service.getRootInActiveWindow();
        if(root==null || !pkg.equals(String.valueOf(root.getPackageName())) ||
                root.getWindowId()!=window) return false;
        Rect r=new Rect();
        root.getBoundsInScreen(r);
        AccessibilityNodeInfo focus=root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        return r.equals(bounds) && (focus==null || (!focus.isPassword() && !focus.isEditable()));
    }

    void consider(String pkg,int window,Rect frame,boolean late,boolean marked){
        if(checking || busy || !allowed(pkg) || frame.width()<360 || frame.height()<360) return;
        long now=SystemClock.uptimeMillis();
        if(now<stableAfter || now<next || (!late && attempts>=5) ||
                (late && (!prefs.getBoolean("late",false) || !marked))) return;
        String saved=prefs.getBoolean("learn",false)?memory.getString(key(pkg,frame),null):null;
        if(!late) attempts++;
        next=now+(late?4000:saved==null?820:480);
        capture(pkg,window,frame,marked,saved,false);
    }

    private static String key(String pkg,Rect r){return pkg+(r.width()>r.height()?".wide":".tall");}

    private void capture(String pkg,int window,Rect frame,boolean marked,String saved,boolean verify){
        if(!valid(pkg,window,frame)){ if(verify) cancel(); return; }
        busy=true;
        int ticket=epoch;
        long start=SystemClock.uptimeMillis();
        boolean reward=prefs.getBoolean("reward",false);
        AccessibilityService.TakeScreenshotCallback callback=new AccessibilityService.TakeScreenshotCallback(){
            @Override public void onFailure(int code){finish(null);}
            @Override public void onSuccess(AccessibilityService.ScreenshotResult screenshot){
                try(HardwareBuffer buffer=screenshot.getHardwareBuffer()){
                    Bitmap hardware=Bitmap.wrapHardwareBuffer(buffer,screenshot.getColorSpace());
                    if(hardware==null){finish(null);return;}
                    Bitmap raw=hardware.copy(Bitmap.Config.ARGB_8888,false);
                    hardware.recycle();
                    if(raw==null){finish(null);return;}
                    int w=raw.getWidth(),h=raw.getHeight();
                    if(Build.VERSION.SDK_INT<34 && (frame.left!=0 || frame.top!=0 ||
                            w!=frame.width() || h!=frame.height())){
                        raw.recycle();finish(null);return;
                    }
                    if(Math.abs(w*(double)frame.height()/h/frame.width()-1)>.04){
                        raw.recycle();finish(null);return;
                    }
                    float scale=Math.min(1f,900f/Math.min(w,h));
                    Bitmap bitmap=Bitmap.createScaledBitmap(raw,Math.round(w*scale),Math.round(h*scale),true);
                    if(bitmap!=raw) raw.recycle();
                    if(reader==null) reader=TextRecognition.getClient(
                            new ChineseTextRecognizerOptions.Builder().build());
                    reader.process(InputImage.fromBitmap(bitmap,0)).addOnCompleteListener(worker,task->{
                        VisualRules.Result result=null;
                        try{
                            if(task.isSuccessful()) result=VisualRules.read(bitmap,task.getResult(),marked,
                                    reward,BiliCountdown.PACKAGE.equals(pkg));
                        } catch(RuntimeException ignored){Log.w("QingSkip","visual analysis failed");}
                        finally{bitmap.recycle();finish(result);}
                    });
                } catch(RuntimeException e){finish(null);}
            }
            private void finish(VisualRules.Result result){
                service.getMainExecutor().execute(()->{
                    busy=false;
                    if(closed){release();return;}
                    if(ticket!=epoch) return;
                    if(result==null || !valid(pkg,window,frame)){
                        if(verify) cancel();
                        return;
                    }
                    String key=key(pkg,frame);
                    if(verify){
                        if(result.readable && !result.blocked && !result.ad && result.hits.isEmpty() && check!=null &&
                                prefs.getBoolean("learn",false) && SystemClock.uptimeMillis()<verifyAfter+1800){
                            memory.edit().putString(key,check.encode()).apply();
                            Log.i("QingSkip","visual verified "+check.kind);
                        }
                        checking=false; check=null;
                        return;
                    }
                    VisualRules.Hit hit=result.choose(saved);
                    long elapsed=SystemClock.uptimeMillis()-start;

                    if(hit==null || elapsed>550) return;
                    tap(pkg,window,frame,hit,elapsed,hit.near(saved));
                });
            }
        };
        try{
            if(Build.VERSION.SDK_INT>=34) service.takeScreenshotOfWindow(window,worker,callback);
            else service.takeScreenshot(Display.DEFAULT_DISPLAY,worker,callback);
        }catch(RuntimeException e){busy=false;if(verify) cancel();}
    }

    private void tap(String pkg,int window,Rect frame,VisualRules.Hit hit,long elapsed,boolean learned){
        Path path=new Path();
        path.moveTo(frame.left+frame.width()*hit.x,frame.top+frame.height()*hit.y);
        GestureDescription tap=new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path,0,42)).build();
        int ticket=epoch;
        boolean sent=service.dispatchGesture(tap,new AccessibilityService.GestureResultCallback(){
            @Override public void onCompleted(GestureDescription gesture){
                if(ticket!=epoch || !allowed(pkg)) return;
                service.visualClicked((learned?"learned-":"visual-")+hit.kind,elapsed);
                if(!prefs.getBoolean("learn",false)) return;
                checking=true;
                check=hit;
                verifyAfter=SystemClock.uptimeMillis()+650;
                main.postAtTime(()->{
                    if(ticket!=epoch) return;
                    if(busy) cancel();
                    else capture(pkg,window,frame,false,null,true);
                },verifyAfter);
            }
        },main);
        if(sent) next=SystemClock.uptimeMillis()+2200;
    }
}
