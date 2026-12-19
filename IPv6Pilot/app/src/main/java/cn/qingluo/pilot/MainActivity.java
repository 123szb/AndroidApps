package cn.qingluo.pilot;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.*;
import android.widget.*;

import java.time.LocalDate;

public final class MainActivity extends Ui {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private TextView badge,percent,ipv4,ipv6,total,description,selection,limit,advanced,actionLabel,hint;
    private LinearLayout action,bar;
    private View fill,empty;
    private final LinearLayout[] modes=new LinearLayout[2];
    private final TextView[] modeText=new TextView[2];
    private final Icon[] modeIcon=new Icon[2];
    private Icon power;
    private boolean starting;
    private final Runnable refresh=new Runnable(){
        @Override public void run(){render();handler.postDelayed(this,1000);}
    };
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs=Prefs.of(this);
        boolean small=getResources().getConfiguration().screenHeightDp<745;
        LinearLayout content=box(true);
        content.setPadding(dp(19),dp(12),dp(19),dp(8));
        put(page,scroll(content),-1,0,1);

        LinearLayout head=put(content,box(false),-1,44,0);
        ImageView mark=put(head,new ImageView(this),35,35,0);
        mark.setImageResource(R.drawable.ic_launcher);
        gap(head,10);
        put(head,text("青络",23,INK,true),0,-2,1);
        cn.androidapps.update.Updates.add(this,head,GREEN);
        LinearLayout wifi=put(head,box(false),-2,-2,0);
        pad(wifi,11,7);wifi.setBackground(shape(MINT,24));
        put(wifi,new Icon(this,"wifi",GREEN),18,18,0);
        gap(wifi,6);
        badge=put(wifi,text("",12,GREEN,true),-2,-2,0);

        gap(content,small?12:20);
        dashboard(content,small);
        gap(content,small?18:25);
        line(content,"连接策略",17,INK,true);
        gap(content,11);
        LinearLayout row=put(content,box(false),-1,-2,0);
        row.setBackground(shape(0xffe2eaed,17));pad(row,4,4);
        for(int i=0;i<2;i++){
            int index=i;
            LinearLayout mode=put(row,box(false),0,-2,1);
            modes[i]=mode;mode.setGravity(Gravity.CENTER);mode.setMinimumHeight(dp(46));
            modeIcon[i]=put(mode,new Icon(this,i==0?"fast":"lock",GREEN),21,21,0);
            gap(mode,5);
            modeText[i]=put(mode,text(i==0?"IPv6 优先":"仅 IPv6",15,GREEN,true),-2,-2,0);
            tap(mode,v->{
                if(!editable())return;
                prefs.edit().putBoolean("only",index==1).apply();render();
            });
        }
        gap(content,9);
        description=line(content,"",13,SUB,false);description.setLineSpacing(dp(2),1);
        gap(content,small?14:21);
        LinearLayout panel=put(content,box(true),-1,-2,0);
        panel.setBackground(shape(PAPER,21));
        selection=item(panel,"grid","应用管理",GREEN,MINT,small,v->{if(editable())apps();});
        divider(panel,64);
        limit=item(panel,"limit","每日 IPv4 上限",ORANGE,0xffffeee2,small,v->{if(editable())quota();});
        divider(panel,64);
        advanced=item(panel,"tune","网络设置",0xff486baf,0xffe9eefb,small,v->options());

