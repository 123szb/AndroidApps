package cn.qingluo.pilot;

import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;

import java.time.LocalDate;
import java.util.*;
import cn.qingluo.pilot.Traffic.Bytes;

public final class UsageActivity extends Ui {
    private static final int SIX=0xff62e9c0, FOUR=0xffffbd71;
    private static final String[] ORDER={"总量","IPv4","IPv6"};
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final TextView[] tabs=new TextView[3];
    private final List<String> keys=new ArrayList<>();
    private final Map<String,String> labels=new HashMap<>();
    private final Map<String,Drawable> icons=new HashMap<>();
    private final Rows adapter=new Rows();
    private SharedPreferences prefs;
    private Set<String> selected;
    private int period,order;
    private LocalDate today;
    private Bytes last;
    private Traffic traffic;
    private ListView list;
    private TextView title,total,v4,v6,percent,sort,caption,empty;
    private LinearLayout split;
    private final Runnable tick=new Runnable(){
        @Override public void run(){
            LocalDate now=LocalDate.now();
            Bytes current=Traffic.total(prefs,now);
            if(!now.equals(today)||!current.equals(last))render();
            handler.postDelayed(this,1000);
        }
    };

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        prefs=Prefs.of(this);
        if(state!=null){period=state.getInt("period");order=state.getInt("order");}
        pad(page,18,5);
        LinearLayout top=put(page,box(false),-1,56,0);
        Icon back=put(top,new Icon(this,"back",INK),41,44,0);
        back.setContentDescription("返回");tap(back,v->finish());
        put(top,text("流量明细",21,INK,true),0,-2,1);
        TextView daily=put(top,text("每日汇总",14,GREEN,true),-2,46,0);
        daily.setGravity(Gravity.CENTER);
        tap(daily,v->showDays(null));

