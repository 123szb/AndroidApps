package cn.androidapps.update;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.text.format.Formatter;
import android.view.*;
import android.widget.*;
import java.util.concurrent.*;

public final class Updates extends Activity {
    /** Opt-in foreground check. Only the manual screen reports errors or requests access. */
    public static void checkQuietly(Activity owner,java.util.function.Consumer<String> notifyNewer) {
        android.content.Context app=owner.getApplicationContext();
        new Thread(()->{
            try {
                String saved=new TokenStore(app).read();
                if(saved==null)return;
                String pkg=app.getPackageName();
                long installed=Release.versionCode(app.getPackageManager().getPackageInfo(pkg,0));
                Release latest=Release.latest(pkg,saved);
                if(latest.code>installed)owner.runOnUiThread(()->{
                    if(!owner.isFinishing()&&!owner.isDestroyed())notifyNewer.accept(latest.version);
                });
            }catch(Exception ignored){ /* Private repository may be unavailable. */ }
        },"CheckRelease").start();
    }
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private TokenStore store;
    private TextView status;
    private EditText field;
    private CheckBox remember;
    private Button action, clear, create;
    private ProgressBar progress;
    private PackageInfo current;
    private String token;
    private Release release;
    private boolean waiting;
    private boolean saveFailed;

    public static void add(Activity a,LinearLayout parent,int color) {
        TextView link=new TextView(a);
        link.setText("检查更新");
        link.setTextSize(14);
        link.setTextColor(color);
        link.setTypeface(Typeface.DEFAULT_BOLD);
        link.setGravity(Gravity.CENTER);
        int unit=Math.round(a.getResources().getDisplayMetrics().density*8);
        link.setPadding(unit,0,unit,0);
        link.setMinHeight(6*unit);
        link.setBackgroundResource(android.R.drawable.list_selector_background);
        link.setOnClickListener(v->a.startActivity(new Intent(a,Updates.class)));
        parent.addView(link);
    }

