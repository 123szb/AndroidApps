package cn.yaojing.app;

import android.graphics.*;
import android.view.*;
import android.widget.*;

final class Controls extends Kit {
    final Desk desk;
    final Link link;
    final FrameLayout root, panel;
    final LinearLayout clicks,rail;
    final View wheel,edge;
    final FrameLayout drawer;
    boolean mouseDown,showButtons;
    int page=-1;
    VoiceSheet voice;
    Controls(Main m,FrameLayout parent){
        super(m);root=parent;desk=m.desk;link=m.link;
        showButtons=m.prefs.getBoolean("buttons",true);
        root.setMotionEventSplittingEnabled(true);
        clicks=stack(true);
        clicks.addView(mouseButton(2),d(46),d(46));
        clicks.addView(new View(m),d(12),1);
        clicks.addView(mouseButton(8),d(46),d(46));
        FrameLayout.LayoutParams foot=place(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        foot.bottomMargin=d(22);root.addView(clicks,foot);
        wheel=mouseButton(0);
        FrameLayout.LayoutParams wp=place(42,90,Gravity.END|Gravity.CENTER_VERTICAL);
        wp.rightMargin=d(39);root.addView(wheel,wp);
        edge=new FrameLayout(m);
        edge.setContentDescription("打开工具栏");
        ((FrameLayout)edge).addView(icon(7),place(18,18,Gravity.CENTER));
        surface(edge,0xbc233654,11);
        FrameLayout.LayoutParams ep=place(26,62,Gravity.END|Gravity.CENTER_VERTICAL);
        ep.rightMargin=d(5);root.addView(edge,ep);
        edge.setOnClickListener(v->show(0));
        panel=new FrameLayout(m);panel.setVisibility(View.GONE);
        panel.setOnClickListener(v->hide());root.addView(panel,-1,-1);
        // Keep Android's pointer on local controls layered over the video.
        for(View v:new View[]{panel,edge,clicks,wheel})
            v.setPointerIcon(PointerIcon.getSystemIcon(m,PointerIcon.TYPE_ARROW));
        rail=stack(false);rail.setBackground(box(0xf211192a,18));rail.setPadding(d(4),d(4),d(4),d(4));
        drawer=new FrameLayout(m);drawer.setClickable(true);drawer.setBackground(box(0xfa161f31,20));
        FrameLayout.LayoutParams rp=place(66,-2,Gravity.END|Gravity.CENTER_VERTICAL);rp.rightMargin=d(9);
        panel.addView(rail,rp); panel.addView(drawer);
        String[] names={"设置","键盘","显示桌面","语音输入"};
        for(int i=0;i<4;i++){
            final int item=i;
            LinearLayout cell=stack(false);cell.setGravity(Gravity.CENTER);
            cell.addView(icon(i),d(21),d(21));
            TextView title=text(names[i],11,WHITE);title.setGravity(Gravity.CENTER);
            title.setPadding(0,d(5),0,0);cell.addView(title);
            cell.setOnClickListener(v->{
                if(item==0)show(page==1?0:1);
                if(item==1)show(2);
                if(item==2){hide();combo(91,68);}
                if(item==3)show(3);
            });
            row(rail,cell,64,0);
        }
        layout();updateMouse();
    }
    void layout(){
        int w=m.getResources().getDisplayMetrics().widthPixels;
        int h=m.getResources().getDisplayMetrics().heightPixels;
        for(int i=0;i<4;i++)rail.getChildAt(i).getLayoutParams().height=Math.min(d(74),(h-d(40))/4);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(Math.min(d(336),w-d(108)),h-d(40),Gravity.END|Gravity.CENTER_VERTICAL);
        lp.rightMargin=d(85);drawer.setLayoutParams(lp);
        if(page>=2)hide();
    }
    void updateMouse(){
        int vis=showButtons&&desk.pad&&page<0?View.VISIBLE:View.GONE;
        clicks.setVisibility(vis);wheel.setVisibility(vis);
        desk.updatePointer();
    }
    void release(){
        mouseDown=false;
        for(int i=0;i<clicks.getChildCount();i++)clicks.getChildAt(i).setPressed(false);
        desk.cancelGesture();link.send(6,0,0);
    }
    View mouseButton(int flag){
        FrameLayout b=new FrameLayout(m);
        b.setContentDescription(flag==2?"左键":flag==8?"右键":"上下滑动滚轮");
        b.addView(icon(flag==2?4:flag==8?5:6),place(22,22,Gravity.CENTER));
        surface(b,0x9b1a273e,24);b.setClickable(true);
        b.setOnTouchListener(new View.OnTouchListener(){
            float anchor;
            public boolean onTouch(View v,MotionEvent e){
                int a=e.getActionMasked();
                if(a==MotionEvent.ACTION_DOWN){
                    anchor=e.getY();b.setPressed(true);
                    if(flag!=0){mouseDown=true;link.send(3,flag,1);}
                }else if(a==MotionEvent.ACTION_MOVE&&flag==0){
                    int steps=(int)((anchor-e.getY())/d(10));
                    if(steps!=0){link.send(4,0,steps*120);anchor-=steps*d(10);}
                }else if(a==MotionEvent.ACTION_CANCEL||a==MotionEvent.ACTION_UP){
                    b.setPressed(false);
                    if(flag!=0){link.send(3,flag,0);mouseDown=false;}
                }
                return true;
            }
        });
        return b;
    }
    void combo(int... keys){
        for(int k:keys)link.send(5,k,1);
        for(int i=keys.length-1;i>=0;i--)link.send(5,keys[i],0);
    }
    void show(int which){
        if(page<0)release();
        page=which;panel.setVisibility(View.VISIBLE);edge.setVisibility(View.GONE);
        updateMouse();
        rail.setVisibility(which>=2?View.GONE:View.VISIBLE);
        drawer.setVisibility(which==1?View.VISIBLE:View.GONE);
        for(int i=0;i<4;i++)surface(rail.getChildAt(i),i==0&&which==1?BLUE:0,13);
        if(which==1)settings();
        if(which==2)new KeyboardSheet(this).open();
        if(which==3){voice=new VoiceSheet(this);voice.open();}
    }
    void dismissVoice(){
        if(voice!=null){voice.close();voice=null;}
    }
    boolean hide(){
        if(page<0)return false;
        dismissVoice();
        page=-1;
        panel.setOnApplyWindowInsetsListener(null);
        if(m.getCurrentFocus() instanceof EditText)
            m.getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(),0);
        panel.setVisibility(View.GONE);edge.setVisibility(View.VISIBLE);
        while(panel.getChildCount()>2)panel.removeViewAt(2);
        desk.requestFocus();updateMouse();m.immersive();return true;
    }
    float getHz(){return m.getWindowManager().getDefaultDisplay().getRefreshRate();}
    void highlight(LinearLayout group,int selected){
        for(int i=0;i<group.getChildCount();i++){
            View item=group.getChildAt(i);
            surface(item,(Integer)item.getTag()==selected?BLUE:TILE,11);
        }
    }
    void settings(){settings(0);}
    void settings(int offset){
        drawer.removeAllViews();
        ScrollView scroll=new ScrollView(m);drawer.addView(scroll,-1,-1);
        if(offset>0)scroll.post(()->scroll.scrollTo(0,offset));
        LinearLayout body=stack(false);body.setPadding(d(15),d(12),d(15),d(16));scroll.addView(body);
        LinearLayout head=stack(true);row(body,head,40,0);
        TextView title=text("远程设置",18,WHITE);title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title,new LinearLayout.LayoutParams(0,-1,1));
        head.addView(key("收起",0,()->show(0)),d(56),-1);
        TextView stats=text("",12,LIGHT);row(body,stats,28,0);
        LinkStats metrics=m.metrics;
        TextView performance=text("",12,MUTED);
        if(metrics.fullscreen&&metrics.visible)row(body,performance,28,0);
        LinearLayout choices=stack(true);
        stats.post(new Runnable(){public void run(){
            if(page!=1||m.controls!=Controls.this||!stats.isAttachedToWindow())return;
            String path=link.reverse?"移动 IPv6":link.socket.getInetAddress() instanceof java.net.Inet6Address?"IPv6":"IPv4";
            stats.setText(path+"   ·   "+(m.video==null?"JPEG":"H.264   ·   "+m.video.width+" × "+m.video.height+
                "   ·   屏幕 "+Math.round(getHz())+" Hz"));
            if(metrics.fullscreen&&metrics.visible)
                performance.setText(metrics.latency.getText()+"    "+metrics.rate.getText()+"    "+metrics.traffic.getText());
            for(int i=0;i<choices.getChildCount();i++){
                TextView item=(TextView)choices.getChildAt(i);
                int target=(Integer)item.getTag();
                String value=target+" FPS\n"+m.video.estimate(target);
                if(!value.contentEquals(item.getText()))item.setText(value);
            }
            stats.postDelayed(this,1200);
        }});
        LinearLayout tools=stack(true);row(body,tools,44,8);
        share(tools,key(m.rotationTitle(),TILE,()->{hide();m.rotateScreen();}),44,2);
        share(tools,key("适应",metrics.fullscreen?TILE:BLUE,()->{metrics.setFullscreen(false);hide();}),44,2);
        share(tools,key("全屏",metrics.fullscreen?BLUE:TILE,()->{metrics.setFullscreen(true);hide();}),44,2);
        externalMouse(body);
        TextView privacy=key("",TILE,()->link.setPrivacy(link.privacy!=1));
        row(body,privacy,42,8);
        privacy.post(new Runnable(){
            int last=-10;
            public void run(){
                if(page!=1||m.controls!=Controls.this||!privacy.isAttachedToWindow())return;
                int state=link.privacy;
                if(state!=last){
                    last=state;
                    privacy.setEnabled(state>=0);
                    privacy.setText(state<0?"隐私屏 · 等待电脑端支持":state==1?"关闭电脑隐私屏":
                            state==2?"隐私屏未生效 · 重试":"开启电脑隐私屏");
                    privacy.setTextColor(state==2?RED:WHITE);
                    surface(privacy,state==1?BLUE:TILE,11);
                }
                privacy.postDelayed(this,250);
            }
        });
        if(!metrics.fullscreen)check(body,"显示性能数据",metrics.visible,"metrics",metrics::setMetrics);
        if(m.video!=null){
            row(body,text("目标帧率  ·  每分钟流量",13,MUTED),28,8);
            row(body,choices,55,0);
            for(int n:new int[]{60,120,144}){
                TextView button=key(n+" FPS\n"+m.video.estimate(n),m.video.target==n?BLUE:TILE,()->{
                    m.prefs.edit().putInt("frameRate",n).apply();
                    m.applyRate(n);
                    highlight(choices,n);
                });
                if(!m.supportsRate(n)){button.setEnabled(false);button.setAlpha(0.4f);}
                button.setTag(n);button.setTextSize(13);button.setLineSpacing(d(2),1);
                share(choices,button,55,2);
            }
            row(body,text("带「约」为估算，连接后按实测更新",11,MUTED),22,1);
            row(body,text("清晰度  ·  分辨率比例",13,MUTED),26,2);
            LinearLayout sizes=stack(true);row(body,sizes,40,0);
            for(int percent:new int[]{50,75,100}){
                TextView button=key(percent==100?"原画":percent+"%",m.video.quality==percent?BLUE:TILE,()->{
                    m.prefs.edit().putInt("quality",percent).apply();
                    m.video.quality=percent;highlight(sizes,percent);
                });
                button.setTag(percent);share(sizes,button,40,2);
            }
            check(body,"操作时优先低延迟",m.video.presenter.responsive,"responsive",v->m.video.presenter.responsive=v);
        }
        row(body,text("操作方式",13,MUTED),30,10);
        LinearLayout modes=stack(true);row(body,modes,44,2);
        for(int i=0;i<2;i++){
            boolean pad=i==0;
            share(modes,key(pad?"鼠标模式":"触屏模式",desk.pad==pad?BLUE:TILE,()->{
                desk.pad=pad;m.prefs.edit().putBoolean("pad",pad).apply();settings(scroll.getScrollY());
            }),44,2);
        }
        TextView tip=text(desk.pad?(desk.tapEnabled?"滑动移鼠标，轻点左击，连点两次双击":"滑动只移动鼠标，使用悬浮键点击"):"点击定位，长按右击，滑动拖拽",12,MUTED);
        row(body,tip,-2,10);
        if(desk.pad){
            check(body,"显示左右键与滚轮",showButtons,"buttons",v->showButtons=v);
            check(body,"轻点触控板执行左击",desk.tapEnabled,"tap",v->{
                desk.tapEnabled=v;tip.setText(v?"滑动移鼠标，轻点左击，连点两次双击":"滑动只移动鼠标，使用悬浮键点击");
            });
            TextView speed=text("触控板灵敏度    "+desk.speed,13,WHITE);row(body,speed,28,4);
            SeekBar bar=new SeekBar(m);bar.setMax(100);bar.setProgress(desk.speed);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar b,int n,boolean user){desk.speed=n;speed.setText("触控板灵敏度    "+n);}
                public void onStartTrackingTouch(SeekBar b){}
                public void onStopTrackingTouch(SeekBar b){m.prefs.edit().putInt("speed",desk.speed).apply();}
            });row(body,bar,38,0);
        }
        TextView stop=key("断开连接",0xff412734,()->m.finishLink("已断开"));stop.setTextColor(RED);row(body,stop,46,14);
    }
    void externalMouse(LinearLayout body){
        LinearLayout head=stack(true);row(body,head,36,10);
        TextView label=text("外接鼠标灵敏度    "+desk.mousePercent+"%",13,WHITE);
        head.addView(label,new LinearLayout.LayoutParams(0,-1,1));
        SeekBar bar=new SeekBar(m);
        bar.setContentDescription("外接鼠标灵敏度");
        bar.setMax(38);bar.setProgress((desk.mousePercent-10)/5);
        head.addView(key("重置",TILE,()->bar.setProgress(18)),d(56),d(34));
        TextView hint=text("",12,MUTED);
        hint.setText(mouseHint());
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int n,boolean user){
                desk.mousePercent=10+n*5;
                desk.resetMouse();
                label.setText("外接鼠标灵敏度    "+desk.mousePercent+"%");
                hint.setText(mouseHint());
                m.prefs.edit().putInt("externalMousePercent",desk.mousePercent).apply();
            }
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
        });
        row(body,bar,40,0);
        row(body,hint,-2,0);
    }
    String mouseHint(){
        return desk.mousePercent==100?"电脑原速 · 用手轻点右侧箭头打开设置":"匀速移动中，用手轻点右侧箭头打开设置";
    }
    void check(LinearLayout body,String title,boolean initial,String id,java.util.function.Consumer<Boolean> set){
        Switch sw=new Switch(m);sw.setText(title);sw.setTextColor(WHITE);sw.setTextSize(14);sw.setChecked(initial);
        int[][] states={{android.R.attr.state_checked},{}};
        sw.setThumbTintList(new android.content.res.ColorStateList(states,new int[]{WHITE,MUTED}));
        sw.setTrackTintList(new android.content.res.ColorStateList(states,new int[]{BLUE,TILE}));
        sw.setOnCheckedChangeListener((v,b)->{set.accept(b);m.prefs.edit().putBoolean(id,b).apply();});
        row(body,sw,46,2);
    }
}
