package cn.yaojing.app;

import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import cn.androidapps.update.Updates;
import java.util.Locale;

final class Home extends Kit {
    final boolean paired;
    final EditText host,code;
    final TextView status,connect;
    final LinearLayout body;
    Home(Main m,String message){
        super(m);paired=m.prefs.contains("id");
        boolean wide=m.landscape()&&m.getResources().getConfiguration().screenWidthDp>=600;
        ScrollView scroll=new ScrollView(m);
        scroll.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xff18294b,BG,0xff0a101b}));
        scroll.setFillViewport(true);
        body=stack(false);body.setGravity(Gravity.TOP);scroll.addView(body);
        scroll.setOnApplyWindowInsetsListener((v,in)->{
            int margin=Math.max(d(20),(m.getResources().getDisplayMetrics().widthPixels-d(wide?740:510))/2);
            body.setPadding(margin,in.getSystemWindowInsetTop()+d(wide?4:16),margin,in.getSystemWindowInsetBottom()+d(20));return in;
        });
        body.setPadding(d(20),d(54),d(20),d(32));
        LinearLayout top=stack(true);row(body,top,46,0);
        TextView brand=text("遥境",25,WHITE);brand.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(brand,new LinearLayout.LayoutParams(0,-1,1));
        LinearLayout updates=stack(true);top.addView(updates,-2,-1);Updates.add(m,updates,LIGHT);
        if(!wide)row(body,text(paired?"我的设备":"添加电脑",15,MUTED),32,20);
        LinearLayout card=stack(false);card.setBackground(box(0xfc1b2941,22));
        card.setPadding(d(17),d(16),d(17),d(18));row(body,card,-2,7);
        LinearLayout head=stack(true);row(card,head,wide?54:76,0);
        head.addView(new Monitor(m),d(wide?68:90),d(wide?54:72));
        LinearLayout details=stack(false);details.setPadding(d(12),0,0,0);head.addView(details,-1,-1);
        TextView title=text("Windows 电脑",18,WHITE);title.setTypeface(Typeface.DEFAULT_BOLD);row(details,title,31,0);
        row(details,text(paired?"已绑定   ·   加密直连":"首次连接需配对",13,paired?0xff77e6c8:MUTED),24,1);
        if(!wide&&!paired)row(card,text("电脑地址",13,MUTED),24,16);
        LinearLayout fields=stack(wide);row(card,fields,-2,wide?12:0);
        host=field(fields,"IPv4 或 IPv6 地址",wide);host.setText(m.prefs.getString("address",""));
        if(!paired){
            if(!wide)row(fields,text("电脑端配对码",13,MUTED),24,12);
            code=field(fields,"输入完整的 32 位代码",wide);
        }else code=null;
        connect=key(paired?"连接桌面":"配对并连接",BLUE,this::connect);connect.setTextSize(16);
        (paired?host:code).setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO |
            android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        (paired?host:code).setOnEditorActionListener((v,id,event)->{
            if(id!=android.view.inputmethod.EditorInfo.IME_ACTION_GO)return false;
            connect();return true;
        });
        if(paired){
            fields.setVisibility(View.GONE);
            row(card,key("手动指定地址",TILE,()->fields.setVisibility(fields.isShown()?View.GONE:View.VISIBLE)),42,10);
            CheckBox auto=new CheckBox(m);auto.setText("打开遥境时自动连接");auto.setTextColor(WHITE);
            auto.setChecked(m.prefs.getBoolean("autoConnect",true));
            auto.setOnCheckedChangeListener((v,on)->m.prefs.edit().putBoolean("autoConnect",on).apply());
            row(card,auto,44,6);
        }
        row(card,connect,52,12);
        status=text(message,13,0xffffc692);row(body,status,-2,message.isEmpty()?0:10);
        if(paired){
            TextView mobile=key("移动网络 IPv6 反向直连",TILE,m::reverse);
            row(body,mobile,50,12);
        }
        TextView info=text(paired?"触控板操作":"连接准备",16,WHITE);info.setTypeface(Typeface.DEFAULT_BOLD);
        row(body,info,34,21);
        TextView hint=text(paired?"滑动移动光标，轻点左击，双击打开文件。按住悬浮左键再滑动可拖动。点右侧箭头打开工具栏。":"打开电脑上的遥境，输入 WLAN 地址与临时配对码。请勿向他人展示配对码。",14,MUTED);
        hint.setLineSpacing(d(5),1);row(body,hint,-2,4);
        if(paired)row(body,key("更换电脑",0,()->m.forget()),44,14);
        m.setContentView(scroll);
    }
    EditText field(LinearLayout card,String hint,boolean wide){
        EditText e=new EditText(m);e.setHint(hint);e.setTextColor(WHITE);e.setHintTextColor(MUTED);
        e.setPadding(d(12),0,d(10),0);e.setBackground(box(BG,11));e.setSingleLine();e.setTextSize(15);
        e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        if(wide)share(card,e,48,2);else row(card,e,48,5);return e;
    }
    void connect(){
        if(m.link!=null){m.finishLink("已取消");return;}
        String ip=host.getText().toString().trim().replace('。','.').replace('：',':').replace('．','.');
        String id=paired?m.prefs.getString("id",""):code.getText().toString().replace(" ","").toUpperCase(Locale.ROOT);
        if(!android.net.InetAddresses.isNumericAddress(ip)){status.setText("请填写电脑的 IP 地址");return;}
        if(!paired&&!id.matches("[A-F0-9]{24}[0-9]{8}")){status.setText("请核对完整的 32 位配对码");return;}
        m.getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(host.getWindowToken(),0);
        m.link=new Link(m,ip,id);m.link.auto=paired&&!host.isShown();waiting(m.link.auto?"正在连接我的电脑":"正在验证电脑身份");m.link.start();
    }
    void waiting(String hint){
        LinearLayout page=stack(false);page.setBackgroundColor(BG);page.setGravity(Gravity.CENTER);page.setPadding(d(30),0,d(30),0);
        page.addView(new ProgressBar(m),d(44),d(44));
        TextView t=text(hint,17,WHITE);t.setGravity(Gravity.CENTER);row(page,t,70,12);
        page.addView(key("取消连接",TILE,()->m.finishLink("已取消")),d(160),d(46));
        m.setContentView(page);
    }
    static final class Monitor extends View {
        Monitor(Main m){super(m);}
        @Override protected void onDraw(Canvas c){
            c.scale(getWidth()/90f,getHeight()/72f);
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(0xffb0c7ef);
            c.drawRoundRect(3,6,87,58,6,6,p);c.drawRect(40,57,50,63,p);c.drawRoundRect(29,62,61,65,2,2,p);
            p.setShader(new LinearGradient(0,8,84,55,0xff3346b3,0xff59d6fd,Shader.TileMode.CLAMP));
            c.drawRoundRect(6,9,84,55,4,4,p);
            p.setShader(null);p.setColor(0x854450fd);
            Path path=new Path();path.moveTo(7,47);path.cubicTo(36,3,53,66,83,15);path.lineTo(83,53);path.lineTo(7,53);path.close();c.drawPath(path,p);
            p.setColor(Color.WHITE);
            for(int i=0;i<4;i++){int x=36+(i%2)*10,y=22+(i/2)*10;c.drawRect(x,y,x+8,y+8,p);}
        }
    }
}
