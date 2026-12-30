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
import java.util.LinkedHashMap;
import java.util.Map;

public final class MainActivity extends Activity {
    private static final int TEAL=Edition.INTERNATIONAL?0xff195996:0xff006859,INK=0xff152f32,MUTED=0xff4c676a;
    private final Handler h=new Handler(Looper.getMainLooper());
    private final Map<String,TextView> orderBadges=new LinkedHashMap<>();
    private Runnable refreshBuilding;
    private Plan plan;
    private LinearLayout items,categories;
    private ScrollView itemScroll;
    private static final int BUILDINGS=0,PROTOTYPES=1,ARMORY=2;
    private final TextView[] sections=new TextView[3];
    private TextView state,info,choice,access,timer,run,preview,pause,checkNow;
    private boolean stackControls;
    private int section;
    private final int[] groups=new int[3];
    private static final String[] PREF={"buildingGroup","prototypeGroup","armoryGroup"};
    private static final String[][] LABELS={
        {"防御","生产","储存","进攻","基地"},
        {"第 1 排","第 2 排","第 3 排","第 4 排"},
        {"步兵","重装","特种","武器","支援","地雷"}
    };
    private boolean longLabels;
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
        android.content.res.Configuration config=getResources().getConfiguration();
        boolean wide=config.screenWidthDp>=540
                &&config.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int listWidth=wide?config.screenWidthDp*57/100:config.screenWidthDp;
        stackControls=listWidth<348||listWidth<348*config.fontScale;
        longLabels=listWidth>=590*config.fontScale;
        for(int i=0;i<groups.length;i++)
            groups[i]=Math.max(0,Math.min(LABELS[i].length-1,plan.p.getInt(PREF[i],0)));
        if(saved!=null)section=Math.max(BUILDINGS,Math.min(ARMORY,saved.getInt("section",saved.getBoolean("troops")?PROTOTYPES:BUILDINGS)));
        LinearLayout content=new LinearLayout(this);content.setFitsSystemWindows(true);
        content.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        // Cap the portrait dashboard even when the last run has a long status message.
        ScrollView scroll=new ScrollView(this){
            @Override protected void onMeasure(int width,int height){
                if(!wide&&MeasureSpec.getMode(height)!=MeasureSpec.UNSPECIFIED){
                    int available=MeasureSpec.getSize(height);
                    int cap=Math.min(available*46/100,Math.max(dp(60),available-dp(220)));
                    height=MeasureSpec.makeMeasureSpec(cap,MeasureSpec.AT_MOST);
                }
                super.onMeasure(width,height);
            }
        };
        content.addView(scroll,wide?new LinearLayout.LayoutParams(0,-1,43):new LinearLayout.LayoutParams(-1,-2));
        LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);
        int edge=dp(config.screenWidthDp<360||wide&&config.screenWidthDp<840?10:18);
        page.setPadding(edge,dp(10),edge,dp(12));scroll.addView(page);
        LinearLayout top=box(page,false);
        TextView title=text(top,Edition.NAME,Edition.INTERNATIONAL?24:29,INK,true);
        title.setMaxLines(1);
        title.setAutoSizeTextTypeUniformWithConfiguration(15,Edition.INTERNATIONAL?24:29,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        title.setMinHeight(dp(48));expand(title);
        TextView overlay=button(top,"悬浮窗",this::barSettings);
        overlay.setTextSize(14);
        overlay.setContentDescription("悬浮窗透明度");
        overlay.setBackground(shape(Edition.INTERNATIONAL?0xffdceaf7:0xffdfe9e6,12));
        cn.androidapps.update.Updates.add(this,top,TEAL);
        gap(page,12);
        LinearLayout card=box(page,true);card.setBackground(shape(Edition.INTERNATIONAL?0xff103f71:0xff064e47,19));
        card.setPadding(dp(18),dp(14),dp(18),dp(14));
        choice=text(card,"",13,Edition.INTERNATIONAL?0xffbde1ff:0xffadedd7,true);
        choice.setMinHeight(dp(40));choice.setOnClickListener(v->showOrder());
        state=text(card,"",21,Color.WHITE,true);gap(card,5);
        LinearLayout actions=box(card,false);
        run=button(actions,"开始运行",()->begin(false));expand(run);run.setBackground(shape(Edition.INTERNATIONAL?0xffbfe6ff:0xffc3f39d,12));
        preview=button(actions,"预演",()->begin(true));expand(preview);preview.setTextColor(Color.WHITE);
        pause=tab(actions,"暂停",()->{
            IslandService s=IslandService.instance;
            if(s!=null&&s.running)s.togglePause();
            refresh();
        });
        checkNow=tab(actions,"立即检查",()->{
            IslandService s=IslandService.instance;
            if(s!=null&&s.canCheck())s.checkNow();
            refresh();
        });
        pause.setTextColor(Color.WHITE);checkNow.setTextColor(Color.WHITE);
        gap(card,8);info=text(card,"",14,0xffe5f6ef,false);
        LinearLayout perms=box(page,false);
        access=button(perms,"无障碍",this::permission);expand(access);
        timer=button(perms,"计时",this::alarms);expand(timer);
        expand(button(perms,"黑屏待机",this::standby));
        text(page,"启动后持续建造、升级和研究，消耗普通资源或零件。只收陆地产出，不用钻石、不点立刻完成。",13,MUTED,false);
        LinearLayout list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(wide?dp(6):edge,dp(6),edge,0);
        content.addView(list,wide?new LinearLayout.LayoutParams(0,-1,57):new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout tabs=box(list,false);tabs.setBackground(shape(Edition.INTERNATIONAL?0xffdceaf7:0xffdfe9e6,13));tabs.setPadding(dp(4),dp(4),dp(4),dp(4));
        for(int i=0;i<sections.length;i++){
            int index=i;
            sections[i]=tab(tabs,Plan.QUEUES[i],()->showList(index,groups[index]));
        }
        categories=box(list,false);
        categories.setPadding(0,dp(5),0,0);
        itemScroll=new ScrollView(this);
        list.addView(itemScroll,new LinearLayout.LayoutParams(-1,0,1));
        items=new LinearLayout(this);items.setOrientation(LinearLayout.VERTICAL);
        items.setPadding(0,0,0,dp(16));itemScroll.addView(items);
        if(wide)gap(page,12);
        if(wide)text(page,"画面识别\n自动查找助手、建筑列表和普通升级按钮。请让游戏横屏全屏显示，操作时不要同时触摸游戏。",13,MUTED,false);
        gap(page,6);
        String version="";
        try{version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}
        catch(PackageManager.NameNotFoundException ignored){}
        text(page,Edition.NAME+" "+version+"  ·  海岛奇兵"+Edition.SERVER+" "+Edition.VERSION+"\n仅在本机临时识别画面。自动操作可能受到游戏处罚。",12,MUTED,false);
        setContentView(content);
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);out.putInt("section",section);
    }
    private TextView tab(LinearLayout parent,String label,Runnable click){
        TextView t=button(parent,label,click);expand(t);
        t.setPadding(dp(2),0,dp(2),0);t.setMinHeight(dp(48));t.setMaxLines(1);
        t.setAutoSizeTextTypeUniformWithConfiguration(dp(10),Math.max(dp(10)+1,Math.round(t.getTextSize())),
                Math.max(1,dp(1)),android.util.TypedValue.COMPLEX_UNIT_PX);
        return t;
    }
    private void showList(int nextSection,int index){
        section=nextSection;
        if(groups[section]!=index){
            groups[section]=index;
            plan.p.edit().putInt(PREF[section],index).apply();
        }
        populate();
        itemScroll.scrollTo(0,0);
    }
    private void populate(){
        orderBadges.clear();
        refreshBuilding=null;
        items.removeAllViews();
        for(int i=0;i<sections.length;i++){
            sections[i].setSelected(i==section);
            sections[i].setBackground(shape(i==section?Color.WHITE:Color.TRANSPARENT,10));
        }
        categories.removeAllViews();
        int group=groups[section];
        for(int i=0;i<LABELS[section].length;i++){
            int index=i;
            String label=LABELS[section][i];
            String name=section==BUILDINGS?Plan.GROUPS[i][0]:section==ARMORY?Plan.LAB_GROUPS[i][0]:label;
            TextView tab=tab(categories,longLabels?name:label,()->showList(section,index));
            tab.setContentDescription(name);
            tab.setSelected(i==group);
            tab.setTextColor(i==group?Color.WHITE:TEAL);
            tab.setBackground(shape(i==group?TEAL:Color.TRANSPARENT,10));
        }
        if(section==PROTOTYPES){
            heading("工厂 · "+LABELS[PROTOTYPES][group]);
            for(int i=group*4;i<Math.min(group*4+4,Plan.TROOPS.length);i++)row(Plan.TROOPS[i]);
            text(items,"工厂单独排队，研究消耗蓝色零件。",13,MUTED,false);
        }else if(section==ARMORY){
            groupRows(Plan.LAB_GROUPS[group]);
            gap(items,6);
            text(items,"研究不占建筑工人，施工期间也会检查。需要建造研究所时，在「岛上建筑 → 进攻」勾选研究所。",13,MUTED,false);
        }else{
            String[] g=Plan.GROUPS[group];
            groupRows(g);
            gap(items,8);
            if("司令部".equals(g[1]))text(items,"大本营在游戏中叫司令部。满足经验等级等条件并出现在可升级列表后才会处理。",13,MUTED,false);
            text(items,"一次只安排一座。已勾选且已解锁的建筑，岛上没有时先建第一座。长按名称可单独预演。",13,MUTED,false);
        }
        updateBadges();
    }
    private void groupRows(String[] entries){
        boolean started=false;
        for(int i=1;i<entries.length;i++){
            if(orderBadges.containsKey(entries[i]))continue;
            if(!started){heading(entries[0]);started=true;}
            row(entries[i]);
        }
    }
    private void updateBadges(){
        orderBadges.forEach((name,badge)->{
            int n=plan.position(name);
            badge.setVisibility(n>0?View.VISIBLE:View.GONE);
            badge.setText(n>0?String.valueOf(n):"");
            badge.setContentDescription(n>0?"勾选顺序第 "+n+" 项":null);
        });
    }
    private void heading(String name){
        gap(items,14);
        LinearLayout line=box(items,false);
        expand(text(line,name,17,INK,true));text(line,"目标上限",13,MUTED,false);gap(items,7);
    }
    private void row(String name){
        LinearLayout row=box(items,false);row.setBackground(shape(Color.WHITE,12));row.setPadding(dp(3),dp(5),dp(4),dp(5));
        String display=Plan.display(name);
        CheckBox check=new CheckBox(this);check.setContentDescription("选择"+display);row.addView(check);
        check.setChecked(plan.enabled(name));
        LinearLayout body=box(row,stackControls);expand(body);
        LinearLayout label=box(body,true);if(!stackControls)expand(label);
        LinearLayout title=box(label,false);
        TextView badge=text(title,"",13,Color.WHITE,true);
        badge.setGravity(Gravity.CENTER);badge.setBackground(shape(TEAL,8));
        badge.setMinWidth(dp(24));badge.setMinHeight(dp(24));badge.setPadding(dp(3),0,dp(3),0);
        LinearLayout.LayoutParams badgeParams=new LinearLayout.LayoutParams(-2,-2);
        badgeParams.setMarginEnd(dp(5));badge.setLayoutParams(badgeParams);
        orderBadges.put(name,badge);
        expand(text(title,display,15,INK,true));
        int cur=plan.p.getInt("at."+name,0);
        TextView level=text(label,"",12,MUTED,false);
        label.setOnClickListener(v->check.toggle());
        if(Plan.BUILDINGS.contains(name))label.setOnLongClickListener(v->{
            explain("单独预演"+display,"只检查这一项，不改勾选和排序。若能新建，会查看游戏推荐的空地并取消摆放，不消耗资源。",()->{
                IslandService s=IslandService.instance;
                if(s==null)permission();
                else if(!s.running){s.previewBuilding(name);if(s.running)moveTaskToBack(true);}
            });
            return true;
        });
        check.setOnCheckedChangeListener((v,on)->{
            plan.setEnabled(name,on);
            updateBadges();
            refresh();
        });
        LinearLayout controls=stackControls?box(body,false):body;
        TextView minus=button(controls,"−",()->{});minus.setTextSize(23);minus.setMinWidth(dp(38));
        TextView limit=text(controls,"",16,TEAL,true);limit.setGravity(Gravity.CENTER);limit.setMinWidth(dp(48));
        TextView plus=button(controls,"＋",()->{});plus.setMinWidth(dp(38));plus.setTextSize(20);
        if(stackControls){expand(minus);expand(plus);}
        minus.setContentDescription("降低"+display+"上限");plus.setContentDescription("提高"+display+"上限");
        Runnable update=()->{
            int n=plan.limit(name);limit.setText(n+"级");
            minus.setAlpha(n<=1?.25f:1);plus.setAlpha(n>=30?.25f:1);
            String status=plan.availability(name);
            String active=plan.constructionLabel(name);
            if(!active.isEmpty())level.setText(active);
            else if(cur>0)level.setText("最近 "+cur+" 级"+(cur>=n?" · 达标":"")+(status.isEmpty()?"":" · "+status));
            else level.setText(status.isEmpty()?"待检查":status);
        };
        if(!plan.constructionLabel(name).isEmpty())refreshBuilding=update;
        minus.setOnClickListener(v->{plan.p.edit().putInt("to."+name,Math.max(1,plan.limit(name)-1)).apply();update.run();});
        plus.setOnClickListener(v->{plan.p.edit().putInt("to."+name,Math.min(30,plan.limit(name)+1)).apply();update.run();});
        update.run();gap(items,4);
    }
    private void refreshControls(IslandService s,boolean active){
        run.setText(active?"立即停止":"开始运行");
        preview.setVisibility(active?View.GONE:View.VISIBLE);
        pause.setVisibility(active?View.VISIBLE:View.GONE);
        checkNow.setVisibility(active?View.VISIBLE:View.GONE);
        if(!active)return;
        pause.setText(s.paused()?"继续":"暂停");
        pause.setEnabled(!s.pausing());pause.setAlpha(pause.isEnabled()?1f:.45f);
        checkNow.setEnabled(s.canCheck());checkNow.setAlpha(checkNow.isEnabled()?1f:.45f);
    }
    private void refresh(){
        if(refreshBuilding!=null)refreshBuilding.run();
        IslandService s=IslandService.instance;
        boolean active=s!=null&&s.running;
        choice.setText(Edition.SERVER+"  /  已选 "+plan.selected()+" 项  ·  查看顺序 ›");
        state.setText(active?s.status():"已停止");
        String last=plan.p.getString("last","按优先顺序勾选项目，设置目标上限。预演不会消耗资源。");
        info.setText(last+remaining("build",plan.buildTitle())+remaining("lab","原型部队")+remaining("armory","研究所"));
        refreshControls(s,active);
        access.setText(s==null?"开启无障碍":"无障碍已开");
        timer.setText(Bell.precise(this)?"精确计时":"计时授权");
    }
    private String remaining(String key,String title){
        long left=plan.p.getLong(key,0)-System.currentTimeMillis();
        return left>0?"\n"+title+" · 剩余 "+Rules.duration((left+999)/1000):"";
    }
    private final Runnable clock=new Runnable(){public void run(){refresh();h.postDelayed(this,1000);}};
    @Override public void onResume(){super.onResume();populate();clock.run();}
    @Override public void onPause(){h.removeCallbacks(clock);super.onPause();}
    private String orderSummary(){
        StringBuilder summary=new StringBuilder("三条队列同轮检查，独立计时。各队列按勾选顺序编号，取消后重新勾选可移到末尾。");
        java.util.List<String> order=plan.ordered();
        for(int queue=0;queue<Plan.QUEUES.length;queue++){
            summary.append("\n\n").append(Plan.QUEUES[queue]);
            int n=0;
            for(String name:order){
                if(Plan.queue(name)!=queue)continue;
                int limit=plan.limit(name);
                summary.append("\n").append(++n).append(". ").append(Plan.display(name))
                        .append(" · 上限 ").append(limit).append(" 级");
                String status=plan.availability(name);
                if(queue==BUILDINGS&&"未建造".equals(status))summary.append("（先建第一座）");
                else if(!status.isEmpty())summary.append("（").append(status).append("）");
                else if(plan.p.getInt("at."+name,0)>=limit)summary.append("（最近已达标）");
            }
            if(n==0)summary.append(" · 未选择");
        }
        return summary.toString();
    }
    private void showOrder(){
        new AlertDialog.Builder(this).setTitle("升级优先顺序").setMessage(orderSummary())
                .setPositiveButton("知道了",null).show();
    }
    private void begin(boolean dry){
        IslandService s=IslandService.instance;
        if(s==null){permission();return;}
        // A one-shot preview may have ended since the last dashboard update.
        if(!s.running&&pause.getVisibility()==View.VISIBLE){refresh();return;}
        if(s.running){s.stop("已手动停止");refresh();return;}
        if(plan.selected()==0){Toast.makeText(this,"请先勾选升级或研究项目",Toast.LENGTH_SHORT).show();return;}
        if(!dry){launch(Rules.LOOP);return;}
        new AlertDialog.Builder(this).setTitle("预演勾选的计划")
                .setMessage("预演不收资源、不提交建造或升级。选择灭屏预演后，请在 12 秒内按电源键灭屏。到点会尝试唤醒，检查结束后恢复灭屏。")
                .setNegativeButton("取消",null)
                .setNeutralButton("灭屏预演",(d,w)->{
                    // Android may have rebound the accessibility service while the dialog was open.
                    IslandService live=IslandService.instance;
                    if(live==null){permission();return;}
                    if(!live.running){live.previewAfterDelay();if(live.running)moveTaskToBack(true);}
                })
                .setPositiveButton("立即预演",(d,w)->launch(Rules.PREVIEW)).show();
    }
    private void launch(int mode){
        IslandService s=IslandService.instance;
        if(s!=null&&!s.running){s.start(mode);if(s.running)moveTaskToBack(true);}
    }
    private void barSettings(){
        ScrollView scroll=new ScrollView(this);
        LinearLayout body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16),dp(20),dp(16),0);
        scroll.addView(body);
        LinearLayout header=box(body,false);
        expand(text(header,"悬浮窗透明度",19,INK,true));
        TextView value=text(header,"",20,TEAL,true);
        gap(body,16);
        FrameLayout stage=new FrameLayout(this);
        GradientDrawable backdrop=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xffd6efe4,0xff81bed6,0xff316383});
        backdrop.setCornerRadius(dp(16));stage.setBackground(backdrop);
        stage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        TaskBar sample=new TaskBar(this,null,null,null);
        sample.render("12分30秒",false,false,true);
        stage.addView(sample,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));
        body.addView(stage,new LinearLayout.LayoutParams(-1,dp(86)));
        gap(body,12);
        SeekBar slider=new SeekBar(this);
        slider.setMax(Rules.MAX_TRANSPARENCY);
        slider.setKeyProgressIncrement(5);
        slider.setContentDescription("悬浮窗透明度");
        slider.setProgressTintList(android.content.res.ColorStateList.valueOf(TEAL));
        slider.setThumbTintList(android.content.res.ColorStateList.valueOf(TEAL));
        body.addView(slider,new LinearLayout.LayoutParams(-1,dp(44)));
        LinearLayout ends=box(body,false);
        expand(text(ends,"不透明",13,MUTED,false));
        text(ends,"完全透明",13,MUTED,false);
        gap(body,12);
        text(body,"操作条只在手机桌面和本服游戏中显示。调至 100% 会完全隐藏，点击可穿透。仍可在首页暂停、检查或停止。",14,MUTED,false);
        slider.setProgress(plan.transparency());
        Runnable render=()->{
            int percent=slider.getProgress();
            String label=percent+"%";
            value.setText(label);slider.setStateDescription(label);
            sample.setAlpha(Rules.barAlpha(percent));
            IslandService service=IslandService.instance;
            if(service!=null)service.updateTransparency(percent);
        };
        render.run();
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            private boolean dragging;
            public void onProgressChanged(SeekBar bar,int progress,boolean fromUser){
                render.run();
                if(!dragging)plan.setTransparency(progress);
            }
            public void onStartTrackingTouch(SeekBar bar){dragging=true;}
            public void onStopTrackingTouch(SeekBar bar){dragging=false;plan.setTransparency(bar.getProgress());}
        });
        AlertDialog dialog=new AlertDialog.Builder(this).setView(scroll)
                .setNeutralButton("恢复默认",null).setPositiveButton("完成",null).create();
        dialog.setOnDismissListener(d->plan.setTransparency(slider.getProgress()));
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->slider.setProgress(Rules.DEFAULT_TRANSPARENCY));
    }
    private void alarms(){
        if(Bell.precise(this)){Toast.makeText(this,"已开启精确计时",Toast.LENGTH_SHORT).show();return;}
        if(Build.VERSION.SDK_INT>=31){
            try{startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())));}
            catch(RuntimeException e){Toast.makeText(this,"请在特殊应用权限中允许闹钟和提醒",Toast.LENGTH_LONG).show();}
        }else Toast.makeText(this,"计时已开启，系统休眠可能延迟唤醒",Toast.LENGTH_LONG).show();
    }
    private void standby(){
        explain("黑屏待机不会锁屏","屏幕保持开启并显示黑色，亮度降至最低。任何人均可操作手机。双击屏幕退出待机。无密码锁时可直接按电源键灭屏，到点尝试唤醒。",()->startActivity(new Intent(this,Standby.class)));
    }
    private void permission(){
        explain("允许"+Edition.NAME+"识别和点击","在已下载的应用中选择「"+Edition.NAME+" · 建筑升级」，打开主开关。运行时读取游戏画面，识别前台应用以便返回。截屏只在内存中处理。",()->{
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