        LinearLayout range=put(page,box(false),-1,-2,0);
        range.setBackground(shape(0xffe2eaed,15));pad(range,4,4);
        for(int i=0;i<3;i++){
            int index=i==2?7:i;
            TextView b=put(range,text("",14,INK,true),0,40,1);
            b.setGravity(Gravity.CENTER);tabs[i]=b;
            tap(b,v->choose(index));
        }
        gap(page,10);
        list=put(page,new ListView(this),-1,0,1);
        list.setDivider(null);list.setVerticalScrollBarEnabled(false);
        LinearLayout head=box(true);
        list.addHeaderView(head,null,false);
        LinearLayout card=put(head,box(true),-1,-2,0);
        pad(card,18,17);
        GradientDrawable paint=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff075d60,0xff093844});
        paint.setCornerRadius(dp(22));card.setBackground(paint);
        LinearLayout first=put(card,box(false),-1,-2,0);
        title=put(first,text("",13,0xffcaf1e7,true),0,-2,1);
        percent=put(first,text("",12,0xffa0ffe1,true),-2,-2,0);
        percent.setBackground(shape(0x20a2fce0,15));pad(percent,9,5);
        gap(card,4);total=line(card,"",32,PAPER,true);
        gap(card,13);split=put(card,box(false),-1,7,0);
        split.setBackground(shape(0x33ffffff,5));split.setClipToOutline(true);
        gap(card,13);
        LinearLayout values=put(card,box(false),-1,-2,0);
        v6=metric(values,"IPv6",SIX);v4=metric(values,"IPv4",FOUR);
        tap(card,v->showDays(null));
        gap(head,10);
        LinearLayout controls=put(head,box(false),-1,49,0);
        put(controls,text("应用用量",17,INK,true),0,-2,1);
        sort=put(controls,text("",13,GREEN,true),-2,44,0);
        sort.setGravity(Gravity.CENTER);tap(sort,v->menu());
        empty=line(head,"还没有用量。请先在应用管理中选择应用，再开启青络。",14,SUB,false);
        pad(empty,8,20);
        LinearLayout footer=box(true);
        caption=line(footer,"",12,SUB,false);
        caption.setLineSpacing(dp(2),1);pad(caption,6,12);
        list.addFooterView(footer,null,false);
        list.setAdapter(adapter);
    }

    private TextView metric(LinearLayout row,String name,int color){
        LinearLayout col=put(row,box(true),0,-2,1);
        LinearLayout label=put(col,box(false),-1,-2,0);
        put(label,new View(this),8,8,0).setBackground(shape(color,5));
        gap(label,5);put(label,text(name,13,0xffdcf6ee,false),-2,-2,0);
        gap(col,4);return line(col,"",18,PAPER,true);
    }

    private void choose(int daysAgo){
        period=daysAgo;render();list.setSelection(0);
    }
    private void menu(){
        PopupMenu menu=new PopupMenu(this,sort);
        for(int i=0;i<ORDER.length;i++)menu.getMenu().add(0,i,i,"按"+ORDER[i]+"从高到低");
        menu.setOnMenuItemClickListener(item->{order=item.getItemId();render();return true;});
        menu.show();
    }
    private void render(){
        today=LocalDate.now();
        last=Traffic.total(prefs,today);
        boolean week=period==7;
        LocalDate date=week?today:today.minusDays(period);
        String name=week?"近 7 天":period==0?"今天":period==1?"昨天":date.toString().substring(5);
        tabs[0].setText("今天");tabs[1].setText("昨天");tabs[2].setText("近 7 天");
        for(int i=0;i<3;i++){
            boolean on=period==(i==2?7:i);
            tabs[i].setTextColor(on?GREEN:SUB);tabs[i].setSelected(on);
            tabs[i].setBackground(on?shape(PAPER,11):null);
        }
        traffic=new Traffic(prefs,date,week?7:1);
        Bytes b=traffic.total;
        title.setText(getString(R.string.traffic_heading,name));total.setText(Prefs.bytes(b.total()));
        percent.setText(getString(R.string.traffic_v6,Prefs.percentage(b.six(),b.four())));
        v6.setText(Prefs.bytes(b.six()));v4.setText(Prefs.bytes(b.four()));
        split.removeAllViews();
        if(b.six()>0)put(split,new View(this),0,-1,b.six()).setBackgroundColor(SIX);
        if(b.four()>0)put(split,new View(this),0,-1,b.four()).setBackgroundColor(FOUR);
        Set<String> missing=new HashSet<>(selected);
        for(String key:traffic.rows.keySet())missing.removeAll(Arrays.asList(key.split("[+]")));
        for(String key:missing)traffic.rows.put(key,Bytes.ZERO);
        keys.clear();keys.addAll(traffic.rows.keySet());
        for(String key:keys)labels.computeIfAbsent(key,this::nameOf);
        keys.sort(Comparator.<String>comparingLong(k->{
            Bytes value=traffic.rows.get(k);
            return order==1?value.four():order==2?value.six():value.total();
        }).reversed().thenComparing(labels::get).thenComparing(Comparator.naturalOrder()));
        sort.setText(getString(R.string.traffic_sort,ORDER[order]));
        empty.setVisibility(keys.isEmpty()?View.VISIBLE:View.GONE);
        caption.setText("统计青络转发的上传和下载。点击应用查看每日用量和精确字节数。各项显示时四舍五入，实际扣量以校园网为准。");
        adapter.notifyDataSetChanged();
    }

    private String nameOf(String key){
        if(key.equals(Traffic.LEGACY))return "旧版用量";
        if(key.equals(Traffic.UNKNOWN))return "未识别来源";
        StringJoiner names=new StringJoiner("、");
        PackageManager pm=getPackageManager();
        for(String id:key.split("[+]")){
            try{names.add(pm.getApplicationLabel(pm.getApplicationInfo(id,0)).toString());}
            catch(PackageManager.NameNotFoundException missing){names.add(id);}
        }
        return names.toString();
    }
    private Drawable iconOf(String key){
        if(!key.equals(Traffic.UNKNOWN) && !key.equals(Traffic.LEGACY)){
            try{return getPackageManager().getApplicationIcon(key.split("[+]")[0]);}
            catch(PackageManager.NameNotFoundException ignored){}
        }
        Drawable icon=getDrawable(R.drawable.ic_status).mutate();
        icon.setTint(GREEN);return icon;
    }

    private final class Rows extends BaseAdapter {
        @Override public int getCount(){return keys.size();}
        @Override public String getItem(int position){return keys.get(position);}
        @Override public long getItemId(int position){return position;}
        @Override public View getView(int position,View convert,ViewGroup parent){
            Row row=convert==null?new Row():(Row)convert.getTag();
            String key=keys.get(position);
            Bytes usage=traffic.rows.get(key);
            row.icon.setImageDrawable(icons.computeIfAbsent(key,UsageActivity.this::iconOf));
            String suffix=key.contains("+")?" · 共享":!selected.contains(key)&&!key.equals(Traffic.LEGACY)&&!key.equals(Traffic.UNKNOWN)?" · 已移出":"";
            row.name.setText(getString(R.string.traffic_label,labels.get(key),suffix));
            row.all.setText(Prefs.bytes(usage.total()));
            row.six.setText(getString(R.string.traffic_v6,Prefs.bytes(usage.six())));
            row.four.setText(getString(R.string.traffic_v4,Prefs.bytes(usage.four())));
            row.key=key;
            return row.wrap;
        }
    }

    private final class Row {
        final LinearLayout wrap=box(true),card=put(wrap,box(false),-1,-2,0);
        final ImageView icon;
        final TextView name,all,six,four;
        String key;
        Row(){
            wrap.setTag(this);gap(wrap,8);
            card.setBackground(shape(PAPER,17));pad(card,13,14);
            tap(card,v->showDays(key));
            icon=put(card,new ImageView(UsageActivity.this),36,36,0);
            gap(card,12);
            LinearLayout body=put(card,box(true),0,-2,1);
            LinearLayout first=put(body,box(false),-1,-2,0);
            name=put(first,text("",15,INK,true),0,-2,1);
            name.setMaxLines(1);name.setEllipsize(TextUtils.TruncateAt.END);
            gap(first,6);all=put(first,text("",15,INK,true),-2,-2,0);
            gap(body,8);
            LinearLayout second=put(body,box(false),-1,-2,0);
            six=put(second,text("",12,GREEN,false),0,-2,1);
            four=put(second,text("",12,ORANGE,false),0,-2,1);
            four.setGravity(Gravity.END);
        }
    }

    private void showDays(String key){
        Sheet sheet=new Sheet(key==null?"每日汇总":labels.get(key));
        if(key==null)sheet.note("点击任意日期查看当日的应用明细。");
        else if(key.equals(Traffic.LEGACY))sheet.note("来自 1.0 的历史总量。旧版没有保存每个应用的用量。");
        else if(key.equals(Traffic.UNKNOWN))sheet.note("系统未能确定这些连接属于哪个应用。用量已计入总数。");
        else sheet.note(key.contains("+")?"这些应用共用同一个系统身份，只统计一次。":key);
        Bytes exact=key==null?traffic.total:traffic.rows.get(key);
        sheet.note(String.format(Locale.ROOT,"所选时段合计 %,d B\nIPv6  %,d B     IPv4  %,d B",exact.total(),exact.six(),exact.four()));
        for(int day=-1;day<7;day++){
            LocalDate when=today.minusDays(day);
            String[] cols={"日期","IPv6","IPv4","合计"};
            if(day>=0){
                Bytes b=key==null?Traffic.total(prefs,when):new Traffic(prefs,when,1).rows.getOrDefault(key,Bytes.ZERO);
                cols=new String[]{day==0?"今天":when.toString().substring(5),Prefs.bytes(b.six()),Prefs.bytes(b.four()),Prefs.bytes(b.total())};
            }
            LinearLayout row=put(sheet.body,box(false),-1,-2,0);
            row.setMinimumHeight(dp(41));
            for(int i=0;i<4;i++){
                TextView col=put(row,text(cols[i],13,i==1?GREEN:i==2?ORANGE:INK,day<0),0,-2,i==0?.78f:1f);
                col.setGravity(i==0?Gravity.START:Gravity.END);
            }
            if(day>=0 && key==null){
                int index=day;
                tap(row,v->{sheet.dismiss();choose(index);});
            }
        }
        gap(sheet.body,10);
        if(key==null && PilotService.connected)sheet.note("本次运行已阻止 IPv4 尝试 "+PilotService.blocks+" 次。");
        sheet.action("完成",v->sheet.dismiss());sheet.show();
    }

    @Override protected void onSaveInstanceState(Bundle b){
        b.putInt("period",period);b.putInt("order",order);super.onSaveInstanceState(b);
    }
    @Override protected void onResume(){
        super.onResume();selected=Prefs.apps(prefs);render();handler.postDelayed(tick,1000);
    }
    @Override protected void onPause(){handler.removeCallbacks(tick);super.onPause();}
}
