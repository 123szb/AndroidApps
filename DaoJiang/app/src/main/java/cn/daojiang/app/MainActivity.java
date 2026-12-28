package cn.daojiang.app;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

public final class MainActivity extends Activity {
    private static final int TEAL=0xff006859,INK=0xff152f32,MUTED=0xff4c676a;
    private final Handler h=new Handler(Looper.getMainLooper());
    private Plan plan;
    private LinearLayout page,items;
    private TextView state,info,choice,access,timer,run,preview,units,buildings;
    private boolean troops;
    private int dp(int v){return Math.round(getResources().getDisplayMetrics().density*v);}
    private GradientDrawable shape(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setCornerRadius(dp(radius));d.setColor(color);return d;
    }
    private LinearLayout box(LinearLayout parent,boolean vertical){
        LinearLayout b=new LinearLayout(this);b.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);parent.addView(b,new LinearLayout.LayoutParams(-1,-2));return b;
    }
    private TextView text(LinearLayout parent,String value,int sp,int color,boolean bold){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(sp);t.setTextColor(color);
        t.setLineSpacing(dp(2),1);t.setGravity(Gravity.CENTER_VERTICAL);
        if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);
        parent.addView(t);return t;
    }
    private TextView button(LinearLayout p,String value,Runnable click){
        TextView t=text(p,value,15,TEAL,true);t.setGravity(Gravity.CENTER);
        t.setPadding(dp(8),dp(4),dp(8),dp(4));t.setMinHeight(dp(46));
        t.setOnClickListener(v->click.run());return t;
    }
    private void expand(View t){t.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));}
    private void gap(LinearLayout p,int height){p.addView(new Space(this),new LinearLayout.LayoutParams(-1,dp(height)));}
    private void explain(String title,String msg,Runnable action){
        new AlertDialog.Builder(this).setTitle(title).setMessage(msg).setNegativeButton("取消",null)
                .setPositiveButton("继续",(d,w)->action.run()).show();
    }
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        plan=new Plan(this);
        boolean wide=getResources().getConfiguration().screenWidthDp>=840
                &&getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        ScrollView scroll=new ScrollView(this);
        scroll.setFitsSystemWindows(!wide);
        page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(18),dp(14),dp(18),dp(26));scroll.addView(page);
        LinearLayout top=box(page,false);
        expand(text(top,"岛匠",29,INK,true));
        cn.androidapps.update.Updates.add(this,top,TEAL);
        gap(page,12);
        LinearLayout card=box(page,true);card.setBackground(shape(0xff064e47,19));
        card.setPadding(dp(18),dp(14),dp(18),dp(14));
        choice=text(card,"",13,0xffadedd7,true);gap(card,6);
        state=text(card,"",21,Color.WHITE,true);gap(card,5);
        info=text(card,"",14,0xffe5f6ef,false);gap(card,14);
        LinearLayout actions=box(card,false);
        run=button(actions,"开始运行",()->begin(false));expand(run);run.setBackground(shape(0xffc3f39d,12));
        preview=button(actions,"预演一次",()->begin(true));expand(preview);preview.setTextColor(Color.WHITE);
        LinearLayout perms=box(page,false);
        access=button(perms,"无障碍",this::permission);expand(access);
        timer=button(perms,"计时",this::alarms);expand(timer);
        expand(button(perms,"黑屏待机",this::standby));
        text(page,"只收主岛陆地产出，不动海上资源船。不点立刻完成、加速或补资源。",13,MUTED,false);
        gap(page,16);
        View content=scroll;
        LinearLayout list=page;
        if(wide){
            // Keep the stop and countdown controls visible while choosing targets.
            LinearLayout columns=new LinearLayout(this);columns.setFitsSystemWindows(true);
            columns.addView(scroll,new LinearLayout.LayoutParams(0,-1,43));
            ScrollView right=new ScrollView(this);
            columns.addView(right,new LinearLayout.LayoutParams(0,-1,57));
            list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);
            list.setPadding(dp(6),dp(20),dp(18),dp(24));right.addView(list);
            content=columns;
        }
        LinearLayout tabs=box(list,false);tabs.setBackground(shape(0xffdfe9e6,13));tabs.setPadding(dp(4),dp(4),dp(4),dp(4));
        buildings=button(tabs,"岛上建筑",()->{troops=false;populate();});expand(buildings);
        units=button(tabs,"原型部队",()->{troops=true;populate();});expand(units);
        items=box(list,true);
        gap(page,12);
        if(wide)text(page,"画面识别\n自动查找助手、建筑列表和普通升级按钮。请让游戏横屏全屏显示，操作时不要同时触摸游戏。",13,MUTED,false);
        gap(page,12);
        text(page,"岛匠 1.0.4  ·  海岛奇兵腾讯国服 74.3.1\n仅在本机临时识别画面。自动操作可能受到游戏处罚。",12,MUTED,false);
        setContentView(content);populate();
    }
    private void populate(){
        items.removeAllViews();
        buildings.setBackground(shape(!troops?Color.WHITE:0x00000000,10));
        units.setBackground(shape(troops?Color.WHITE:0x00000000,10));
        gap(items,12);
        text(items,troops?"按工厂升级页排列。勾选后使用蓝色零件，超级烈焰战车优先。":"优先检查前四项，再按低等级优先。显示上次读到的可升级等级，未识别的项目保留待查。",13,MUTED,false);
        if(troops){
            heading("优先研究");row(Plan.TROOPS[12]);
            for(int i=0;i<15;i++){if(i%4==0)heading("第 "+(i/4+1)+" 排");if(i!=12)row(Plan.TROOPS[i]);}
        }else for(String[] g:Plan.GROUPS){
            heading(g[0]);for(int i=1;i<g.length;i++)row(g[i]);
        }
    }
    private void heading(String name){
        gap(items,14);
        LinearLayout line=box(items,false);
        expand(text(line,name,17,INK,true));text(line,"目标上限",13,MUTED,false);gap(items,7);
    }
    private void row(String name){
        LinearLayout row=box(items,false);row.setBackground(shape(Color.WHITE,12));row.setPadding(dp(3),dp(5),dp(4),dp(5));
        CheckBox check=new CheckBox(this);check.setContentDescription("选择"+name);row.addView(check);
        check.setChecked(plan.enabled(name));
        LinearLayout label=box(row,true);expand(label);
        text(label,name,15,INK,true);
        int cur=plan.p.getInt("at."+name,0);
        TextView level=text(label,cur==0?"待检查":"最近 "+cur+" 级",12,MUTED,false);
        label.setOnClickListener(v->check.toggle());
        check.setOnCheckedChangeListener((v,on)->{plan.p.edit().putBoolean("on."+name,on).apply();refresh();});
        TextView minus=button(row,"−",()->{});minus.setTextSize(23);minus.setMinWidth(dp(38));
        TextView limit=text(row,"",16,TEAL,true);limit.setGravity(Gravity.CENTER);limit.setMinWidth(dp(48));
        TextView plus=button(row,"＋",()->{});plus.setMinWidth(dp(38));plus.setTextSize(20);
        minus.setContentDescription("降低"+name+"上限");plus.setContentDescription("提高"+name+"上限");
        Runnable update=()->{
            int n=plan.limit(name);limit.setText(n+"级");
            minus.setAlpha(n<=1?.25f:1);plus.setAlpha(n>=30?.25f:1);
            if(cur>0)level.setText("最近 "+cur+" 级"+(cur>=n?" · 达标":""));
        };
        minus.setOnClickListener(v->{plan.p.edit().putInt("to."+name,Math.max(1,plan.limit(name)-1)).apply();update.run();});
        plus.setOnClickListener(v->{plan.p.edit().putInt("to."+name,Math.min(30,plan.limit(name)+1)).apply();update.run();});
        update.run();gap(items,4);
    }
    private void refresh(){
        IslandService s=IslandService.instance;
        boolean active=s!=null&&s.running;
        choice.setText("腾讯国服    /    已选 "+plan.selected()+" 项");
        state.setText(active?s.status():"已停止");
        String last=plan.p.getString("last","勾选要升级的项目，调节目标上限。可先预演，只查看不消耗。");
        for(String k:new String[]{"build","lab"}){
            long left=(plan.p.getLong(k,0)-System.currentTimeMillis())/1000;
            if(left>0)last+="\n"+("lab".equals(k)?"研究":"建筑")+"预计剩余 "+Rules.duration(left);
        }
        info.setText(last);run.setText(active?"立即停止":"开始运行");
        preview.setEnabled(!active);preview.setAlpha(active?.45f:1);
        access.setText(s==null?"开启无障碍":"无障碍已开");
        timer.setText(Bell.precise(this)?"精确计时":"计时授权");
    }
    private final Runnable clock=new Runnable(){public void run(){refresh();h.postDelayed(this,1000);}};
    @Override public void onResume(){super.onResume();populate();clock.run();}
    @Override public void onPause(){h.removeCallbacks(clock);super.onPause();}
    private void begin(boolean dry){
        IslandService s=IslandService.instance;
        if(s==null){permission();return;}
        if(s.running){s.stop("已手动停止");refresh();return;}
        if(plan.selected()==0){Toast.makeText(this,"请先选择建筑或兵种",Toast.LENGTH_SHORT).show();return;}
        if(dry){launch(Rules.PREVIEW);return;}
        StringBuilder names=new StringBuilder();
        for(String name:Plan.KNOWN)if(plan.enabled(name))names.append(name).append(" ≤ ").append(plan.limit(name)).append(" 级\n");
        new AlertDialog.Builder(this).setTitle("确认自动操作").setMessage(names+
                "\n将使用普通资源和所选兵种的零件。到点会切换应用，需身份验证时等待解锁。悬浮条可随时停止。\n\n腾讯限制未经授权的自动操作，可能封号。")
                .setNegativeButton("取消",null).setNeutralButton("只运行一轮",(d,w)->launch(Rules.ONCE))
                .setPositiveButton("连续运行",(d,w)->launch(Rules.LOOP)).show();
    }
    private void launch(int mode){
        IslandService s=IslandService.instance;
        if(s!=null&&!s.running){moveTaskToBack(true);s.start(mode);}
    }
    private void alarms(){
        if(Bell.precise(this)){Toast.makeText(this,"已开启精确计时",Toast.LENGTH_SHORT).show();return;}
        if(Build.VERSION.SDK_INT>=31){
            try{startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())));}
            catch(RuntimeException e){Toast.makeText(this,"请在特殊应用权限中允许闹钟和提醒",Toast.LENGTH_LONG).show();}
        }else Toast.makeText(this,"计时已开启，系统休眠可能延迟唤醒",Toast.LENGTH_LONG).show();
    }
    private void standby(){
        explain("黑屏待机不会锁屏","屏幕保持开启并显示黑色，亮度降至最低。任何人均可操作手机。双击屏幕退出，按电源键正常锁屏。请先启动连续运行。",()->startActivity(new Intent(this,Standby.class)));
    }
    private void permission(){
        explain("允许岛匠识别和点击","在已下载的应用中选择「岛匠 · 建筑升级」，打开主开关。运行时读取游戏画面，识别前台应用以便返回。截屏只在内存中处理。",()->{
            String key=new ComponentName(this,IslandService.class).flattenToString();
            Intent detail=new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS").putExtra(Intent.EXTRA_COMPONENT_NAME,key);
            ResolveInfo r=getPackageManager().resolveActivity(detail,PackageManager.MATCH_SYSTEM_ONLY);
            if(r!=null&&r.activityInfo.exported)try{startActivity(detail);return;}catch(RuntimeException ignored){}
            if("NX809J".equalsIgnoreCase(Build.DEVICE))key="app_data_usage_"+key;
            String arg=":settings:fragment_args_key";Bundle args=new Bundle();args.putString(arg,key);
            try{startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).putExtra(arg,key).putExtra(":settings:show_fragment_args",args));}
            catch(RuntimeException e){Toast.makeText(this,"请手动打开无障碍设置",Toast.LENGTH_LONG).show();}
        });
    }
}
