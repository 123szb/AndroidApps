package cn.qingskip.app;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.graphics.drawable.ColorDrawable;
import android.widget.*;
import java.util.*;

public final class MainActivity extends Activity {
    private static final String DETAILS = "android.settings.ACCESSIBILITY_DETAILS_SETTINGS";
    private static final String HIGHLIGHT_KEY = ":settings:fragment_args_key";
    private Dialog guide;
    private TextView settings;
    private final Runnable onConnectionChanged = this::refresh;
    private SharedPreferences prefs;
    private TextView status, stats, heading;
    private Switch toggle;
    private LinearLayout rows;
    private EditText search;
    private Button all, clear;
    private final Map<String,String> apps = new LinkedHashMap<>();

    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    private GradientDrawable card(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(20));
        return d;
    }
    private TextView label(LinearLayout parent,String text,int size,int color,boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0,dp(5),0,dp(5));
        parent.addView(t);
        return t;
    }
    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("skip",MODE_PRIVATE);
        ScrollView scroll = new ScrollView(this);
        scroll.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
                i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            return i;
        });
        LinearLayout body = column();
        body.setPadding(dp(20),dp(12),dp(20),dp(24));
        body.setFocusableInTouchMode(true);
        scroll.addView(body);
        setContentView(scroll);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        body.addView(header);
        label(header,"轻跃",30,0xff211f42,true).setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        cn.androidapps.update.Updates.add(this,header,0xff4940b6);
        label(body,"自动跳过开屏广告",15,0xff62647e,false).setPadding(0,0,0,dp(20));
        LinearLayout hero = column();
        hero.setBackground(card(0xff4940b6));
        hero.setPadding(dp(20),dp(16),dp(20),dp(16));
        body.addView(hero);
        toggle = new Switch(this);
        toggle.setText("自动跳过");
        toggle.setTextSize(21);
        toggle.setTypeface(Typeface.DEFAULT_BOLD);
        toggle.setTextColor(Color.WHITE);
        toggle.setMinHeight(dp(48));
        toggle.setTrackTintList(new android.content.res.ColorStateList(
            new int[][]{{android.R.attr.state_checked},{}},new int[]{0xff60e3c2,0xff9996bc}));
        toggle.setThumbTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        toggle.setChecked(prefs.getBoolean("enabled",false));
        toggle.setOnCheckedChangeListener((v,on)->{
            prefs.edit().putBoolean("enabled",on).apply();
            if (on && !SkipService.connected) explainPermission();
            refresh();
        });
        hero.addView(toggle);
        status = label(hero,"",15,0xffdcdafa,false);
        stats = label(hero,"",14,0xff9af5d8,true);
        settings = label(hero,"打开无障碍设置   ›",16,0xff433ba4,true);
        settings.setBackground(card(Color.WHITE));
        settings.setGravity(Gravity.CENTER);
        settings.setMinHeight(dp(46));
        ((LinearLayout.LayoutParams)settings.getLayoutParams()).topMargin=dp(12);
        settings.setOnClickListener(v -> {
            if (SkipService.connected) openSettings(serviceDetails());
            else explainPermission();
        });
        if (b != null && b.getBoolean("showGuide") && !SkipService.connected) explainPermission();
        label(body,"全屏查找明确的跳过广告提示，结合倒计时、广告标记和按钮布局减少误点。每次进入前台或开屏页检测 5 秒，部分启动较慢的应用检测 8 秒。",14,0xff636580,false)
            .setPadding(0,dp(16),0,dp(14));
        option(body,"late","使用中跳过广告","检查广告弹窗和视频暂停广告。B 站竖屏播放时，识别广告倒计时并尝试点取消，必要时按提示位置点击。");
        option(body,"member","关闭会员推广","只尝试关闭有明确会员推广提示的弹窗。");
        option(body,"offers","关闭领券和悬浮窗推广","识别应用内的领券、红包和悬浮窗邀请，只点关闭，不操作系统授权。");
        option(body,"reward","跳过奖励视频","可能无法获得奖励。放弃奖励的确认由你决定。");
        if (Build.VERSION.SDK_INT>=30) {
            option(body,"visual","本地视觉识别","控件未命中时按需截屏，在本机识别跳过文字、圆形倒计时和关闭叉。不保存或上传画面。");
            option(body,"learn","本地学习","仅在视觉点击后复查广告消失时记住按钮类型和相对位置，下次优先匹配。");
            TextView forget=label(body,"清除学习记录",15,0xff433ba4,true);
            forget.setPadding(0,dp(12),0,dp(12));
            forget.setOnClickListener(v->{
                getSharedPreferences("visual_hits",MODE_PRIVATE).edit().clear().apply();
                Toast.makeText(this,"学习记录已清除",Toast.LENGTH_SHORT).show();
            });
        } else label(body,"本地视觉识别需要 Android 11 或以上版本。",14,0xff636580,false);
        heading = label(body,"选择应用",19,0xff211f42,true);
        search = new EditText(this);
        search.setHint("搜索应用名称或包名");
        search.setSingleLine();
        search.setTextSize(16);
        search.setMinHeight(dp(50));
        body.addView(search);
        LinearLayout actions = new LinearLayout(this);
        body.addView(actions);
        all = new Button(this, null, android.R.attr.borderlessButtonStyle);
        clear = new Button(this, null, android.R.attr.borderlessButtonStyle);
        for(Button action:new Button[]{all,clear}){
            action.setTextColor(0xff4940b6);
            actions.addView(action,new LinearLayout.LayoutParams(0,dp(48),1));
        }
        all.setOnClickListener(v->selectVisible(true));
        clear.setOnClickListener(v->selectVisible(false));
        rows = column();
        rows.setBackground(card(Color.WHITE));
        body.addView(rows);
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int c,int d){}
            public void onTextChanged(CharSequence s,int a,int c,int d){}
            public void afterTextChanged(Editable e){ showRows(); }
        });
        new Thread(()->{
            PackageManager pm = getPackageManager();
            Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> list = pm.queryIntentActivities(intent,0);
            Map<String,String> found = new HashMap<>();
            for(ResolveInfo r:list){
                String pkg=r.activityInfo.packageName;
                if(!pkg.equals(getPackageName()) && !pkg.equals("com.android.settings") &&
                   !pkg.equals("com.android.systemui")) found.put(pkg,r.loadLabel(pm).toString());
            }
            List<String> keys=new ArrayList<>(found.keySet());
            keys.sort(Comparator.comparing((String k)->!prefs.getBoolean("app."+k,false))
                .thenComparing(found::get));
            runOnUiThread(()->{
                if(isDestroyed())return;
                for(String k:keys) apps.put(k,found.get(k));
                showRows();
                refresh();
            });
        }).start();
    }

    private void option(LinearLayout body,String key,String title,String detail) {
        Switch option = new Switch(this);
        option.setText(title);
        option.setTextColor(0xff211f42);
        option.setTextSize(16);
        option.setMinHeight(dp(46));
        option.setChecked(prefs.getBoolean(key,false));
        option.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean(key,on).apply());
        body.addView(option);
        label(body,detail,13,0xff636580,false);
    }

    private boolean visible(String pkg,String name){
        String q=search.getText().toString().trim().toLowerCase(Locale.ROOT);
        return (name+" "+pkg).toLowerCase(Locale.ROOT).contains(q);
    }

    private void selectVisible(boolean on){
        SharedPreferences.Editor edit=prefs.edit();
        apps.forEach((pkg,name)->{
            if(visible(pkg,name))edit.putBoolean("app."+pkg,on);
        });
        edit.apply();
        showRows();
        refresh();
    }

    private void showRows(){
        rows.removeAllViews();
        boolean filtered=!search.getText().toString().trim().isEmpty();
        all.setText(filtered?"全选搜索结果":"全选");
        clear.setText(filtered?"清空搜索结果":"清空");
        apps.forEach((pkg,name)->{
            if(!visible(pkg,name)) return;
            Switch s=new Switch(this);
            s.setText(name+"\n"+pkg);
            s.setTextSize(14);
            s.setPadding(dp(16),dp(12),dp(16),dp(12));
            s.setSwitchPadding(dp(6));
            s.setChecked(prefs.getBoolean("app."+pkg,false));
            s.setOnCheckedChangeListener((v,on)->{
                prefs.edit().putBoolean("app."+pkg,on).apply();
                refresh();
            });
            rows.addView(s);
        });
        if(rows.getChildCount()==0)label(rows,"   未找到应用",15,0xff62647e,false);
    }

    @Override protected void onResume(){super.onResume();refresh();}
    private void refresh(){
        boolean ready = SkipService.connected;
        settings.setText(ready ? "无障碍服务已开启   ›" : "开启无障碍服务   ›");
        if (ready && guide != null && guide.isShowing()) guide.dismiss();
        int count=0;
        for(String pkg:apps.keySet())if(prefs.getBoolean("app."+pkg,false))count++;
        heading.setText("选择应用  ·  已选 "+count);
        status.setText(!toggle.isChecked()?"已暂停":!ready?"请先开启轻跃无障碍服务":
            count==0?"请在下方选择应用":"正在运行  ·  已启用 "+count+" 个应用");
        int clicks=prefs.getInt("count",0);
        stats.setText("累计点击 "+clicks+" 次"+(clicks==0?"":"   ·   上次识别 "+prefs.getLong("ms",0)+" ms"));
    }
    @Override protected void onStart() {
        super.onStart();
        SkipService.stateListener = onConnectionChanged;
    }

    @Override protected void onStop() {
        if (SkipService.stateListener == onConnectionChanged) SkipService.stateListener = null;
        super.onStop();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("showGuide", guide != null && guide.isShowing());
    }

    @Override protected void onDestroy() {
        if (guide != null) guide.dismiss();
        super.onDestroy();
    }
    private void explainPermission() {
        if (guide != null && guide.isShowing()) return;
        Intent details = serviceDetails();
        guide = new Dialog(this);
        guide.requestWindowFeature(Window.FEATURE_NO_TITLE);
        guide.setContentView(R.layout.permission_guide);
        guide.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        TextView findService = guide.findViewById(R.id.find_service);
        if (details != null) {
            findService.setVisibility(View.GONE);
        } else if (usesRedMagicServiceKey()) {
            findService.setText(R.string.find_service_redmagic);
        }
        guide.findViewById(R.id.cancel).setOnClickListener(v -> guide.dismiss());
        guide.findViewById(R.id.open_settings).setOnClickListener(v -> {
            guide.dismiss();
            openSettings(details);
        });
        guide.show();
        int width = Math.min(getResources().getConfiguration().screenWidthDp - 40, 420);
        guide.getWindow().setLayout(Math.round(width * getResources().getDisplayMetrics().density),
                WindowManager.LayoutParams.WRAP_CONTENT);
    }

    private String serviceKey() {
        return new ComponentName(this, SkipService.class).flattenToString();
    }

    private static boolean usesRedMagicServiceKey() {
        // RedMagicOS 11.5 on the NX809J prefixes accessibility list keys only.
        return "REDMAGIC".equalsIgnoreCase(Build.BRAND) && "NX809J".equalsIgnoreCase(Build.DEVICE);
    }

    private Intent serviceDetails() {
        // Stock Android reserves this screen for privileged callers. Some OEMs expose it.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null;
        Intent details = new Intent(DETAILS).putExtra(Intent.EXTRA_COMPONENT_NAME, serviceKey());
        ResolveInfo match = getPackageManager().resolveActivity(details,
                PackageManager.MATCH_DEFAULT_ONLY | PackageManager.MATCH_SYSTEM_ONLY);
        if (match == null) return null;
        ActivityInfo info = match.activityInfo;
        if (!info.exported || (info.permission != null
                && checkSelfPermission(info.permission) != PackageManager.PERMISSION_GRANTED)) {
            return null;
        }
        return details.setClassName(info.packageName, info.name);
    }

    private void openSettings(Intent details) {
        if (details != null) {
            try {
                startActivity(details);
                return;
            } catch (ActivityNotFoundException | SecurityException ignored) {
                // Fall back if the system declines the direct launch.
            }
        }
        // Settings versions read the highlight key from the intent or fragment arguments.
        String key = usesRedMagicServiceKey() ? "app_data_usage_" + serviceKey() : serviceKey();
        Bundle args = new Bundle();
        args.putString(HIGHLIGHT_KEY, key);
        Intent list = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .putExtra(HIGHLIGHT_KEY, key)
                .putExtra(":settings:show_fragment_args", args);
        try {
            startActivity(list);
            // This Settings build scrolls to the service but does not tint its row.
            if (usesRedMagicServiceKey() && !SkipService.connected) {
                Toast.makeText(this, R.string.settings_hint, Toast.LENGTH_SHORT).show();
            }
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.settings_unavailable, Toast.LENGTH_LONG).show();
        }
    }
}
