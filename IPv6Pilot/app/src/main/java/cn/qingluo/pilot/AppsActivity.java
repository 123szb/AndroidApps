package cn.qingluo.pilot;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;

import java.text.Collator;
import java.time.LocalDate;
import java.util.*;

public final class AppsActivity extends Ui {
    private final ArrayList<Entry> all=new ArrayList<>(),shown=new ArrayList<>();
    private final Adapter adapter=new Adapter();
    private Set<String> managed,strict;
    private boolean only;
    private TextView save,empty,selectAll,none,note;
    private Traffic today;
    private EditText search;
    private SharedPreferences prefs;
    private record Entry(String id,String name,ResolveInfo details) {}

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        prefs=Prefs.of(this);managed=Prefs.apps(prefs);
        today=new Traffic(prefs, LocalDate.now(), 1);
        strict=new HashSet<>(prefs.getStringSet("strict",Set.of()));
        only=prefs.getBoolean("only",false);
        if(state!=null){
            managed=new HashSet<>(state.getStringArrayList("apps"));
            strict=new HashSet<>(state.getStringArrayList("strict"));
        }
        pad(page,16,8);
        LinearLayout top=put(page,box(false),-1,56,0);
        Icon back=put(top,new Icon(this,"back",INK),42,44,0);
        back.setContentDescription("返回，不保存");tap(back,v->finish());
        put(top,text("应用管理",21,INK,true),0,-2,1);
        selectAll=put(top,text("全选",14,GREEN,true),54,44,0);
        selectAll.setGravity(Gravity.CENTER);
        selectAll.setBackground(shape(MINT,14));
        tap(selectAll,v->{for(Entry e:shown)managed.add(e.id);update();});
        none=put(top,text("清空",14,GREEN,true),52,44,0);
        none.setGravity(Gravity.CENTER);
        tap(none,v->{for(Entry e:shown)managed.remove(e.id);update();});
        selectAll.setEnabled(false);none.setEnabled(false);

