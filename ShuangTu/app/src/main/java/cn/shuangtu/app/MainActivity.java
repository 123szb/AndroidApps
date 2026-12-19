package cn.shuangtu.app;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.VpnService;
import android.os.*;
import android.view.*;
import android.widget.*;
import static cn.shuangtu.app.PilotService.*;

public class MainActivity extends Ui {
    private SharedPreferences p;
    private boolean video,dual,force,wasRunning;
    private int mb;
    private TextView title,state,wifi,cell,game,movie,desc,apps,cap,start,hint,subtitle,priority;
    private LinearLayout appRow,capRow,dualRow,priorityRow;
    private Switch toggle;
    private final Handler h=new Handler(Looper.getMainLooper());
    private final Runnable refresh=new Runnable(){public void run(){render();h.postDelayed(this,1000);}};
    private static final int LIME=0xff99f4cd, DIM=0xffbbd8d9;

    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        p=Prefs.of(this);
        video=p.getBoolean("video",false);
        dual=running?PilotService.dual:saved!=null&&saved.getBoolean("dual");
        force=running?manual:saved!=null&&saved.getBoolean("force");
        mb=p.getInt("mb",100);
        LinearLayout body=box(true);
        put(page,scroll(body),-1,0,1);pad(body,18,10);
        LinearLayout top=put(body,box(false),-1,52,0);
        ImageView logo=put(top,new ImageView(this),32,32,0);
        logo.setImageResource(R.drawable.ic_launcher);gap(top,10);
        put(top,text("双途",23,INK,true),0,-2,1);
        cn.androidapps.update.Updates.add(this,top,GREEN);
        TextView help=put(top,text("使用说明",14,GREEN,true),-2,44,0);
        help.setGravity(Gravity.CENTER);tap(help,v->help());
        gap(body,12);
        LinearLayout hero=put(body,box(true),-1,-2,0);pad(hero,20,20);
        GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff102c36,0xff11504d});
        bg.setCornerRadius(dp(26));hero.setBackground(bg);
        LinearLayout head=put(hero,box(false),-1,-2,0);
        LinearLayout left=put(head,box(true),0,-2,1);
        state=line(left,"",13,LIME,true);gap(left,7);
        title=line(left,"",24,PAPER,true);
        put(head,new Waves(),77,58,0);
        gap(hero,19);
        put(hero,new View(this),-1,1,0).setBackgroundColor(0x29ffffff);
        gap(hero,16);
        LinearLayout columns=put(hero,box(false),-1,-2,0);
        wifi=metric(columns,"Wi-Fi",LIME);cell=metric(columns,"移动数据",0xffffcf92);
        gap(hero,13);subtitle=line(hero,"",12,DIM,false);
        gap(body,22);
        line(body,"加速模式",17,INK,true);gap(body,11);
        LinearLayout modes=put(body,box(false),-1,-2,0);
        game=put(modes,button("游戏模式",GREEN,PAPER,v->mode(false)),0,-2,1);
        gap(modes,10);
        movie=put(modes,button("视频模式",PAPER,INK,v->mode(true)),0,-2,1);
        gap(body,9);desc=line(body,"",13,SUB,false);desc.setLineSpacing(dp(2),1);
        gap(body,18);
        LinearLayout card=put(body,box(true),-1,-2,0);card.setBackground(shape(PAPER,21));pad(card,16,4);
        appRow=row(card,"grid","加速应用");
        apps=put(appRow,text("",14,GREEN,true),-2,-2,0);
        arrow(appRow);tap(appRow,v->select());
        divider(card,36);
        dualRow=row(card,"chart","移动数据辅助");
        toggle=put(dualRow,new Switch(this),-2,44,0);toggle.setClickable(false);toggle.setFocusable(false);
        tap(dualRow,v->{dual=!dual;force=false;render();});
        priorityRow=row(card,"tune","新连接选路");
        priority=put(priorityRow,text("",14,GREEN,true),-2,-2,0);arrow(priorityRow);
        tap(priorityRow,v->{
            Sheet s=new Sheet("新连接选路");
            s.note("自动模式根据探测结果选路。移动优先适合校园网拥堵时开局，可能大量消耗手机流量。局域网和系统 DNS 仍走 Wi-Fi。");
            s.action("自动选择",a->{force=false;s.dismiss();render();});
            s.action("移动优先",a->{force=true;s.dismiss();render();});
            s.show();
        });
        capRow=row(card,"limit","本次流量上限");
        cap=put(capRow,text("",14,GREEN,true),-2,-2,0);arrow(capRow);
        tap(capRow,v->limits());
        gap(body,12);hint=line(body,"",13,SUB,false);hint.setLineSpacing(dp(2),1);
        LinearLayout foot=put(page,box(true),-1,-2,0);pad(foot,18,13);
        start=put(foot,button("",GREEN,PAPER,v->action()),-1,-2,0);
        render();
    }
    private class Waves extends View{
        final Path line=new Path();
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        Waves(){super(MainActivity.this);}
        protected void onDraw(Canvas c){
            c.scale(getWidth()/100f,getHeight()/70f);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);
            for(int i=0;i<10;i++){
                line.reset();line.moveTo(5,26+i*4);
                line.cubicTo(39,26+i*4,47,3+i*6,94,3+i*6);
                paint.setStrokeWidth(i==0||i==9?4:1.6f);
                paint.setColor(i==0?LIME:i==9?0xffffce90:0x5588edce);
                c.drawPath(line,paint);
            }
        }
    }
    private TextView metric(LinearLayout l,String name,int color){
        LinearLayout x=put(l,box(true),0,-2,1);line(x,"●  "+name,13,color,true);gap(x,6);
        return line(x,"",20,PAPER,true);
    }
    private LinearLayout row(LinearLayout l,String icon,String name){
        LinearLayout r=put(l,box(false),-1,58,0);
        put(r,new Icon(this,icon,GREEN),23,23,0);gap(r,12);
        put(r,text(name,15,INK,true),0,-2,1);return r;
    }
    private void arrow(LinearLayout row){gap(row,5);put(row,new Icon(this,"right",SUB),18,18,0);}
    private void mode(boolean v){video=v;p.edit().putBoolean("video",v).apply();render();}
    private void select(){startActivity(new Intent(this,AppsActivity.class));}
    private String ms(int n){return n<0?"无响应":n==0?"探测中":n+" ms";}
    private void render(){
        boolean on=running;
        if(wasRunning&&!on){dual=false;force=false;}
        wasRunning=on;
        int count=Prefs.apps(p).size();
        boolean ready=Prefs.wifi(this)!=null;
        state.setText(on?"●  正在转发   /   "+(video?"视频":"游戏"):ready?"●  Wi-Fi 已连接":"○  等待 Wi-Fi");
        title.setText(on?(preferred?"移动数据优先":available?"双网 · Wi-Fi 优先":"Wi-Fi 转发中"):!ready?"请连接 Wi-Fi":count==0?"先选择应用":"准备就绪");
        wifi.setText(on?ms(wifiMs):"—");
        cell.setText(!dual?"未开启":!on?"待启动":capped?"已达上限":available?ms(cellMs):"不可用");
        subtitle.setText(on||wifiBytes+cellBytes>0?(on?"本次":"上次")+"转发    Wi-Fi  "+Prefs.bytes(wifiBytes)+"   /   移动  "+Prefs.bytes(cellBytes):"启动后显示线路探测延迟与转发用量");
        game.setBackground(shape(!video?GREEN:PAPER,16));game.setTextColor(!video?PAPER:INK);
        movie.setBackground(shape(video?GREEN:PAPER,16));movie.setTextColor(video?PAPER:INK);
        desc.setText(!dual?"仅通过 Wi-Fi 转发并监测延迟。开启移动数据辅助后可为新连接选路。":
            force?"优先通过移动网络建立新连接。局域网和系统 DNS 仍走 Wi-Fi。":
            video?"新 TCP 连接等待 180 毫秒仍未接通时，同时尝试另一条线路，使用先连通的一条。":
            "连续两次测得 Wi-Fi 明显较慢时，新连接优先走移动网络。已有对局不主动换线。");
        apps.setText(count==0?"选择应用":count+" 个应用");
        priorityRow.setVisibility(dual?View.VISIBLE:View.GONE);priority.setText(force?"移动优先":"自动选择");
        toggle.setChecked(dual);capRow.setVisibility(dual?View.VISIBLE:View.GONE);cap.setText(getString(R.string.cap,mb));
        for(View v:new View[]{game,movie,appRow,dualRow,capRow,priorityRow})v.setEnabled(!on);
        hint.setText(!on&&error!=null?error:on&&capped?"达到上限，移动连接可能中断，新连接只走 Wi-Fi。":
            on&&dual&&!available?"暂未获得可用移动网络，仅走 Wi-Fi。请检查数据开关和系统双网设置。":
            on?"显示的是探测延迟，游戏内延迟以游戏为准。停止后可调整设置。":
            dual?"可能产生流量费。上限只计转发数据，探测、握手及重传等额外流量另计。":"只管理选中的应用。Wi-Fi 断开时停止，之后由系统决定是否使用流量。");
        start.setText(on?"停止加速":count==0?"选择加速应用":"开始加速");
        start.setBackground(shape(on?INK:GREEN,17));
    }
    private void limits(){
        Sheet s=new Sheet("本次移动数据上限");
        s.note("达到上限后停止移动转发，部分连接需要重连。每次启动重新计数。");
        for(int n:new int[]{20,100,300,500,1024})s.action(n+" MB",v->{mb=n;p.edit().putInt("mb",n).apply();s.dismiss();render();});
        s.show();
    }
    private void help(){
        Sheet s=new Sheet("双途使用说明");
        s.note("先登录校园网，选择应用，启动后再打开游戏或视频。双途与青络等 VPN 不能同时运行。");
        s.note("两种模式都只为新连接选路，不合并单条连接的带宽。视频模式额外尝试 TCP 双线连接。UDP 不重复发包，不能保证对局不断线。");
        s.note("游戏每 3 秒、视频每 6 秒探测一次 223.5.5.5 的 TCP 443 端口。探测值不代表游戏延迟或视频带宽。DNS 使用 Wi-Fi 系统解析。");
        s.note("流量只在本机转发，不解密内容。关闭辅助时不申请移动网络。停止或 Wi-Fi 断开后，应用恢复系统默认联网。");
        s.action("知道了",v->s.dismiss());s.show();
    }
    private void action(){
        if(running){startService(new Intent(this,PilotService.class).setAction(STOP));return;}
        if(Prefs.apps(p).isEmpty()){select();return;}
        if(Prefs.wifi(this)==null){Toast.makeText(this,"请先连接 Wi-Fi",Toast.LENGTH_SHORT).show();return;}
        Sheet s=new Sheet("开启本地 VPN");
        s.note("双途将接管所选应用的 TCP 和 UDP 流量，在手机上直接转发。请先停止青络或其他 VPN。");
        s.note(dual?(force?"移动优先，可能大量消耗流量。":"允许使用移动数据。")+"本次转发上限 "+mb+" MB。运营商计费可能更高，达到上限时可能断线。":"仅绑定 Wi-Fi。停止后恢复系统联网。");
        s.action("同意并继续",v->{s.dismiss();
            if(Build.VERSION.SDK_INT>=33&&!p.getBoolean("asked",false)){
                p.edit().putBoolean("asked",true).apply();requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},3);
            }else prepareVpn();
        });s.show();
    }
    @Override public void onRequestPermissionsResult(int r,String[] permissions,int[] results){
        super.onRequestPermissionsResult(r,permissions,results);if(r==3)prepareVpn();
    }
    private void prepareVpn(){
        Intent intent=VpnService.prepare(this);
        if(intent==null)launch();else startActivityForResult(intent,7);
    }
    @Override protected void onActivityResult(int r,int result,Intent data){
        super.onActivityResult(r,result,data);
        if(r==7&&result==RESULT_OK)launch();
    }
    private void launch(){
        startForegroundService(new Intent(this,PilotService.class).putExtra("video",video).putExtra("dual",dual).putExtra("manual",force).putExtra("mb",mb));
    }
    @Override protected void onSaveInstanceState(Bundle b){b.putBoolean("dual",dual);b.putBoolean("force",force);super.onSaveInstanceState(b);}
    @Override protected void onResume(){super.onResume();refresh.run();}
    @Override protected void onPause(){h.removeCallbacks(refresh);super.onPause();}
}
