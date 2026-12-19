package cn.androidapps.update;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.format.Formatter;
import android.view.*;
import android.widget.*;
import java.util.concurrent.*;

public final class Updates extends Activity {
    /** Opt-in foreground check. Only the manual screen reports errors. */
    public static void checkQuietly(Activity owner,java.util.function.Consumer<String> notifyNewer) {
        android.content.Context app=owner.getApplicationContext();
        new Thread(()->{
            try {
                String pkg=app.getPackageName();
                long installed=Release.versionCode(app.getPackageManager().getPackageInfo(pkg,0));
                Release latest=Release.latest(pkg);
                if(latest.code>installed)owner.runOnUiThread(()->{
                    if(!owner.isFinishing()&&!owner.isDestroyed())notifyNewer.accept(latest.version);
                });
            }catch(Exception ignored){ /* The release may be unavailable. */ }
        },"CheckRelease").start();
    }
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private TextView status;
    private Button action;
    private ProgressBar progress;
    private PackageInfo current;
    private Release release;
    private boolean waiting;

    public static void add(Activity a,LinearLayout parent,int color) {
        // Discard any credentials saved by older versions without reading them.
        a.deleteSharedPreferences("androidapps-release-read");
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
        action=button(page,"检查更新",this::check);
        action.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff265ab1));
        action.setTextColor(0xffffffff);
        label(page,"更新源  ·  123szb/AndroidApps\n仅下载当前应用的完整 APK。验证通过后由系统确认安装，请先保存正在进行的任务。",14);
        check();
    }
    private void setAction(String name,Runnable task) {
        action.setText(name);
        action.setEnabled(true);
        action.setOnClickListener(v->task.run());
    }
    private void busy(String message) {
        status.setText(message);
        action.setText(message);
        action.setEnabled(false);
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
        busy("正在检查更新…");
        worker.execute(()->{
            try {
                Release latest=Release.latest(getPackageName());
                ui(()->{
                    release=latest;
                    progress.setVisibility(View.GONE);
                    if (latest.code<=Release.versionCode(current)) {
                        status.setText("已是最新版本");
                        setAction("重新检查",this::check);
                    } else {
                        status.setText("发现新版本 "+latest.version+"   ·   "+Formatter.formatFileSize(this,latest.bytes));
                        setAction("下载并安装",this::install);
                    }
                });
            } catch(Exception e) { ui(()->{
                progress.setVisibility(View.GONE);
                status.setText(error(e));
                setAction("重新检查",this::check);
            }); }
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
                release.download(this,p->ui(()->{
                    progress.setProgress(p);
                    status.setText(p==100?"正在验证安装包…":"正在下载  "+p+"%");
                }));
                ui(()->{
                    progress.setVisibility(View.GONE);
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
