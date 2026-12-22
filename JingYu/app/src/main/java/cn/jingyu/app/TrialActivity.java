package cn.jingyu.app;

import android.Manifest;
import android.app.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.*;

public final class TrialActivity extends Activity {
    private static final int INK=0xff113832, TEAL=0xff006b5c, SUB=0xff526d67, PALE=0xffd9f2e9,
            WHITE=0xffffffff, MINT=0xff87f4ca, DARK=0xff0c3735;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private TextView mode, status, tips, intro, action, wornTab, benchTab, demo;
    private final TextView[] phases=new TextView[4];
    private LinearLayout buttons;
    private ToneTrial trial;
    private Duplex duplex;
    private boolean worn=true;
    private int dp(int i) { return Math.round(i*getResources().getDisplayMetrics().density); }
    private GradientDrawable shape(int c) {
        GradientDrawable d=new GradientDrawable();
        d.setColor(c); d.setCornerRadius(dp(16)); return d;
    }
    private LinearLayout row(LinearLayout parent,boolean horizontal,int space) {
        LinearLayout r=new LinearLayout(this);
        r.setOrientation(horizontal ? LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.topMargin=dp(space);
        parent.addView(r,p);
        return r;
    }
    private TextView label(LinearLayout parent,String name,int size,int color,boolean bold,int space) {
        TextView v=new TextView(this);
        v.setText(name); v.setTextSize(size); v.setTextColor(color);
        v.setLineSpacing(dp(3),1); v.setSoundEffectsEnabled(false);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.topMargin=dp(space);
        parent.addView(v,p);
        return v;
    }
    private void tint(TextView v,int bg,int fg) {
        v.setTextColor(fg);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x21000000),shape(bg),null));
    }
    private TextView button(LinearLayout parent,String name,View.OnClickListener click) {
        if (parent.getChildCount()>0) parent.addView(new Space(this),dp(7),1);
        TextView v=label(parent,name,15,TEAL,true,0);
        v.setGravity(Gravity.CENTER); v.setMinHeight(dp(50)); v.setFocusable(true);
        v.setPadding(dp(2),dp(5),dp(2),dp(5));
        v.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        tint(v,PALE,TEAL);
        v.setOnClickListener(click);
        return v;
    }

    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout page=new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        if (Build.VERSION.SDK_INT>=30) {
            getWindow().setDecorFitsSystemWindows(false);
            page.setOnApplyWindowInsetsListener((v,insets)->{
                android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                v.setPadding(i.left,i.top,i.right,i.bottom);
                return insets;
            });
        }
        ScrollView scroll=new ScrollView(this);
        page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(18),0,dp(18),dp(10));
        scroll.addView(body);
        TextView back=label(body,"‹   静域首页",15,TEAL,true,0);
        back.setGravity(Gravity.CENTER_VERTICAL); back.setMinHeight(dp(48));
        back.setOnClickListener(v->finish());
        label(body,"主动降噪实验",25,INK,true,0);
        label(body,"单频反相  /  80–350 Hz  /  仅限稳定嗡声",13,SUB,false,5);
        LinearLayout tabs=row(body,true,15);
        wornTab=button(tabs,"佩戴试听",v->select(true));
        benchTab=button(tabs,"离耳验证",v->select(false));
        LinearLayout card=row(body,false,14);
        card.setBackground(shape(DARK)); card.setPadding(dp(16),dp(15),dp(16),dp(16));
        mode=label(card,"",13,MINT,true,0);
        status=label(card,"",17,WHITE,true,9);
        status.setMinLines(2);
        buttons=row(body,true,12);
        for (int i=0;i<4;i++) {
            int q=i;
            phases[i]=button(buttons,(i*90)+"°",v->{
                if (trial!=null && trial.ready) {
                    trial.audition(q);
                    allow(false);
                }
            });
        }
        intro=label(body,"",15,INK,true,15);
        tips=label(body,"",14,SUB,false,6);
        label(body,"仅前台处理，不存录音。离开页面即停，蓝牙缓冲可能有短暂余音。",12,SUB,false,10);
        demo=button(row(body,true,15),"无声自检  ·  模拟 250 ms 延迟",v->simulate());
        LinearLayout bottom=row(page,true,0);
        bottom.setPadding(dp(18),dp(8),dp(18),dp(12));
        action=button(bottom,"",v->{
            if (trial!=null) stop();
            else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},1);
            else confirm();
        });
        select(true);
        setContentView(page);
    }

    private void select(boolean listen) {
        if (trial!=null) return;
        worn=listen;
        tint(wornTab,worn?TEAL:WHITE,worn?WHITE:TEAL);
        tint(benchTab,worn?WHITE:TEAL,worn?TEAL:WHITE);
        buttons.setVisibility(worn?View.VISIBLE:View.GONE);
        mode.setText("待机   /   当前静音");
        status.setText(worn?"先锁定环境主音，再手动选择相位。":"摘下双耳后，用手机麦克风对比反相声开关前后的主音变化。");
        intro.setText(worn?"靠听感选择相位":"只测手机麦克风所在位置");
        tips.setText(worn?"暂停音乐，在持续低频声旁保持手机和头部不动。锁定后，点一个角度试听约 1.3 秒，再与静音间隔比较。角度是相对基础反相信号的偏移。\n\n不同步时可能更响，左右耳也可能不同。听不到变化不要调高音量。感觉不适立即停止。"
                :"固定一只耳机的出音孔，靠近手机底部麦克风。先用四段微弱同频音估计声学响应，再交替关闭和开启补偿，做两次对照。\n\n测得的结果只对当前摆位有效。不能直接套用到耳内。全程保持离耳。");
        idle();
    }

    private void allow(boolean enabled) {
        for (TextView t:phases) {
            t.setEnabled(enabled);
            t.setAlpha(enabled?1:0.42f);
        }
    }
    private void idle() {
        trial=null; duplex=null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        allow(false);
        demo.setEnabled(true); wornTab.setEnabled(true); benchTab.setEnabled(true);
        tint(action,TEAL,WHITE);
        action.setText(worn?"准备试听":"准备离耳验证");
    }
    private void busy(String title) {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        demo.setEnabled(false); wornTab.setEnabled(false); benchTab.setEnabled(false);
        mode.setText(title);
        status.setText("正在准备…");
        action.setText("停止实验");
        tint(action,0xff993f2b,WHITE);
    }

    public void onRequestPermissionsResult(int code,String[] names,int[] results) {
        super.onRequestPermissionsResult(code,names,results);
        if (results.length>0 && results[0]==PackageManager.PERMISSION_GRANTED) confirm();
        else status.setText("未授权麦克风。仍可使用无声自检。");
    }
    private void confirm() {
        if (trial!=null || isFinishing()) return;
        new AlertDialog.Builder(this).setTitle(worn?"将进行短暂的低频试听":"请先摘下两只耳机")
            .setMessage(worn?
                "请暂停其他音频，确认只有蓝牙耳机输出，使用最低非静音媒体音量（上限 20%）。\n\n确认后先用手机麦克风寻找稳定低频。只有再点角度才会发声，可能让嗡声更明显。每轮最多 5 次，不要在试听中调高音量。"
                :"此模式会自动发送校准音与反相声。暂停其他音频，媒体音量非静音且不超过 30%。确认耳机已摘下并固定在手机麦克风旁，全程不要佩戴。")
            .setNegativeButton("取消",null)
            .setPositiveButton(worn?"开始锁频":"已摘下，开始验证",(d,w)->start()).show();
    }

    private void start() {
        if (!hasWindowFocus() && !isResumedForTrial) return;
        boolean listen=worn;
        ToneTrial current=trial=new ToneTrial(listen);
        Duplex io=duplex=new Duplex(this,listen);
        busy(listen?"佩戴试听   /   等待手动选择":"离耳验证   /   请勿佩戴");
        worker.execute(()->{
            String result;
            try {
                io.run((input,output)->{
                    String before=current.status;
                    boolean ok=current.step(input,output);
                    if (ok && !before.equals(current.status)) update(current);
                    return ok;
                });
                result=current.status;
            } catch (Exception e) { result=e.getMessage(); }
            complete(current,"本轮已停止",result);
        });
        update(current);
    }

    private void update(ToneTrial current) {
        runOnUiThread(()->{
            if (trial!=current) return;
            status.setText(current.status);
            allow(current.ready);
        });
    }

    private void complete(ToneTrial current,String title,String result) {
        runOnUiThread(()->{
            if (trial!=current) return;
            idle();
            mode.setText(title); status.setText(result);
        });
    }

    private void simulate() {
        ToneTrial current=trial=new ToneTrial(false);
        busy("无声自检   /   纯合成信号");
        worker.execute(()->{
            Random random=new Random(97);
            short[] ring=new short[12000], in=new short[1024], out=new short[1024];
            for (int n=0;n<980 && !Thread.currentThread().isInterrupted();n++) {
                for (int j=0;j<1024;j++) {
                    int k=n*1024+j;
                    double v=400*Math.sin(2*Math.PI*k*150.03/48000)+random.nextGaussian()*3;
                    in[j]=(short)Math.round(v+0.8*ring[k%ring.length]);
                }
                if (!current.step(in,out)) break;
                for (int j=0;j<1024;j++) ring[(n*1024+j)%ring.length]=out[j];
            }
            complete(current,"无声自检   /   纯合成信号",current.verified ?
                    String.format(Locale.CHINA,"模拟 150 Hz 主音平均减弱 %.1f dB。未使用耳机或麦克风，不能代表佩戴效果。",current.gain)
                    :"模拟未通过。未使用耳机或麦克风。");
        });
    }

    private void stop() {
        if (trial==null) return;
        if (duplex!=null) duplex.cancel();
        idle();
        mode.setText("已停止");
        status.setText("已取消本轮实验，蓝牙缓冲可能有短暂余音。");
    }
    private boolean isResumedForTrial;
    protected void onResume() { super.onResume(); isResumedForTrial=true; }
    protected void onPause() { isResumedForTrial=false; stop(); super.onPause(); }
    protected void onDestroy() { worker.shutdownNow(); super.onDestroy(); }
}
