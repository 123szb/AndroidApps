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
    static final int INK=0xff103a49, TEAL=0xff00695e, PAPER=0xfff3f7f6;
    SharedPreferences prefs;
    Link link;
    Desk desk;
    TextView status;
    EditText host,code;
    Button connect;
    boolean active;

    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    TextView label(LinearLayout p,String s,int size,int color,int top){
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        t.setPadding(0,dp(top),0,dp(6)); p.addView(t);return t;
    }
    Button button(LinearLayout p,String s,View.OnClickListener action){
        Button b=new Button(this); b.setText(s); b.setTextColor(Color.WHITE);
        b.setMinimumWidth(0); b.setMinWidth(0); b.setAllCaps(false);
        GradientDrawable bg=new GradientDrawable(); bg.setColor(TEAL); bg.setCornerRadius(dp(12));
        b.setBackground(bg); b.setOnClickListener(action); p.addView(b);return b;
    }
    EditText field(LinearLayout p,String hint){
        EditText e=new EditText(this); e.setHint(hint); e.setSingleLine(); e.setTextSize(16);
        e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        p.addView(e,-1,dp(54));return e;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        prefs=getSharedPreferences("desktop",MODE_PRIVATE);
        if(android.os.Build.VERSION.SDK_INT>=33)
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,()->{
                if(!hidePanel()){if(link!=null)finishLink("已断开");else finish();}
            });
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        home("");
    }
    void home(String message){
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        ScrollView scroll=new ScrollView(this); scroll.setBackgroundColor(PAPER);
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(26),dp(54),dp(26),dp(52));scroll.addView(body);
        label(body,"遥境   /   远程办公",15,TEAL,4);
        label(body,"连接电脑",30,INK,14).setTypeface(Typeface.DEFAULT_BOLD);
        boolean paired=prefs.contains("id");
        label(body,paired?"已绑定 Windows 电脑，可修改地址后重连。":"在电脑上打开遥境，查看 WLAN 地址与配对码。",15,INK,4);
        label(body,"电脑地址",14,TEAL,22);
        host=field(body,"IPv4 或 IPv6 地址");host.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);host.setText(prefs.getString("address",""));
        if(!paired){
            label(body,"首次配对",14,TEAL,10);
            code=field(body,"输入电脑显示的 32 位配对码");
            code.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        } else code=null;
        status=label(body,message,14,0xffa13e24,6);
        connect=button(body,"连接桌面",v->{
            if(link!=null){finishLink("已取消");return;}
            String ip=host.getText().toString().trim().replace('。','.').replace('：',':').replace('．','.');
            String id=paired?prefs.getString("id",""):code.getText().toString().replace(" ","").toUpperCase(Locale.ROOT);
            if(!android.net.InetAddresses.isNumericAddress(ip)){status.setText("请填写电脑的 IP 地址");return;}
            if(!paired&&!id.matches("[A-F0-9]{24}[0-9]{8}")){status.setText("请核对完整的 32 位配对码");return;}
            getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(host.getWindowToken(),0);
            link=new Link(this,ip,id); connect.setText("取消连接");status.setText("正在验证电脑身份…");link.start();
        });
        connect.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(54)));
        label(body,"轻点显示侧栏，双击执行左击，长按右击。双指缩放或平移。外接鼠标后点「捕获」可连续移动。Ctrl + Shift + 空格切换控制。",14,INK,20);
        if(paired) label(body,"更换电脑",16,TEAL,20).setOnClickListener(v->
            new AlertDialog.Builder(this).setMessage("清除本机绑定后，请在原电脑上解除绑定。")
            .setPositiveButton("清除",(d,i)->{prefs.edit().clear().apply();finishLink("");}).setNegativeButton("取消",null).show());
        Updates.add(this,body,TEAL);
        setContentView(scroll);
    }
    void frame(Bitmap b){
        if(desk==null) {
            active=true;
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN |
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            FrameLayout p=new FrameLayout(this);
            desk=new Desk(this,link);p.addView(desk,-1,-1);
            panel=new FrameLayout(this);
            panel.setVisibility(View.GONE);
            panel.setOnClickListener(v->hidePanel());
            p.addView(panel,-1,-1);
            ScrollView scroll=new ScrollView(this);
            FrameLayout.LayoutParams side=new FrameLayout.LayoutParams(dp(94),-2,Gravity.END|Gravity.CENTER_VERTICAL);
            side.setMargins(dp(10),dp(12),dp(12),dp(12));
            panel.addView(scroll,side);
            LinearLayout bar=new LinearLayout(this);
            bar.setOrientation(LinearLayout.VERTICAL);
            bar.setPadding(dp(6),dp(6),dp(6),dp(6));
            GradientDrawable bg=new GradientDrawable();
            bg.setColor(0xf0103a49); bg.setCornerRadius(dp(18));
            bar.setBackground(bg);scroll.addView(bar);
            String[] titles={"捕获","键盘","适应","断开",link.address.contains(":")?"IPv6":"IPv4",rotationTitle()};
            int[] order={5,2,0,1,4,3};
            for(int i:order){
                int index=i;
                Button b1=button(bar,titles[i],v->{
                    hidePanel();
                    if(index==0) toggle();
                    if(index==1) keys();
                    if(index==2) desk.reset();
                    if(index==3) finishLink("已断开");
                    if(index==4) Toast.makeText(this,"加密直连 · "+link.address,Toast.LENGTH_SHORT).show();
                    if(index==5){
                        link.send(6,0,0);
                        setRequestedOrientation(landscape()?ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT:
                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                    }
                });
                b1.setPadding(0,0,0,0);
                b1.setSingleLine();
                b1.setTextSize(14);
                if(i==5) rotate=b1;
                if(i==0) capture=b1;
                if(i==3)b1.setTextColor(0xffffb4ab);
                if(i!=5)b1.setBackgroundColor(Color.TRANSPARENT);
                b1.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(48)));
            }
            setContentView(p);desk.requestFocus();
        }
        desk.image=b;desk.invalidate();
    }
    Button capture,rotate;
    FrameLayout panel;
    boolean hidePanel(){
        if(panel==null || panel.getVisibility()!=View.VISIBLE)return false;
        panel.setVisibility(View.GONE);
        return true;
    }
    boolean landscape(){return getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;}
    String rotationTitle(){return landscape()?"竖屏":"横屏";}
    @Override public void onConfigurationChanged(Configuration config){
        super.onConfigurationChanged(config);
        if(desk!=null){
            rotate.setText(rotationTitle());
            desk.reset();
        }
    }
    void toggle(){
        if(desk.hasPointerCapture()) desk.releasePointerCapture();
        else {active=true;desk.requestFocus();desk.requestPointerCapture();}
        link.send(6,0,0);
    }
    void keys(){
        final int[][] combos={{27},{91},{18,9},{17,67},{17,86},{17,83},{17,90},{13},{8},{33},{34}};
        new AlertDialog.Builder(this).setItems(new String[]{"输入文字","Esc","Windows","切换窗口","复制","粘贴","保存","撤销","回车","退格","向上翻页","向下翻页"},(d,i)->{
            if(desk==null)return;
            if(i==0){
                EditText text=new EditText(this);
                text.setHint("可使用手机中文输入法");text.setSingleLine();
                text.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(200)});
                AlertDialog dialog=new AlertDialog.Builder(this).setTitle("发送到电脑光标处").setView(text)
                    .setPositiveButton("发送",(a,n)->{
                        if(desk==null)return;
                        String s=text.getText().toString();
                        for(int j=0;j<s.length();j++)link.send(7,s.charAt(j),0);
                    }).setNegativeButton("取消",null).create();
                dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
                dialog.show();text.requestFocus();return;
            }
            int[] k=combos[i-1];
            for(int v:k)link.send(5,v,1);
            for(int j=k.length-1;j>=0;j--)link.send(5,k[j],0);
        }).show();
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        if(desk!=null && e.getKeyCode()==KeyEvent.KEYCODE_SPACE && e.isCtrlPressed() && e.isShiftPressed()){
            if(e.getAction()==0 && e.getRepeatCount()==0) {
                if(active){active=false;desk.releasePointerCapture();link.send(6,0,0);}
                else toggle();
                Toast.makeText(this,active?"控制电脑":"外接键鼠已释放",Toast.LENGTH_SHORT).show();
            }
            return true;
        }
        if(desk!=null && active){
            int vk=Desk.vk(e.getKeyCode());
            if(vk!=0){link.send(5,vk,e.getAction()==KeyEvent.ACTION_DOWN?1:0);return true;}
        }
        return super.dispatchKeyEvent(e);
    }
    void finishLink(String reason){
        Link old=link;link=null;desk=null;
        panel=null;capture=rotate=null;
        if(old!=null) old.close();
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        home(reason);
    }
    @Override public void onWindowFocusChanged(boolean focus){
        super.onWindowFocusChanged(focus);
        if(!focus && desk!=null)link.send(6,0,0);
    }
    @Override public void onBackPressed(){if(!hidePanel()){if(link!=null)finishLink("已断开");else super.onBackPressed();}}
    @Override protected void onStop(){if(link!=null)finishLink("已断开");super.onStop();}
}