        LinearLayout foot=put(page,box(true),-1,-2,0);pad(foot,19,9);
        action=put(foot,box(false),-1,-2,0);action.setMinimumHeight(dp(57));action.setGravity(Gravity.CENTER);
        tap(action,v->toggle());
        power=put(action,new Icon(this,"power",PAPER),22,22,0);
        gap(action,10);
        actionLabel=put(action,text("",18,PAPER,true),-2,-2,0);
        gap(foot,9);
        hint=line(foot,"",12,SUB,false);hint.setGravity(Gravity.CENTER);
    }

    private void dashboard(LinearLayout l,boolean small){
        FrameLayout card=put(l,new FrameLayout(this),-1,-2,0);
        card.setBackground(shape(GREEN,24));card.setClipToOutline(true);
        card.addView(new Sky(this),new FrameLayout.LayoutParams(-1,-1));
        LinearLayout info=box(true);pad(info,21,small?17:21);
        card.addView(info,new FrameLayout.LayoutParams(-1,-2));
        line(info,"今日 IPv6 占比",14,0xffd0f4e9,true);
        gap(info,5);
        percent=line(info,"",40,PAPER,true);
        gap(info,small?15:23);
        bar=put(info,box(false),-1,6,0);
        bar.setBackground(shape(0x33ffffff,4));bar.setClipToOutline(true);
        fill=put(bar,new View(this),0,-1,1);fill.setBackgroundColor(0xff65f0c6);
        empty=put(bar,new View(this),0,-1,1);empty.setBackgroundColor(0xffffc071);
        gap(info,15);
        LinearLayout stats=put(info,box(false),-1,-2,0);
        ipv6=metric(stats,"IPv6",0xff65f0c6);
        ipv4=metric(stats,"IPv4",0xffffc071);
        total=metric(stats,"合计",0xffd0f4e9);
        tap(card,v->startActivity(new Intent(this,UsageActivity.class)));
        card.setContentDescription("查看各应用的 IPv6、IPv4 用量及每日汇总");
        LinearLayout link=box(false);pad(link,9,5);
        link.setBackground(shape(0x251fffff,14));
        put(link,new Icon(this,"chart",0xffd1fdf3),16,16,0);
        gap(link,4);put(link,text("流量明细",11,0xffdcfff6,false),-2,-2,0);
        FrameLayout.LayoutParams pos=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.END);
        pos.topMargin=dp(13);pos.rightMargin=dp(14);card.addView(link,pos);
    }
    private TextView metric(LinearLayout row,String name,int color){
        LinearLayout metric=put(row,box(true),0,-2,1);
        LinearLayout first=put(metric,box(false),-1,-2,0);
        put(first,new View(this),8,8,0).setBackground(shape(color,4));gap(first,6);
        put(first,text(name,12,0xffdaf1ed,false),-2,-2,0);
        gap(metric,4);
        TextView value=line(metric,"",17,PAPER,true);
        value.setMaxLines(1);
        value.setAutoSizeTextTypeUniformWithConfiguration(11,17,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        return value;
    }

    private TextView item(LinearLayout parent,String symbol,String title,int fg,int bg,boolean small,View.OnClickListener click) {
        LinearLayout l=put(parent,box(false),-1,-2,0);pad(l,14,small?10:13);
        Icon icon=put(l,new Icon(this,symbol,fg),36,36,0);
        pad(icon,7,7);icon.setBackground(shape(bg,12));
        gap(l,11);put(l,text(title,15,INK,true),0,-2,1);
        TextView sub=put(l,text("",13,SUB,false),-2,-2,0);
        gap(l,5);put(l,new Icon(this,"right",0xff81969e),16,16,0);
        tap(l,click);
        return sub;
    }

    private boolean editable(){
        if(!PilotService.enabled && !starting)return true;
        Toast.makeText(this,"请先停止，再修改管理规则",Toast.LENGTH_SHORT).show();
        return false;
    }
    private void apps() {startActivity(new Intent(this,AppsActivity.class));}

    private void render(){
        LocalDate today=LocalDate.now();
        boolean active=PilotService.enabled, connected=PilotService.connected, only=prefs.getBoolean("only",false);
        android.net.Network network=Prefs.wifi(this);
        boolean wifi=network!=null;
        badge.setText(active?(connected?"运行中":"等待 Wi-Fi"):(wifi?"Wi-Fi 已连接":"未连接 Wi-Fi"));
        long b6=Prefs.used(prefs,today,6),b4=Prefs.used(prefs,today,4);
        float rate=b4+b6==0?0:b6/(float)(b4+b6);
        percent.setText(b4+b6==0?"— %":Prefs.percentage(b6,b4));
        ipv6.setText(Prefs.bytes(b6));ipv4.setText(Prefs.bytes(b4));total.setText(Prefs.bytes(b6+b4));
        if(b4+b6==0){fill.setVisibility(View.INVISIBLE);empty.setVisibility(View.INVISIBLE);}
        else{
            fill.setVisibility(View.VISIBLE);empty.setVisibility(View.VISIBLE);
            ((LinearLayout.LayoutParams)fill.getLayoutParams()).weight=rate;
            ((LinearLayout.LayoutParams)empty.getLayoutParams()).weight=1-rate;
            bar.requestLayout();
        }
        for(int i=0;i<2;i++){
            boolean on=only==(i==1);
            if(modes[i].isSelected()!=on || modes[i].getBackground()==null){
                modes[i].setSelected(on);
                modes[i].setBackground(shape(on?PAPER:Color.TRANSPARENT,13));
                modeText[i].setTextColor(on?GREEN:SUB);
                modeIcon[i].tint=on?GREEN:SUB;modeIcon[i].invalidate();
            }
        }
        description.setText(only?"阻止所选应用的 IPv4 连接，部分内容可能无法加载。":
                prefs.getBoolean("smart",true)?"双栈网站优先尝试 IPv6，必要时使用 IPv4。":"使用原始 DNS 结果，由应用自行选择连接。");
        int count=Prefs.apps(prefs).size();
        selection.setText(count==0?"选择应用":count+" 个应用");
        selection.setTextColor(count==0?GREEN:SUB);
        long mb=prefs.getLong("mb",0);
        limit.setText(mb==0?"不限制":mb+" MB");
        advanced.setText(prefs.getBoolean("smart",true)?"智能解析":"系统解析");
        action.setBackground(shape(active?0xffba483a:GREEN,18));
        actionLabel.setText(active?"停止运行":starting?"正在启动…":"开启青络");
        String msg="仅管理所选应用的 Wi-Fi 流量";
        if(active)msg=connected?"本地 VPN 运行中 · 点击用量卡查看统计":"等待 Wi-Fi，当前使用系统网络";
        if(wifi && !Prefs.hasIPv6(this,network))msg="当前 Wi-Fi 没有 IPv6 路由，仅 IPv6 模式可能无法联网";
        if(mb>0 && b4>=mb*1048576)msg="今日 IPv4 额度已用完";
        if(!active && PilotService.lastError!=null) msg=PilotService.lastError;
        hint.setText(msg);
    }

    private void toggle(){
        if(PilotService.enabled){
            startService(new Intent(this,PilotService.class).setAction(PilotService.STOP));return;
        }
        if(starting)return;
        if(Prefs.apps(prefs).isEmpty()){
            Toast.makeText(this,"先选择需要管理的应用",Toast.LENGTH_SHORT).show();apps();return;
        }
        if(Prefs.wifi(this)==null && !prefs.getBoolean("resume",false)){
            Toast.makeText(this,"请先连接 Wi-Fi，或在网络设置中开启等待功能",Toast.LENGTH_LONG).show();return;
        }
        if(!prefs.getBoolean("intro",false)){
            Sheet d=new Sheet("开启本地 VPN");
            d.note("青络只管理你选择的应用。它在本机转发 TCP 和 UDP 数据、处理域名查询，按应用保存最近 7 天的 IPv6 和 IPv4 用量。");
            d.note("不会解密 HTTPS、保存访问记录或把数据交给第三方代理。启动会替换当前 VPN，包括 PCAPdroid。");
            d.note("应用内统计与校园网计费可能不同。请在学校的网络自助服务中核对用量。");
            d.action("继续，前往系统授权",v->{d.dismiss();requestVpn();});
            d.show();
        }else requestVpn();
    }

    private void requestVpn(){
        Intent prepare=VpnService.prepare(this);
        if(prepare==null)afterConsent();
        else startActivityForResult(prepare,61);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==61 && result==Activity.RESULT_OK)afterConsent();
    }
    private void afterConsent(){
        prefs.edit().putBoolean("intro",true).apply();
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED
                && !prefs.getBoolean("asked",false)){
            prefs.edit().putBoolean("asked",true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},62);
        }else runService();
    }
    @Override public void onRequestPermissionsResult(int request,String[] p,int[] grants){
        super.onRequestPermissionsResult(request,p,grants);
        if(request==62)runService();
    }
    private void runService(){
        starting=true;
        startForegroundService(new Intent(this,PilotService.class));
        handler.postDelayed(()->{starting=false;render();},700);
    }
    @Override protected void onResume(){super.onResume();refresh.run();}
    @Override protected void onPause(){handler.removeCallbacks(refresh);super.onPause();}
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);super.onDestroy();}

    private void quota(){
        Sheet d=new Sheet("每日 IPv4 上限");
        d.note("按所选应用经青络转发的 IPv4 上传和下载量合计。达到上限会阻止 IPv4 数据，IPv6 仍可使用。每天零点重置。");
        EditText field=put(d.body,new EditText(this),-1,-2,0);
        field.setHint("输入 MB，0 表示不限制");field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
        field.setSingleLine(true);
        long mb=prefs.getLong("mb",0);
        if(mb>0)field.setText(String.valueOf(mb));
        gap(d.body,12);
        LinearLayout shortcuts=put(d.body,box(false),-1,-2,0);
        for(int value:new int[]{100,500,0}){
            if(shortcuts.getChildCount()>0)gap(shortcuts,7);
            TextView b=button(value==0?"不限":value+" MB",MINT,GREEN,v->field.setText(String.valueOf(value)));
            b.setTextSize(14);pad(b,1,5);put(shortcuts,b,0,-2,1);
        }
        gap(d.body,15);
        d.note("按 1 MB = 1,048,576 字节计算。不含协议头、重传、系统解析和未管理的应用，无法保证学校账单不超额。");
        d.action("保存上限",v->{
            String s=field.getText().toString();
            try{prefs.edit().putLong("mb",s.isEmpty()?0:Long.parseLong(s)).apply();}
            catch(NumberFormatException ex){field.setError("请输入整数");return;}
            d.dismiss();render();
        });
        d.show();
    }

    private void options(){
        Sheet d=new Sheet("网络设置");
        Switch smart=toggleRow(d,"智能解析","通过当前 Wi-Fi 查询域名。双栈网站可用两条线路时，优先尝试 IPv6。关闭后，优先模式按应用原有地址转发。","smart",true);
        Switch resume=toggleRow(d,"等待 Wi-Fi 自动恢复","本次运行期间，如果离开 Wi-Fi，暂时恢复系统联网，可能使用移动数据。重新连接 Wi-Fi 后自动启用。","resume",false);
        d.note("开启青络时只使用本机转发，不需要远程代理。应用自带的加密 DNS、固定地址可能无法优化。共用系统身份的应用会共用规则。");
        TextView credits=d.note("青络 1.1  ·  开源组件许可  ›");
        credits.setTextColor(GREEN);
        tap(credits,v->{
            try(java.io.InputStream stream=getAssets().open("NOTICE.txt");
                java.io.BufferedReader reader=new java.io.BufferedReader(new java.io.InputStreamReader(stream))){
                Sheet licenses=new Sheet("开源组件许可");
                licenses.note(reader.lines().collect(java.util.stream.Collectors.joining("\n")));
                licenses.show();
            }catch(java.io.IOException ex){ Toast.makeText(this,"无法打开许可文件",Toast.LENGTH_SHORT).show(); }
        });
        if(PilotService.enabled)d.note("运行期间只能查看，请先停止再修改。");
        else d.action("保存设置",v->{prefs.edit().putBoolean("smart",smart.isChecked()).putBoolean("resume",resume.isChecked()).apply();d.dismiss();render();});
        d.show();
    }
    private Switch toggleRow(Sheet d,String name,String note,String key,boolean initial){
        Switch s=put(d.body,new Switch(this),-1,52,0);
        s.setText(name);s.setTextSize(16);s.setTextColor(INK);s.setChecked(prefs.getBoolean(key,initial));
        s.setEnabled(!PilotService.enabled);d.note(note);return s;
    }
}