    private int dp(int v){return Math.round(getResources().getDisplayMetrics().density*v);}
    private TextView label(LinearLayout page,String message,int size) {
        TextView t=new TextView(this);
        t.setText(message);
        t.setTextSize(size);
        t.setTextColor(0xff23344b);
        t.setPadding(0,dp(8),0,dp(8));
        t.setLineSpacing(dp(3),1);
        page.addView(t);
        return t;
    }
    private Button button(LinearLayout page,String text,Runnable onClick) {
        Button b=new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(v->onClick.run());
        page.addView(b);
        return b;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        store=new TokenStore(this);
        try { current=getPackageManager().getPackageInfo(getPackageName(),0); }
        catch(Exception impossible) { finish(); return; }
        ScrollView scroll=new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.setBackgroundColor(0xfff5f7fb);
        LinearLayout page=new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(24),dp(16),dp(24),dp(24));
        page.setFocusableInTouchMode(true);
        scroll.addView(page);
        setContentView(scroll);
        TextView back=label(page,"‹  返回",16);
        back.setMinHeight(dp(48));
        back.setOnClickListener(v->finish());
        label(page,"应用更新",27).setTypeface(Typeface.DEFAULT_BOLD);
        label(page,getApplicationInfo().loadLabel(getPackageManager())+"   ·   当前版本 "+current.versionName,16);
        status=label(page,"正在检查…",16);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        page.addView(progress);
        field=new EditText(this);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setHint("粘贴 GitHub 细粒度令牌");
        field.setSaveEnabled(false);
        if (Build.VERSION.SDK_INT>=26) field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        page.addView(field);
        remember=new CheckBox(this);
        remember.setText("在本应用中加密保存，方便下次检查");
        remember.setChecked(true);
        page.addView(remember);
        action=button(page,"检查更新",this::check);
        action.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff265ab1));
        action.setTextColor(0xffffffff);
        create=button(page,"前往 GitHub 创建只读令牌",()->{
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(
                    "https://github.com/settings/personal-access-tokens/new?name=AndroidApps&contents=read")));
            } catch(Exception e) { status.setText("请用浏览器打开 GitHub 的 Fine-grained tokens 设置。"); }
        });
        clear=button(page,"清除授权",()->{
            store.clear();
            token=null;
            field.setText("");
            setup("已清除本应用保存的令牌。");
        });
        label(page,"更新源  ·  123szb/AndroidApps\n仅在此页下载当前应用的完整 APK。安装时 Android 会要求确认，更新会中断正在运行的任务，请先保存。",14);
        try { token=store.read(); }
        catch(Exception invalidated) { store.clear(); }
        if(token==null) setup("首次使用需要私有仓库的只读授权。");
        else check();
    }

    private void inputs(boolean visible) {
        for (View v:new View[]{field,remember,create}) v.setVisibility(visible?View.VISIBLE:View.GONE);
    }
    private void setup(String message) {
        inputs(true);
        status.setText(message+"\n\n创建 Fine-grained token 时选 Only select repositories，仅勾选 AndroidApps，Contents 选 Read-only。请勿使用有写权限的令牌。");
        progress.setVisibility(View.GONE);
        clear.setVisibility(token!=null?View.VISIBLE:View.GONE);
        clear.setEnabled(true);
        setAction(token==null?"检查更新":"重试（留空沿用已保存的令牌）",this::check);
    }
    private void setAction(String name,Runnable task) {
        action.setText(name);
        action.setEnabled(true);
        action.setOnClickListener(v->task.run());
    }
    private void busy(String message) {
        inputs(false);
        status.setText(message);
        action.setText(message);
        action.setEnabled(false);
        clear.setEnabled(false);
        progress.setVisibility(View.VISIBLE);
        progress.setIndeterminate(true);
    }
    private void ui(Runnable task) {
        runOnUiThread(()->{if (!isDestroyed() && !isFinishing()) task.run();});
    }
    private String error(Exception e) {
        if(e instanceof Release.Problem) return e.getMessage();
        return "无法完成更新，请检查网络、GitHub 访问和剩余空间。";
    }
    private void check() {
        boolean entered=field.getVisibility()==View.VISIBLE && field.length()>0;
        String value=entered?field.getText().toString().trim():token;
        if(value==null || !value.matches("github_pat_[a-zA-Z0-9_]+")) {
            field.setError("请使用 github_pat_ 开头的细粒度令牌");
            return;
        }
        saveFailed=false;
        boolean save=remember.isChecked();
        field.setText("");
        busy("正在检查更新…");
        worker.execute(()->{
            try {
                Release latest=Release.latest(getPackageName(),value);
                if (entered) {
                    store.clear();
                    if (save) try { store.save(value); } catch(Exception unavailable){ saveFailed=true; }
                }
                ui(()->{
                    token=value;
                    release=latest;
                    progress.setVisibility(View.GONE);
                    clear.setVisibility(View.VISIBLE);
                    clear.setEnabled(true);
                    String note=saveFailed?"\n未能保存授权，本次仍可使用。":"";
                    if (latest.code<=Release.versionCode(current)) {
                        status.setText("已是最新版本"+note);
                        setAction("重新检查",this::check);
                    } else {
                        status.setText("发现新版本 "+latest.version+"   ·   "+Formatter.formatFileSize(this,latest.bytes)+note);
                        setAction("下载并安装",this::install);
                    }
                });
            } catch(Exception e) { ui(()->setup(error(e))); }
        });
    }

    private void install() {
        if (Build.VERSION.SDK_INT>=26 && !getPackageManager().canRequestPackageInstalls()) {
            try {
                waiting=true;
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:"+getPackageName())));
            } catch(Exception e) {
                waiting=false;
                status.setText("请在系统设置中允许本应用安装未知应用，然后重试。");
            }
            return;
        }
        busy("正在下载…");
        progress.setIndeterminate(false);
        progress.setProgress(0);
        worker.execute(()->{
            try {
                release.download(this,token,p->ui(()->{
                    progress.setProgress(p);
                    status.setText(p==100?"正在验证安装包…":"正在下载  "+p+"%");
                }));
                ui(()->{
                    progress.setVisibility(View.GONE);
                    clear.setEnabled(true);
                    setAction("重新打开安装确认",this::install);
                    status.setText("已验证 "+release.version+"，请在系统窗口确认安装。");
                    if (!hasWindowFocus()) {
                        status.setText("安装包已验证，点击下方按钮继续安装。");
                        return;
                    }
                    Uri uri=Uri.parse("content://"+getPackageName()+".apkupdate/"+release.digest);
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,ApkProvider.MIME)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                    } catch(Exception e) { status.setText("系统无法打开安装包，请检查安装权限。"); }
                });
            } catch(Exception e) {
                ui(()->{
                    progress.setVisibility(View.GONE);
                    clear.setEnabled(true);
                    status.setText(error(e));
                    setAction("重试下载",this::install);
                });
            }
        });
    }
    @Override protected void onResume() {
        super.onResume();
        if(waiting && Build.VERSION.SDK_INT>=26) {
            waiting=false;
            if(getPackageManager().canRequestPackageInstalls()) install();
            else status.setText("安装权限未开启，点击下方按钮可重新授权。");
        }
    }
    @Override protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
