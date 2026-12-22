package cn.jingyu.app;

import android.Manifest;
import android.app.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.media.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import cn.androidapps.update.Updates;
import java.util.Locale;
import java.util.concurrent.*;

public final class Main extends Activity {
    private static final int INK=0xff113832, TEAL=0xff006b5c, SUB=0xff526d67, PALE=0xffd9f2e9,
            WHITE=0xffffffff, MINT=0xff87f4ca, DARK=0xff0c3735, SOFT=0xffc5e0da;
    private static final int MIC=1, LOOP=2;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private AudioManager audio;
    private Experiment experiment;
    private AcousticProbe probe;
    private SpectrumView chart;
    private LinearLayout findings;
    private TextView device,ports,source,clock,peak,level,summary,record,demo,measure,feedback,report;
    private final TextView[] scores=new TextView[6];
    private int pending;
    private final AudioDeviceCallback devices=new AudioDeviceCallback() {
        public void onAudioDevicesAdded(AudioDeviceInfo[] added) { routes(); }
        public void onAudioDevicesRemoved(AudioDeviceInfo[] removed) { routes(); }
    };

    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    private LinearLayout.LayoutParams params(int width,int height,int margin) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(width,height);
        p.topMargin=dp(margin);
        return p;
    }
    private GradientDrawable fill(int color,int radius) {
        GradientDrawable g=new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(radius));
        return g;
    }
    private LinearLayout box(LinearLayout parent,boolean row,int margin) {
        LinearLayout b=new LinearLayout(this);
        b.setOrientation(row ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (row) b.setGravity(Gravity.CENTER_VERTICAL);
        if (parent!=null) parent.addView(b,params(-1,-2,margin));
        return b;
    }
    private LinearLayout card(LinearLayout parent,int color) {
        LinearLayout b=box(parent,false,13);
        b.setBackground(fill(color,21));
        b.setPadding(dp(17),dp(16),dp(17),dp(16));
        return b;
    }
    private TextView label(LinearLayout parent,String name,int size,int color,boolean bold,int margin) {
        TextView t=new TextView(this);
        t.setText(name); t.setTextSize(size); t.setTextColor(color);
        t.setSoundEffectsEnabled(false);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(dp(1),1);
        parent.addView(t,params(-2,-2,margin));
        return t;
    }
    private <T extends View> T flex(T t) {
        LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)t.getLayoutParams();
        p.width=0; p.weight=1;
        return t;
    }
    private TextView button(LinearLayout parent,String text,boolean primary,View.OnClickListener click) {
        TextView t=label(parent,text,15,primary ? WHITE:TEAL,true,0);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x29000000),
                fill(primary ? TEAL:PALE,15),null));
        t.setGravity(Gravity.CENTER); t.setMinHeight(dp(49)); t.setFocusable(true);
        t.setPadding(dp(7),dp(5),dp(7),dp(5));
        t.setOnClickListener(click);
        return flex(t);
    }

    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        audio=getSystemService(AudioManager.class);
        ScrollView scroll=new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        if (Build.VERSION.SDK_INT>=30) {
            getWindow().setDecorFitsSystemWindows(false);
            scroll.setOnApplyWindowInsetsListener((v,insets)->{
                android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                v.setPadding(i.left,i.top,i.right,i.bottom);
                return insets;
            });
        }
        LinearLayout page=box(null,false,0);
        page.setPadding(dp(16),dp(8),dp(16),dp(28));
        scroll.addView(page);
        LinearLayout top=box(page,true,0);
        label(top,"静域",27,INK,true,0);
        flex(label(top,"   0.3",13,SUB,false,3));
        Updates.add(this,top,TEAL);
        device=label(page,"",16,INK,true,6);
        ports=label(page,"",12,SUB,false,3);
        LinearLayout launch=box(page,true,12);
        button(launch,"主动降噪实验    ·    进入试听  ›",false,v->{
            stop();
            startActivity(new android.content.Intent(this,TrialActivity.class));
        });
        LinearLayout visual=card(page,DARK);
        LinearLayout title=box(visual,true,0);
        source=flex(label(title,"环境频谱  ·  待采集",13,SOFT,false,0));
        clock=label(title,"10 s",13,MINT,true,0);
        LinearLayout values=box(visual,true,7);
        peak=flex(label(values,"— Hz",23,WHITE,true,0));
        level=label(values,"— dBFS",19,MINT,true,0);
        chart=new SpectrumView(this);
        visual.addView(chart,params(-1,dp(134),10));
        report=label(visual,"",12,SOFT,false,7);
        report.setVisibility(View.GONE);

        LinearLayout buttons=box(page,true,12);
        record=button(buttons,"采集 10 秒",true,v->{
            if (experiment!=null) stop(); else permission(MIC);
        });
        buttons.addView(new Space(this),dp(10),1);
        demo=button(buttons,"多场景模拟",false,v->start(true));
        label(page,"自动分段对比。仅在本机分析，不保存录音，离开即停。",12,SUB,false,7);
        findings=card(page,WHITE);
        findings.setVisibility(View.GONE);

        LinearLayout prediction=card(page,WHITE);
        LinearLayout heading=box(prediction,true,0);
        flex(label(heading,"单主音预测",17,INK,true,0));
        TextView detail=label(heading,"原理与限制",13,TEAL,true,0);
        detail.setMinHeight(dp(35)); detail.setGravity(Gravity.CENTER);
        detail.setOnClickListener(v->explain());
        summary=label(prediction,"寻找稳定主音，验证未来波形能否被预测。",13,SUB,false,2);
        LinearLayout columns=box(prediction,true,11);
        for (String name:new String[]{"预测跨度","理想同步","晚到 1 ms"})
            flex(label(columns,name,12,SUB,false,0)).setGravity(name.equals("预测跨度")?Gravity.START:Gravity.END);
        for (int i=0;i<3;i++) {
            LinearLayout row=box(prediction,true,6);
            flex(label(row,(50+100*i)+" ms",15,INK,false,0));
            for (int j=0;j<2;j++) {
                TextView t=flex(label(row,"—",15,TEAL,true,0));
                t.setGravity(Gravity.END); scores[i*2+j]=t;
            }
        }
        label(prediction,"正值表示模拟减弱，负值表示放大。这里没有向耳机发送反相声，也没有测量耳内降噪量。",12,SUB,false,11);

        LinearLayout loop=card(page,WHITE);
        label(loop,"离耳回环测量",17,INK,true,0);
        feedback=label(loop,"用手机麦克风接收耳机的三次短扫频，估算播放到采集的总延迟。此项会发声。",14,SUB,false,7);
        measure=button(box(loop,true,13),"准备测量",false,v->{
            if (probe!=null) stop(); else permission(LOOP);
        });
        setContentView(scroll);
    }

    private void routes() {
        AudioDeviceInfo media=null;
        int num=0;
        boolean input=false;
        for (AudioDeviceInfo d:audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int type=d.getType();
            if (d.isSink() && (type==AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || type==AudioDeviceInfo.TYPE_BLE_HEADSET)) {
                media=d; num++;
            }
        }
        for (AudioDeviceInfo d:audio.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
            int type=d.getType();
            if (type==AudioDeviceInfo.TYPE_BLUETOOTH_SCO || type==AudioDeviceInfo.TYPE_BLE_HEADSET)
                input=true;
        }
        if (media==null) device.setText("未发现蓝牙媒体端口");
        else {
            String kind=media.getType()==AudioDeviceInfo.TYPE_BLUETOOTH_A2DP?"A2DP":"LE Audio";
            device.setText(num>1 ? num+" 个蓝牙媒体端口" : media.getProductName()+"  ·  "+kind);
        }
        ports.setText((input?"蓝牙输入可见":"未发现蓝牙输入")+"   /   耳内反馈未确认");
    }

    private void explain() {
        new AlertDialog.Builder(this).setTitle("怎样看预测结果")
            .setMessage("频谱展示主频和数字录音电平（dBFS），无法换算成耳边声压。\n\n主频在 45–900 Hz 稳定半秒后，用过去约 171 毫秒的波形拟合主音与谐波。分别预测 50、150、250 毫秒之后的声音，再与后续采样相减。\n\n表格比较本次实验中相减前后的能量，含未参与预测的时间。第二列假设信号完全同步，第三列假设晚到 1 毫秒。横线表示还没有足够数据或没有稳定音。\n\n模型假设麦克风与耳朵在同一点，未计入佩戴、耳机响应和原厂降噪。蓝牙输入也可能只是通话麦克风。")
            .setPositiveButton("知道了",null).show();
    }

    private void permission(int action) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},action);
        } else if (action==MIC) start(false);
        else confirm();
    }

    public void onRequestPermissionsResult(int code,String[] names,int[] results) {
        super.onRequestPermissionsResult(code,names,results);
        if (results.length==0 || results[0]!=PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this,"未授权麦克风，仍可使用多场景模拟。可在系统应用设置中授权。",Toast.LENGTH_LONG).show();
        } else {
            pending=code;
            if (hasWindowFocus()) resumeRequest();
        }
    }

    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) resumeRequest();
    }

    private void resumeRequest() {
        int code=pending;
        pending=0;
        if (code==MIC || code==LOOP) permission(code);
    }

    private void confirm() {
        new AlertDialog.Builder(this).setTitle("先摘下两只耳机")
            .setMessage("此实验会播放三次短扫频。暂停音乐和视频，确认媒体输出为蓝牙耳机，媒体音量非静音且不超过 40%。\n\n将一只耳机的出音孔靠近手机底部麦克风，保持约 4 秒。测量期间不要佩戴耳机或切换设备。")
            .setNegativeButton("取消",null)
            .setPositiveButton("已摘下，开始测量",(dialog,which)->loop()).show();
    }

    private void loop() {
        AcousticProbe current=new AcousticProbe(this);
        probe=current;
        feedback.setText("正在测量，请保持耳机离耳…");
        controls();
        worker.execute(()->{
            String result=current.measure();
            runOnUiThread(()->{
                if (probe!=current) return;
                feedback.setText(result);
                probe=null; controls();
            });
        });
    }

    private void start(boolean simulated) {
        Experiment current=new Experiment(this);
        experiment=current;
        controls();
        chart.update(null);
        findings.setVisibility(View.GONE);
        findings.removeAllViews();
        report.setVisibility(View.GONE);
        peak.setText("— Hz"); level.setText("— dBFS");
        summary.setText("正在寻找持续半秒以上的稳定主音…");
        for (TextView t:scores) t.setText("—");
        clock.setText("0.0 s");
        source.setText(simulated?"无声模拟  ·  合成信号":"正在确认麦克风…");
        worker.execute(()->{
            String result=current.run(simulated,s->runOnUiThread(()->{
                if (experiment==current) render(s,simulated);
            }),()->runOnUiThread(()->{
                if (experiment==current) source.setText("采样结束，正在分段对比…");
            }));
            runOnUiThread(()->{
                if (experiment!=current) return;
                experiment=null; controls(); source.setText(result);
                if (current.scenes!=null) breakdown(current.scenes,simulated);
                if (current.report!=null) {
                    report.setText(current.report);
                    report.setVisibility(View.VISIBLE);
                }
            });
        });
    }

    private static final int[] COLORS={0xff637a73,TEAL,0xff355a9a,0xff80569a,0xffac4921};

    private void breakdown(SceneReport r,boolean demoInput) {
        findings.setVisibility(View.VISIBLE);
        label(findings,demoInput?"合成信号  ·  分段对比":"实际环境  ·  分段对比",18,INK,true,0);
        label(findings,"前 2 秒预热，比较后 8 秒。全程没有向耳机发声。",12,SUB,false,5);
        label(findings,String.format(Locale.CHINA,"录音处理前后    %.1f → %.1f dBFS",r.all.before(),r.all.after()),15,INK,true,11);
        label(findings,"录音列为事后滤波和短峰压低。预测列为提前 150 ms 计算反相波形的模拟结果。",13,SUB,false,4);
        View strip=new View(this) {
            final android.graphics.Paint paint=new android.graphics.Paint();
            @Override protected void onDraw(android.graphics.Canvas canvas) {
                float unit=getWidth()/160f;
                for (int i=0;i<160;i++) {
                    int k=i+SceneReport.WARM;
                    paint.setColor(COLORS[r.kind[k]]);
                    float h=(float)Math.max(0.06,Math.min(1,(r.level[k]+90)/90));
                    canvas.drawRect(i*unit,(1-h)*getHeight(),(i+1)*unit,getHeight(),paint);
                }
            }
        };
        strip.setContentDescription("后八秒的录音电平，颜色对应下方声音类别");
        findings.addView(strip,params(-1,dp(58),4));
        LinearLayout marks=box(findings,true,1);
        flex(label(marks,"2 s",11,SUB,false,0));
        label(marks,"10 s",11,SUB,false,0);
        line("声音类型","时长","录音","预测",SUB,true);
        for (int i=0;i<r.groups.length;i++) {
            SceneReport.Group g=r.groups[i];
            if (g.frames!=0)
                line(SceneReport.NAMES[i],fmt("%.2f s",g.frames*0.05),delta(g,false),delta(g,true),COLORS[i],false);
        }
        line("全部","8.00 s",delta(r.all,false),delta(r.all,true),INK,false);
        label(findings,"单位 dB。正值减弱，负值放大，横线表示未参与或无有效信号。录音变小不等于耳内更安静。",12,SUB,false,8);
        SceneReport.Group burst=r.groups[SceneReport.BURST];
        if (r.events>0) label(findings,String.format(Locale.CHINA,
                "短促声共 %d 段，录音峰值 %.1f → %.1f dBFS。",r.events,
                SceneReport.db(burst.maxBefore*burst.maxBefore),SceneReport.db(burst.maxAfter*burst.maxAfter)),13,INK,false,8);
        if (r.clipped>0) label(findings,"检测到接近削波的采样，部分峰值可能失真。",13,COLORS[4],true,8);
        label(findings,"多频反相预测  ·  40–400 Hz",16,INK,true,17);
        line("提前量","参与率","主频 Hz","变化 dB",SUB,true);
        for (int i=0;i<r.predictions.length;i++) {
            BandPredictor.Result p=r.predictions[i];
            boolean has=p.coverage>0;
            line(SceneReport.DELAYS[i]+" ms",fmt("%.1f%%",p.coverage*100),
                    has?fmt("%.1f",p.peakHz):"—",has?change(p.beforeDb-p.afterDb):"—",INK,false);
        }
        String message=r.all.used==0?"150 ms 下未找到可预测的稳定低频，保持原信号。":
                String.format(Locale.CHINA,"150 ms 下有 %.2f 秒被放大超过 1 dB，已计入总体结果。",r.all.added*0.05);
        label(findings,message,13,r.all.added>0?COLORS[4]:SUB,false,10);
        label(findings,"类型按每 50 ms 的电平、起伏和音调稳定性估计，无法判断具体声源。提前量为假设值，未测得蓝牙延迟。",12,SUB,false,6);
    }

    private String delta(SceneReport.Group g,boolean prediction) {
        if (prediction && g.used==0) return "—";
        if (g.original==0) return (prediction?g.residual:g.processed)>0?"新增":"—";
        return change(g.gain(prediction));
    }

    private String change(double v) {
        return Math.abs(v)<0.005?"≈0":fmt("%+.2f",v);
    }

    private void line(String a,String b,String c,String d,int color,boolean heading) {
        LinearLayout row=box(findings,true,heading?10:6);
        flex(label(row,a,13,color,true,0));
        for (String value:new String[]{b,c,d}) {
            TextView t=flex(label(row,value,13,heading?SUB:value.startsWith("-")?COLORS[4]:INK,false,0));
            t.setGravity(Gravity.END);
        }
    }

    private void render(Experiment.Snapshot s,boolean simulated) {
        if (!simulated) source.setText("手机内置麦克风  ·  48 kHz");
        clock.setText(fmt("%.1f s",s.time));
        chart.update(s.frame.bands);
        peak.setText(s.frame.peakHz==0?"— Hz":fmt("%.1f Hz",s.frame.peakHz));
        level.setText(fmt("%.1f dBFS",s.frame.rmsDb));
        for (int i=0;i<6;i++) {
            double v=s.gain[i];
            scores[i].setText(Double.isNaN(v)?"—":fmt("%+.1f dB",v));
            scores[i].setTextColor(v<0?0xffae411f:TEAL);
        }
        summary.setText(s.time<1?"正在分析稳定性…":s.coverage==0?"暂无可预测的稳定主音，已跳过抵消。":
                fmt("150 ms 预测参与率 %.0f%%  ·  仅波形模拟",100*s.coverage));
    }

    private static String fmt(String f,double value) { return String.format(Locale.CHINA,f,value); }

    private void controls() {
        boolean idle=experiment==null && probe==null;
        record.setText(experiment==null?"采集 10 秒":"停止");
        measure.setText(probe==null?"准备测量":"停止测量");
        enable(record,probe==null);
        enable(measure,experiment==null);
        enable(demo,idle);
        if (idle) getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private void enable(View v,boolean enabled) {
        v.setEnabled(enabled); v.setAlpha(enabled?1f:0.45f);
    }
    private void stop() {
        if (experiment!=null) {
            experiment.stopped=true;
            experiment=null;
            source.setText("已停止  ·  "+source.getText());
        }
        if (probe!=null) {
            probe.cancel(); probe=null;
            feedback.setText("测量已停止");
        }
        controls();
    }

    protected void onResume() {
        super.onResume();
        audio.registerAudioDeviceCallback(devices,null);
        routes();
    }
    protected void onPause() {
        stop();
        audio.unregisterAudioDeviceCallback(devices);
        super.onPause();
    }
    protected void onStop() {
        pending=0;
        super.onStop();
    }
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
