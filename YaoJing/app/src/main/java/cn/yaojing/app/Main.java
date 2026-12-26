package cn.yaojing.app;

import android.app.*;
import android.content.*;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import cn.androidapps.update.Updates;
import java.util.Locale;

public class Main extends Activity {
    SharedPreferences prefs;
    Link link;
    Desk desk;
    StreamView video;
    Home landing;
    Controls controls;
    LinkStats metrics;
    boolean active;
    boolean scanning;
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        scanning=state!=null&&state.getBoolean("scanning");
        prefs=getSharedPreferences("desktop",MODE_PRIVATE);
        if(android.os.Build.VERSION.SDK_INT>=33)
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,()->{
                WindowInsets insets=getWindow().getDecorView().getRootWindowInsets();
                if(insets!=null&&insets.isVisible(WindowInsets.Type.ime())){
                    getWindow().getInsetsController().hide(WindowInsets.Type.ime());
                    return;
                }
                if(!hidePanel()){if(link!=null)finishLink("已断开");else finish();}
            });
        // Keep the pairing code out of screenshots. The remote desktop can be captured.
        home("");
    }
    @Override protected void onStart(){
        super.onStart();
        if(!scanning && link==null && landing!=null && landing.paired && prefs.getBoolean("autoConnect",true)
                && !isInMultiWindowMode() && !getSystemService(KeyguardManager.class).isDeviceLocked()){
            landing.connect();
        }
    }
    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        state.putBoolean("scanning",scanning);
    }
    @Override protected void onResume(){super.onResume();scanning=false;}
    void scan(){
        if(link!=null||scanning)return;
        scanning=true;
        startActivityForResult(new Intent(this,Scanner.class),61);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=61||result!=RESULT_OK||data==null||link!=null)return;
        String code=data.getStringExtra("code"),addresses=data.getStringExtra("addresses");
        if(landing.paired){
            String id=prefs.getString("id","");
            if(!code.startsWith(id)){
                landing.status.setText("这不是已绑定的电脑。如需切换，请先选择「更换电脑」。");return;
            }
            code=id;
        }else if(code.length()!=32){
            landing.status.setText("此码仅供已绑定设备使用，请在电脑端添加设备。");return;
        }
        link=new Link(this,addresses,code);
        link.scanned=true;
        landing.waiting("正在通过 IPv6 验证电脑身份");link.start();
    }
    void home(String message){
        WindowManager.LayoutParams attrs=getWindow().getAttributes();
        if(android.os.Build.VERSION.SDK_INT>=30)getWindow().setPreferMinimalPostProcessing(false);
        if(android.os.Build.VERSION.SDK_INT>=36)attrs.setFrameRatePowerSavingsBalanced(true);
        attrs.preferredDisplayModeId=0; attrs.preferredRefreshRate=0;getWindow().setAttributes(attrs);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(0);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        landing=new Home(this,message);
    }
    void forget(){
        new AlertDialog.Builder(this).setMessage("清除本机绑定后，请在原电脑上解除绑定。")
            .setPositiveButton("清除",(d,i)->{prefs.edit().clear().apply();finishLink("");})
            .setNegativeButton("取消",null).show();
    }
    void copyText(String label,String value){
        if(value.isEmpty()){Toast.makeText(this,"暂无可复制的"+label,Toast.LENGTH_SHORT).show();return;}
        ClipData clip=ClipData.newPlainText(label,value);
        if(android.os.Build.VERSION.SDK_INT>=33){
            android.os.PersistableBundle extras=new android.os.PersistableBundle();
            extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE,true);
            clip.getDescription().setExtras(extras);
        }
        getSystemService(ClipboardManager.class).setPrimaryClip(clip);
        if(android.os.Build.VERSION.SDK_INT<33)Toast.makeText(this,label+"已复制",Toast.LENGTH_SHORT).show();
    }
    void reverse(){
        if(link!=null)return;
        android.net.ConnectivityManager cm=getSystemService(android.net.ConnectivityManager.class);
        for(android.net.Network n:cm.getAllNetworks()){
            android.net.NetworkCapabilities caps=cm.getNetworkCapabilities(n);
            android.net.LinkProperties props=cm.getLinkProperties(n);
            if(caps==null||props==null||!caps.hasTransport(0)||!caps.hasCapability(12)||!caps.hasCapability(15))continue;
            for(android.net.LinkAddress item:props.getLinkAddresses()){
                java.net.InetAddress addr=item.getAddress();
                if(!(addr instanceof java.net.Inet6Address)||(addr.getAddress()[0]&224)!=32)continue;
                String ip=addr.getHostAddress();
                new AlertDialog.Builder(this).setTitle("等待电脑反向连接")
                    .setMessage("请在 Windows 遥境保存以下手机地址。地址变更后需重新填写。连接将使用移动流量。\n\n"+ip)
                    .setNeutralButton("复制地址",(d,i)->copyText("手机 IPv6",ip))
                    .setPositiveButton("等待连接",(d,i)->{
                        link=new Link(this,ip,prefs.getString("id",""));
                        link.reverse=true;landing.waiting("等待已绑定电脑连接，最长 35 秒");link.start();
                    }).setNegativeButton("取消",null).show();
                return;
            }
        }
        landing.status.setText("未找到移动网络 IPv6，请确认移动数据已连接");
    }
    void frame(Bitmap b){
        if(desk==null) {
            active=true;
            int fps=prefs.getInt("frameRate",120);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN |
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            FrameLayout p=new FrameLayout(this);
            p.setBackgroundColor(0xff081a21);
            LinkStats stats=metrics=new LinkStats(this,link,b);
            p.addView(stats,-1,-1);
            if(b==null){video=new StreamView(this,link);stats.stage.addView(video,-1,-1);}
            desk=new Desk(this,link);stats.stage.addView(desk,-1,-1);
            if(video!=null)desk.setBackgroundColor(Color.TRANSPARENT);
            applyRate(fps);
            controls=new Controls(this,p);
            landing=null;
            setContentView(p);desk.requestFocus();
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
        desk.image=b;desk.invalidate();
    }
    boolean supportsRate(int n){
        Display display=getWindowManager().getDefaultDisplay();
        for(Display.Mode mode:display.getSupportedModes())if(mode.getRefreshRate()>=n-0.5f)return true;
        return false;
    }
    void applyRate(int n){
        if(video==null)return;
        Display display=getWindowManager().getDefaultDisplay();
        Display.Mode current=display.getMode(),preferred=current;
        for(Display.Mode mode:display.getSupportedModes()){
            if(mode.getPhysicalWidth()==current.getPhysicalWidth() && mode.getPhysicalHeight()==current.getPhysicalHeight()
                && Math.abs(mode.getRefreshRate()-n)<Math.abs(preferred.getRefreshRate()-n))preferred=mode;
        }
        WindowManager.LayoutParams a=getWindow().getAttributes();
        if(android.os.Build.VERSION.SDK_INT>=30)getWindow().setPreferMinimalPostProcessing(true);
        if(android.os.Build.VERSION.SDK_INT>=36)a.setFrameRatePowerSavingsBalanced(n<=60);
        a.preferredDisplayModeId=preferred.getModeId();a.preferredRefreshRate=preferred.getRefreshRate();
        getWindow().setAttributes(a);
        video.setTarget(n);
    }
    void immersive(){
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN |
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }
    boolean hidePanel(){return controls!=null && controls.hide();}
    boolean landscape(){return getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;}
    String rotationTitle(){return landscape()?"竖屏":"横屏";}
    void rotateScreen(){
        controls.release();
        setRequestedOrientation(landscape()?ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT:
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }
    @Override public void onConfigurationChanged(Configuration config){
        super.onConfigurationChanged(config);
        if(controls!=null){
            controls.hide();controls.layout();metrics.restoreLayout();desk.reset();
        }else if(link==null&&landing!=null){
            Home old=landing;home(old.status.getText().toString());
            landing.host.setText(old.host.getText());
            if(landing.code!=null&&old.code!=null)landing.code.setText(old.code.getText());
        }
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        if(desk!=null && e.getKeyCode()==KeyEvent.KEYCODE_SPACE && e.isCtrlPressed() && e.isShiftPressed()){
            if(e.getAction()==0 && e.getRepeatCount()==0) {
                controls.release();
                active=!active;
                desk.updatePointer();
                Toast.makeText(this,active?"控制电脑":"外接键鼠已释放",Toast.LENGTH_SHORT).show();
            }
            return true;
        }
        if(desk!=null && active && controls.page<2){
            int vk=Desk.vk(e.getKeyCode());
            if(vk!=0){link.send(5,vk,e.getAction()==KeyEvent.ACTION_DOWN?1:0);return true;}
        }
        return super.dispatchKeyEvent(e);
    }
    void finishLink(String reason){
        if(controls!=null)controls.dismissVoice();
        Link old=link;link=null;desk=null;
        controls=null;video=null;metrics=null;
        if(old!=null) old.close();
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        home(reason);
    }
    @Override public void onWindowFocusChanged(boolean focus){
        super.onWindowFocusChanged(focus);
        if(controls!=null){
            if(!focus)controls.release();
            if(controls.voice!=null)controls.voice.windowFocus(focus);
            desk.updatePointer();
        }
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==VoiceSheet.MIC_REQUEST&&controls!=null&&controls.voice!=null)
            controls.voice.permissionResult();
    }
    @Override protected void onPause(){
        if(controls!=null&&controls.voice!=null)controls.voice.windowFocus(false);
        super.onPause();
    }
    @Override public void onBackPressed(){if(!hidePanel()){if(link!=null)finishLink("已断开");else super.onBackPressed();}}
    @Override protected void onStop(){if(link!=null)finishLink("已断开");super.onStop();}
}
