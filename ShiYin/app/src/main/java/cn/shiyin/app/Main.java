package cn.shiyin.app;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;
import static android.Manifest.permission.*;

public class Main extends Activity {
    static final int INK=0xff163d37,GREEN=0xff086a56,SOFT=0xffdaf3e7,MUTED=0xff536e68,WHITE=Color.WHITE;
    Library db;
    boolean trash,running;
    int generation;
    TextView status;
    LinearLayout page;
    ScrollView previous;
    int playerRevision;
    SeekBar seek;
    final Handler handler=new Handler(Looper.getMainLooper());
    final Runnable refresh=new Runnable(){
        public void run(){
            if(playerRevision!=Playback.revision()||generation!=Capture.changed||running!=Capture.active)draw();
            if(!trash)status.setText(Capture.status);
            if(seek!=null&&!seek.isPressed())seek.setProgress(Playback.position());
            handler.postDelayed(this,400);
        }
    };
    public void onCreate(Bundle state){
        super.onCreate(state);
        db=new Library(this);
        trash=state!=null&&state.getBoolean("trash");
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
    }
    public void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putBoolean("trash",trash);}
    public void onResume(){super.onResume();draw();refresh.run();}
    public void onPause(){handler.removeCallbacks(refresh);super.onPause();}

    public void onDestroy(){db.close();super.onDestroy();}
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    GradientDrawable fill(int color,int r){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(r));return d;
    }
    LinearLayout box(LinearLayout parent,boolean horizontal,int bg,int pad){
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(dp(pad),dp(pad),dp(pad),dp(pad));l.setBackground(fill(bg,22));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=dp(10);parent.addView(l,lp);return l;
    }
    TextView label(LinearLayout l,String s,int size,int color,boolean grow){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        if(size>=18)t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0,dp(4),0,dp(4));
        l.addView(t,grow?new LinearLayout.LayoutParams(0,-2,1):new LinearLayout.LayoutParams(-2,-2));return t;
    }
    TextView button(LinearLayout l,String s,int bg,int fg,Runnable action){
        TextView t=label(l,s,15,fg,false);
        t.setBackground(fill(bg,24));t.setGravity(Gravity.CENTER);t.setMinHeight(dp(48));
        t.setPadding(dp(15),dp(8),dp(15),dp(8));t.setOnClickListener(v->action.run());return t;
    }
    boolean access(){return getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(new ComponentName(this,Listener.class));}
    boolean openSettings(Intent intent){
        try {
            startActivity(intent);
            return true;
        } catch(ActivityNotFoundException | SecurityException e){
            return false;
        }
    }
    void requestSongAccess(){
        if(Build.VERSION.SDK_INT>=30){
            ComponentName listener=new ComponentName(this,Listener.class);
            Intent detail=new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,listener.flattenToString());
            if(openSettings(detail))return;
        }
        openListenerList();
    }
    void openListenerList(){
        if(!openSettings(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)))
            toast("请在系统设置搜索「通知使用权」，选择拾音");
    }
    void accessHelp(){
        new AlertDialog.Builder(this)
            .setTitle("找不到拾音？")
            .setMessage("请在通知使用权里选择「拾音」，酷狗的开关无需修改。若系统明确提示设置受限，可在核实安装来源后，查看拾音应用信息右上角菜单里的「允许受限设置」。\n\n也可以暂时跳过，按静音分段录制。")
            .setPositiveButton("拾音应用信息",(d,i)->{
                if(!openSettings(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:"+getPackageName()))))toast("请长按拾音图标，进入应用信息");
            })
            .setNeutralButton("通知使用权列表",(d,i)->openListenerList())
            .setNegativeButton("关闭",null).show();
    }
    void draw(){
        playerRevision=Playback.revision();running=Capture.active;generation=Capture.changed;seek=null;
        ScrollView scroll=new ScrollView(this);
        scroll.setBackgroundColor(0xfff2f7f4);
        if(Build.VERSION.SDK_INT>=30)scroll.setOnApplyWindowInsetsListener((v,i)->{
            android.graphics.Insets a=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(a.left,a.top,a.right,a.bottom);return i;
        });
        page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);page.setPadding(dp(18),dp(12),dp(18),dp(30));scroll.addView(page);
        LinearLayout top=box(page,true,0,0);
        label(top,trash?"回收站":"拾音",30,INK,true);
        if(!trash) cn.androidapps.update.Updates.add(this,top,GREEN);
        button(top,trash?"返回音乐库":"回收站",WHITE,GREEN,()->{trash=!trash;previous=null;draw();});
        var rows=db.list(trash);
        if(!trash){
            LinearLayout card=box(page,false,GREEN,20);
            label(card,running?"●   正在采集":"♫   手机内录",21,WHITE,false);
            status=label(card,Capture.status,15,SOFT,false);
            LinearLayout actions=box(card,true,0,0);
            button(actions,running?"暂停并保存":"开始采集",SOFT,INK,()->{
                if(Capture.active){startService(new Intent(this,Capture.class).setAction("stop"));status.setText("正在保存…");}
                else begin();
            });
            if(!access())button(actions,"授权识别歌名",0,WHITE,this::requestSongAccess);
            label(page,access()?"已启用歌名识别 · 请只播放一个音源":"开启通知使用权可按歌名分曲，未授权时按长静音分段。",13,MUTED,false);
            if(!access())button(page,"找不到拾音？",WHITE,GREEN,this::accessHelp);
            label(page,"仅录允许采集的媒体声音，不使用麦克风。",13,MUTED,false);
        }else{
            label(page,"这里的录音仍占用空间，可随时恢复。",14,MUTED,false);
            if(!rows.isEmpty())button(page,"清空回收站",WHITE,0xffab3737,()->erase(rows));
        }
        LinearLayout heading=box(page,true,0,0);
        label(heading,trash?"已删除":"我的音乐",21,INK,true);
        label(heading,rows.size()+" 首",14,MUTED,false);
        if(rows.isEmpty()){
            LinearLayout empty=box(page,false,WHITE,20);
            label(empty,trash?"回收站是空的":"还没有录音",18,INK,false);
            if(!trash)label(empty,"开始采集后，切换到酷狗播放音乐。回来点「暂停并保存」，就能在这里试听。",15,MUTED,false);
        }
        for(var t:rows){
            boolean selected=Playback.id()==t.id();
            LinearLayout card=box(page,false,selected?0xffe2f3eb:WHITE,0);
            card.setPadding(dp(6),dp(4),dp(6),dp(4));
            ((LinearLayout.LayoutParams)card.getLayoutParams()).topMargin=dp(6);
            LinearLayout row=box(card,true,0,0);
            ((LinearLayout.LayoutParams)row.getLayoutParams()).topMargin=0;
            TextView control=button(row,selected?(Playback.playing()?"暂停":"继续"):"播放",
                selected?GREEN:SOFT,selected?WHITE:GREEN,()->Playback.select(this,t.id(),trash));
            control.setPadding(dp(10),0,dp(10),0);
            LinearLayout info=new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setPadding(dp(10),0,0,0);
            row.addView(info,new LinearLayout.LayoutParams(0,-2,1));
            TextView name=label(info,t.title(),16,INK,false);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            TextView detail=label(info,t.artist()+"   ·   "+String.format(Locale.ROOT,"%02d:%02d",t.ms()/60000,t.ms()/1000%60),12,MUTED,false);
            for(TextView line:new TextView[]{name,detail}){
                line.setSingleLine(true);line.setEllipsize(android.text.TextUtils.TruncateAt.END);
                line.setPadding(0,0,0,0);
            }
            button(row,"•••",0,GREEN,()->menu(t)).setContentDescription("管理 "+t.title());
            if(selected){
                seek=new SeekBar(this);seek.setMax((int)t.ms());
                seek.setProgress(Playback.position());
                seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                    public void onProgressChanged(SeekBar s,int pos,boolean user){if(user)Playback.seek(t.id(),pos);}
                    public void onStartTrackingTouch(SeekBar s){}
                    public void onStopTrackingTouch(SeekBar s){}
                });card.addView(seek);
            }
        }
        int offset=previous==null?0:previous.getScrollY();
        previous=scroll;
        setContentView(scroll);
        scroll.post(()->scroll.scrollTo(0,offset));
    }
    void begin(){
        Playback.stopPlayback();
        if(checkSelfPermission(RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(Build.VERSION.SDK_INT>=33?new String[]{RECORD_AUDIO,POST_NOTIFICATIONS}:new String[]{RECORD_AUDIO},1);return;
        }
        startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(),2);
    }
    public void onRequestPermissionsResult(int code,String[] p,int[] result){
        super.onRequestPermissionsResult(code,p,result);
        if(code==1&&result.length>0&&result[0]==0)begin();
        else toast("系统内录需要录音权限");
    }
    protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code==2&&result==RESULT_OK&&data!=null)startForegroundService(new Intent(this,Capture.class).putExtra("token",data));
    }
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    void menu(Library.Track t){
        AlertDialog.Builder options=new AlertDialog.Builder(this).setTitle(t.title());
        if(Playback.id()==t.id())options.setNeutralButton("停止播放",(d,i)->Playback.stopPlayback());
        options.setItems(trash?new String[]{"恢复","永久删除"}:new String[]{"移到回收站","重命名"},(d,i)->{
            if(i==0){if(Playback.id()==t.id())Playback.stopPlayback();db.move(t,!trash);draw();}
            else if(trash)erase(Collections.singletonList(t));
            else{
                EditText input=new EditText(this);input.setText(t.title());
                new AlertDialog.Builder(this).setTitle("重命名").setView(input).setNegativeButton("取消",null).setPositiveButton("保存",(a,b)->{
                    String name=input.getText().toString().trim();if(!name.isEmpty())db.rename(t,name);draw();
                }).show();
            }
        }).show();
    }
    void erase(List<Library.Track> rows){
        new AlertDialog.Builder(this).setTitle("永久删除 "+rows.size()+" 首录音？").setMessage("音频文件将从本机移除，无法恢复。")
            .setNegativeButton("取消",null).setPositiveButton("永久删除",(d,i)->{
                for(var t:rows){
                    if(Playback.id()==t.id())Playback.stopPlayback();
                    if(!db.erase(t))toast("删除失败，已保留记录");
                }
                draw();
            }).show();
    }
}