        note=line(page,"",13,SUB,false);
        note.setLineSpacing(dp(2),1);pad(note,6,8);
        gap(page,6);
        search=put(page,new EditText(this),-1,48,0);
        search.setHint("搜索应用名称或包名");search.setSingleLine(true);
        if (state!=null) search.setText(state.getString("search",""));
        search.setHintTextColor(0xff74868d);search.setTextColor(INK);
        search.setBackground(shape(PAPER,15));search.setTextSize(15);pad(search,14,0);
        search.addTextChangedListener(new TextWatcher(){
            public void afterTextChanged(Editable e){filter();}
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
        });
        gap(page,10);
        ListView list=put(page,new ListView(this),-1,0,1);
        list.setDivider(null);list.setAdapter(adapter);
        empty=put(page,text("正在读取可启动的应用…",14,SUB,false),-1,0,1);
        empty.setGravity(Gravity.CENTER);list.setEmptyView(empty);
        gap(page,10);
        save=put(page,button("保存",GREEN,PAPER,v->{
            strict.retainAll(managed);
            prefs.edit().putStringSet("apps",new HashSet<>(managed)).putStringSet("strict",new HashSet<>(strict)).apply();
            finish();
        }),-1,-2,0);
        save.setEnabled(false);
        Set<String> first=new HashSet<>(managed);
        new Thread(()->load(first),"launchers").start();
    }

    private void load(Set<String> first){
        PackageManager pm=getPackageManager();
        List<ResolveInfo> apps=pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0);
        Set<String> seen=new HashSet<>();
        ArrayList<Entry> entries=new ArrayList<>();
        for(ResolveInfo a:apps){
            String id=a.activityInfo.packageName;
            if(id.equals(getPackageName()) || !seen.add(id))continue;
            entries.add(new Entry(id,a.loadLabel(pm).toString(),a));
        }
        Collator col=Collator.getInstance(Locale.CHINA);
        entries.sort((a,b)->first.contains(a.id)==first.contains(b.id)?col.compare(a.name,b.name):first.contains(a.id)?-1:1);
        runOnUiThread(()->{
            if(isDestroyed())return;
            all.addAll(entries);
            if(!entries.isEmpty())managed.retainAll(seen);
            empty.setText(entries.isEmpty()?"系统未返回应用列表，请检查应用列表访问权限":"没有匹配的应用");
            save.setEnabled(!entries.isEmpty());filter();
        });
    }
    @Override protected void onSaveInstanceState(Bundle state){
        state.putStringArrayList("apps",new ArrayList<>(managed));
        state.putStringArrayList("strict",new ArrayList<>(strict));
        state.putString("search",search.getText().toString());
        super.onSaveInstanceState(state);
    }
    private void filter(){
        String s=search.getText().toString().trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for(Entry e:all)if(e.id.toLowerCase(Locale.ROOT).contains(s) || e.name.toLowerCase(Locale.ROOT).contains(s))shown.add(e);
        note.setText(!s.isEmpty()?"全选和清空只影响搜索结果，其他应用保持原样。":
                only?"勾选的应用均仅使用 IPv6。下方用量为今日统计。":
                        "点击右侧规则可单独设为「仅 IPv6」。下方用量为今日统计，未勾选的应用照常联网。");
        update();
    }
    private void update(){
        save.setText(getString(R.string.selection_count,managed.size()));
        int selected=0;
        for(Entry entry:shown)if(managed.contains(entry.id))selected++;
        selectAll.setEnabled(selected<shown.size());
        selectAll.setAlpha(selectAll.isEnabled()?1f:.5f);
        none.setEnabled(selected>0);
        none.setAlpha(none.isEnabled()?1f:.45f);
        adapter.notifyDataSetChanged();
    }
    private final class Adapter extends BaseAdapter {
        final Map<String,Drawable> icons=new HashMap<>();
        @Override public int getCount(){return shown.size();}
        @Override public Entry getItem(int n){return shown.get(n);}
        @Override public long getItemId(int n){return n;}
        @Override public View getView(int n,View view,ViewGroup parent){
            Entry e=getItem(n);
            boolean active=managed.contains(e.id),force=only || strict.contains(e.id);
            LinearLayout item=box(true);
            LinearLayout row=put(item,box(false),-1,-2,0);
            row.setMinimumHeight(dp(active?52:66));pad(row,4,5);
            ImageView icon=put(row,new ImageView(AppsActivity.this),38,38,0);
            icon.setImageDrawable(icons.computeIfAbsent(e.id,k->e.details.loadIcon(getPackageManager())));
            gap(row,11);
            String label=active && today.hasSharedUsage(e.id)?e.name+" · 含共享":e.name;
            TextView name=put(row,text(label,15,INK,true),0,-2,1);
            name.setMaxLines(2);
            if(active){
                TextView policy=put(row,text(force?"仅 IPv6":"IPv6 优先",12,GREEN,true),-2,-2,0);
                pad(policy,9,8);policy.setBackground(shape(MINT,12));
                if(!only)tap(policy,v->{
                    if(!strict.remove(e.id))strict.add(e.id);
                    update();
                });
            }
            CheckBox check=put(row,new CheckBox(AppsActivity.this),46,44,0);
            check.setChecked(active);check.setClickable(false);check.setFocusable(false);
            if(active){
                Traffic.Bytes usage=today.forApp(e.id);
                LinearLayout detail=put(item,box(false),-1,-2,0);
                detail.setPadding(dp(53),0,dp(2),dp(12));
                put(detail,text("IPv6  "+Prefs.bytes(usage.six()),12,GREEN,false),0,-2,1);
                put(detail,text("IPv4  "+Prefs.bytes(usage.four()),12,ORANGE,false),0,-2,1);
            }
            tap(item,v->{if(!managed.remove(e.id))managed.add(e.id);update();});
            return item;
        }
    }
}
