package cn.liuying.app;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

public class Main extends Activity {
    static final int INK=0xff0b111c, CARD=0xff172335, WHITE=0xfff4f8ff, MINT=0xff64ead4, FAINT=0xffa3b4ca;
    SharedPreferences prefs;
    boolean video;
    int fps;
    LinearLayout root;
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    TextView label(LinearLayout box,String s,int size,int color,int space){
        TextView v=new TextView(this);
        v.setText(s); v.setTextColor(color); v.setTextSize(size);
        v.setGravity(Gravity.CENTER_VERTICAL); v.setLineSpacing(dp(3),1);
        if(size>=20)v.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.topMargin=dp(space); box.addView(v,p); return v;
    }
    LinearLayout row(int top){
        LinearLayout r=new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.topMargin=dp(top); root.addView(r,p);return r;
    }
    void chip(LinearLayout r,String s,boolean active,View.OnClickListener action){
        TextView v=label(r,s,16,active?INK:WHITE,0);
        v.setGravity(Gravity.CENTER); v.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable bg=new GradientDrawable(); bg.setColor(active?MINT:CARD);
        bg.setCornerRadius(dp(16)); v.setBackground(bg);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(54),1);
        if(r.getChildCount()>1)p.leftMargin=dp(6);
        v.setLayoutParams(p);v.setOnClickListener(action);
    }
    public void onCreate(Bundle state){
        super.onCreate(state);
        prefs=getSharedPreferences("flow",0);
        video=prefs.getBoolean("video",false);
        getWindow().setBackgroundDrawableResource(android.R.color.black);
    }
    protected void onResume(){super.onResume(); draw();}
    void draw(){
        ScrollView page=new ScrollView(this);page.setBackgroundColor(INK);
        page.setOnApplyWindowInsetsListener((v,w)->{
            Insets i=w.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(i.left,i.top,i.right,i.bottom);return w;
        });
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20),dp(14),dp(20),dp(24));page.addView(root);
        LinearLayout bar=row(0);
        label(bar,"流影",26,WHITE,0).setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        cn.androidapps.update.Updates.add(this,bar,MINT);
        if(Flow.running){
            label(root,"正在处理共享画面",22,WHITE,30);
            label(root,"切回所选应用查看悬浮球。更换模式或应用前，请先停止本次共享。",15,FAINT,16);
            chip(row(24),"停止共享",true,v->{stopService(new Intent(this,Flow.class));v.postDelayed(this::draw,300);});
        }else{
            LinearLayout modes=row(20);
            chip(modes,"游戏",!video,v->select(false));chip(modes,"视频",video,v->select(true));
            String key=video?"movie":"game";
            fps=prefs.getInt(key,120);
            label(root,"目标帧率   /   FPS",14,FAINT,28);
            label(root,String.valueOf(fps),48,MINT,0);
            LinearLayout rates=row(10);
            for(int n: video?new int[]{48,60,90,120,144}:new int[]{90,120,144}){
                chip(rates,""+n,n==fps,v->{prefs.edit().putInt(key,n).apply();draw();});
            }
            LinearLayout quality=row(14);
            boolean full=prefs.getBoolean("native",android.os.Build.MODEL.equalsIgnoreCase("NX809J"));
            chip(quality,"省电 · 720p",!full,v->{prefs.edit().putBoolean("native",false).apply();draw();});
            chip(quality,"原生分辨率",full,v->{prefs.edit().putBoolean("native",true).apply();draw();});
            label(root,video?"请先全屏播放视频。补帧层会遮住播放器控件，双击悬浮球关闭补帧后可操作。音频由原应用播放。":
                "请先全屏打开游戏。半透明补帧层允许触摸穿透，可能出现重影和延迟。建议先在练习场试用。",15,FAINT,18);
            label(root,"仅选择单个应用",19,WHITE,26);
            label(root,"请勿共享整个屏幕，以免画面反复叠加。画面仅在本机处理，不录制、不上传。受保护视频可能黑屏。",15,FAINT,8);
            boolean ok=Settings.canDrawOverlays(this);
            chip(row(22),ok?"选择应用并开始":"允许显示悬浮球",true,v->{
                if(!Settings.canDrawOverlays(this)){
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));
                }else startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(),10);
            });
            label(root,"单击打开面板    ·    双击切换补帧\n静置 5 秒缩小，拖到边缘隐藏，向内滑动恢复。数字为采集或提交速率，采集达到显示上限时自动直通原画。",14,FAINT,20);
        }
        setContentView(page);
    }
    void select(boolean b){video=b;prefs.edit().putBoolean("video",b).apply();draw();}
    protected void onActivityResult(int req,int code,Intent data){
        super.onActivityResult(req,code,data);
        if(req==10 && code==RESULT_OK && data!=null){
            startForegroundService(new Intent(this,Flow.class).putExtra("grant",data)
                .putExtra("video",video).putExtra("fps",fps));
            root.postDelayed(this::draw,500);
        }
    }
}
