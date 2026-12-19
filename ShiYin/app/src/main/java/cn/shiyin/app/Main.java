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
    boolean likedOnly;
    Bundle positions=new Bundle();
    int checkId;
    String shownVersion="";
    boolean resumed;
    String query="";
    EditText search;
    TextView count,empty;
    final List<Library.Track> visible=new ArrayList<>();
    List<Library.Track> tracks=Collections.emptyList();
    Songs songs;
    ListView list;
    int playerRevision;
    SeekBar seek;
    final Handler handler=new Handler(Looper.getMainLooper());
    final Runnable refresh=new Runnable(){
        public void run(){
            if(running!=Capture.active){rememberPosition();draw();}
            else if(generation!=Capture.changed)reload();
            else if(playerRevision!=Playback.revision())refreshRows();
            if(!trash&&!likedOnly)status.setText(Capture.status);
            if(seek!=null&&!seek.isPressed())seek.setProgress(Playback.position());
            handler.postDelayed(this,400);
        }
    };
    public void onCreate(Bundle state){
        super.onCreate(state);
        db=new Library(this);
        trash=state!=null&&state.getBoolean("trash");
        if(state!=null){
            likedOnly=state.getBoolean("liked");
            positions=state.getBundle("positions");
            if(positions==null)positions=new Bundle();
            shownVersion=state.getString("shownVersion","");
        }
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
    }
    public void onSaveInstanceState(Bundle b){
        rememberPosition();
        super.onSaveInstanceState(b);
        b.putBoolean("trash",trash);b.putBoolean("liked",likedOnly);
        b.putBundle("positions",positions);b.putString("shownVersion",shownVersion);
    }
    @Override public void onStart(){
        super.onStart();
        int request=++checkId;
        cn.androidapps.update.Updates.checkQuietly(this,version->{
            if(request!=checkId||!resumed||Capture.active||shownVersion.equals(version))return;
            shownVersion=version;
            new AlertDialog.Builder(this).setTitle("拾音 "+version+" 可更新")
                .setMessage("新版本已发布，是否前往更新？")
                .setNegativeButton("稍后",null)
                .setPositiveButton("查看更新",(d,i)->startActivity(new Intent(this,cn.androidapps.update.Updates.class)))
                .show();
        });
    }
    public void onResume(){super.onResume();resumed=true;draw();refresh.run();}
    public void onPause(){resumed=false;rememberPosition();handler.removeCallbacks(refresh);super.onPause();}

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

    String pageKey(){return trash?"trash":likedOnly?"favorites":"library";}
    void rememberPosition(){
        if(list==null)return;
        String key=pageKey();
        positions.putString(key,query);
        int first=list.getFirstVisiblePosition();
        if(list.getChildCount()>0&&first>=0&&first<visible.size()){
            positions.putLong(key+"Id",visible.get(first).id());
            positions.putInt(key+"Index",first);
            positions.putInt(key+"Offset",list.getChildAt(0).getTop()-list.getPaddingTop());
        }else if(visible.isEmpty()){
            positions.remove(key+"Id");
        }
    }
    void restorePosition(){
        String key=pageKey();
        if(visible.isEmpty()||!positions.containsKey(key+"Id"))return;
        long id=positions.getLong(key+"Id");
        int index=Math.min(positions.getInt(key+"Index"),visible.size()-1);
        for(int i=0;i<visible.size();i++){
            if(visible.get(i).id()==id){index=i;break;}
        }
        list.setSelectionFromTop(index,positions.getInt(key+"Offset"));
    }
    void switchPage(boolean favorites,boolean bin){
        rememberPosition();
        getSystemService(android.view.inputmethod.InputMethodManager.class)
            .hideSoftInputFromWindow(page.getWindowToken(),0);
        likedOnly=favorites;trash=bin;
        draw();
    }
    Runnable removeBack;
    @android.annotation.TargetApi(33)
    private void updateBack(){
        if(removeBack!=null){removeBack.run();removeBack=null;}
        if(trash||likedOnly){
            android.window.OnBackInvokedCallback back=()->switchPage(false,false);
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,back);
            removeBack=()->getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(back);
        }
    }
    // Earlier Android versions dispatch back through Activity.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Override public void onBackPressed(){
        if(trash||likedOnly)switchPage(false,false);
        else super.onBackPressed();
    }
    void draw(){
        query=positions.getString(pageKey(),"");
        if(Build.VERSION.SDK_INT>=33)updateBack();
        running=Capture.active;seek=null;
        page=new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xfff2f7f4);
        page.setFocusableInTouchMode(true);
        page.setPadding(dp(16),dp(4),dp(16),0);
        if(Build.VERSION.SDK_INT>=30)page.setOnApplyWindowInsetsListener((v,i)->{
            Insets a=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(a.left+dp(16),a.top+dp(4),a.right+dp(16),a.bottom);return i;
        });
        LinearLayout top=box(page,true,0,0);
        label(top,trash?"回收站":likedOnly?"我喜欢":"拾音",24,INK,true);
        if(trash||likedOnly)button(top,"返回音乐库",WHITE,GREEN,()->switchPage(false,false));
        else {
            cn.androidapps.update.Updates.add(this,top,GREEN);
            button(top,"回收站",WHITE,MUTED,()->switchPage(false,true));
        }
        if(!trash){
            LinearLayout bar=box(page,true,WHITE,0);
            search=new EditText(this);
            search.setBackground(null);search.setSingleLine(true);
            search.setHint(likedOnly?"搜索喜欢的歌曲或歌手":"搜索歌曲或歌手");
            search.setTextSize(16);search.setTextColor(INK);search.setHintTextColor(MUTED);
            search.setPadding(dp(16),0,0,0);
            search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
            search.setText(query);search.setSelection(query.length());
            bar.addView(search,new LinearLayout.LayoutParams(0,dp(48),1));
            TextView clear=button(bar,"×",0,MUTED,()->search.setText(""));
            clear.setTextSize(22);clear.setContentDescription("清除搜索");
            clear.setVisibility(query.isEmpty()?View.INVISIBLE:View.VISIBLE);
            search.addTextChangedListener(new android.text.TextWatcher(){
                public void beforeTextChanged(CharSequence s,int a,int b,int c){}
                public void onTextChanged(CharSequence s,int a,int b,int c){}
                public void afterTextChanged(android.text.Editable s){
                    query=s.toString();
                    clear.setVisibility(query.isEmpty()?View.INVISIBLE:View.VISIBLE);
                    filter();list.setSelection(0);
                }
            });
        }
        if(!trash&&!likedOnly){
            LinearLayout card=box(page,true,GREEN,6);
            LinearLayout info=new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);info.setPadding(dp(8),0,dp(4),0);
            card.addView(info,new LinearLayout.LayoutParams(0,-2,1));
            label(info,running?"正在采集":"手机内录",15,WHITE,false).setPadding(0,0,0,0);
            status=label(info,Capture.status,12,SOFT,false);
            status.setPadding(0,0,0,0);status.setMaxLines(2);
            status.setEllipsize(android.text.TextUtils.TruncateAt.END);
            button(card,running?"暂停并保存":"开始采集",SOFT,INK,()->{
                if(Capture.active){startService(new Intent(this,Capture.class).setAction("stop"));status.setText("正在保存…");}
                else begin();
            });
            if(!access()){
                LinearLayout help=box(page,true,0,0);
                button(help,"授权识别歌名",WHITE,GREEN,this::requestSongAccess);
                button(help,"找不到拾音？",0,MUTED,this::accessHelp);
            }
        }
        LinearLayout heading=box(page,true,0,0);
        count=label(heading,"",16,INK,true);
        count.setTypeface(Typeface.DEFAULT_BOLD);
        if(!trash&&!likedOnly)button(heading,"我喜欢",0xfffce4e8,0xffaa2946,()->switchPage(true,false));
        if(trash)button(heading,"清空回收站",WHITE,0xffab3737,()->{if(!tracks.isEmpty())erase(tracks);});
        list=new ListView(this);
        list.setDivider(new ColorDrawable(Color.TRANSPARENT));list.setDividerHeight(dp(6));
        list.setPadding(0,0,0,dp(16));
        list.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        songs=new Songs();list.setAdapter(songs);
        LinearLayout.LayoutParams listParams=new LinearLayout.LayoutParams(-1,0,1);
        listParams.topMargin=dp(8);
        page.addView(list,listParams);
        empty=label(page,"",15,MUTED,false);
        empty.setPadding(dp(8),dp(24),dp(8),0);
        list.setEmptyView(empty);
        setContentView(page);
        reload();
        restorePosition();
    }
    void reload(){
        generation=Capture.changed;tracks=db.list(trash);filter();
    }
    void filter(){
        visible.clear();
        for(var t:tracks)if((!likedOnly||t.liked())&&t.matches(query))visible.add(t);
        count.setText((trash?"已删除":query.trim().isEmpty()?(likedOnly?"喜欢的歌曲":"音乐库"):"搜索结果")+"  ·  "+visible.size()+" 首");
        empty.setText(!query.trim().isEmpty()?"没有匹配的歌曲，试试其他歌名或歌手。":
            trash?"回收站是空的":likedOnly?"点歌曲旁的爱心，就能在这里找到它。":"还没有录音。开始采集后播放音乐，点击「暂停并保存」加入音乐库。");
        refreshRows();
    }
    void refreshRows(){
        playerRevision=Playback.revision();seek=null;songs.notifyDataSetChanged();
    }
    final class Songs extends BaseAdapter {
        public int getCount(){return visible.size();}
        public Library.Track getItem(int i){return visible.get(i);}
        public long getItemId(int i){return getItem(i).id();}
        public boolean hasStableIds(){return true;}
        public View getView(int i,View recycled,ViewGroup parent){
            SongRow row=recycled instanceof SongRow?(SongRow)recycled:new SongRow();
            row.bind(getItem(i));
            return row;
        }
    }
    final class SongRow extends LinearLayout {
        final TextView title,detail,pause;
        final ImageButton heart;
        final SeekBar progress;
        Library.Track track;
        SongRow(){
            super(Main.this);
            setOrientation(VERTICAL);setPadding(dp(14),dp(5),dp(4),dp(5));
            LinearLayout row=box(this,true,0,0);
            ((LayoutParams)row.getLayoutParams()).topMargin=0;
            LinearLayout info=new LinearLayout(Main.this);
            info.setOrientation(VERTICAL);
            row.addView(info,new LayoutParams(0,-2,1));
            title=label(info,"",16,INK,false);title.setTypeface(Typeface.DEFAULT_BOLD);
            detail=label(info,"",12,MUTED,false);
            for(TextView line:new TextView[]{title,detail}){
                line.setSingleLine(true);line.setEllipsize(android.text.TextUtils.TruncateAt.END);
                line.setPadding(0,0,0,0);
            }
            setOnClickListener(v->play());
            pause=button(row,"暂停",SOFT,GREEN,this::play);
            pause.setPadding(dp(9),0,dp(9),0);
            heart=new ImageButton(Main.this);
            heart.setBackgroundColor(Color.TRANSPARENT);
            row.addView(heart,new LayoutParams(dp(48),dp(48)));
            heart.setOnClickListener(v->{db.favorite(track);reload();});
            TextView more=button(row,"•••",0,MUTED,()->menu(track));
            more.setContentDescription("管理歌曲");
            more.setPadding(0,0,0,0);more.setWidth(dp(48));
            progress=new SeekBar(Main.this);addView(progress);
            progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar s,int pos,boolean user){if(user)Playback.seek(track.id(),pos);}
                public void onStartTrackingTouch(SeekBar s){}
                public void onStopTrackingTouch(SeekBar s){}
            });
        }
        void play(){Playback.select(Main.this,track.id(),trash,likedOnly,query);}
        void bind(Library.Track t){
            track=t;
            boolean selected=Playback.id()==t.id();
            setBackground(fill(selected?0xffdeefe7:WHITE,16));
            title.setText(t.title());
            detail.setText(t.artist()+"   ·   "+String.format(Locale.ROOT,"%02d:%02d",t.ms()/60000,t.ms()/1000%60));
            heart.setVisibility(trash?GONE:VISIBLE);
            heart.setImageResource(t.liked()?R.drawable.liked:R.drawable.heart);
            heart.setContentDescription((t.liked()?"取消喜欢 ":"喜欢 ")+t.title());
            pause.setVisibility(selected?VISIBLE:GONE);
            pause.setText(Playback.playing()?"暂停":"继续");
            progress.setVisibility(selected?VISIBLE:GONE);
            if(seek==progress)seek=null;
            if(selected){
                seek=progress;progress.setMax((int)t.ms());progress.setProgress(Playback.position());
            }
        }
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
            if(i==0){if(Playback.id()==t.id())Playback.stopPlayback();db.move(t,!trash);reload();}
            else if(trash)erase(Collections.singletonList(t));
            else{
                EditText input=new EditText(this);input.setText(t.title());
                new AlertDialog.Builder(this).setTitle("重命名").setView(input).setNegativeButton("取消",null).setPositiveButton("保存",(a,b)->{
                    String name=input.getText().toString().trim();if(!name.isEmpty())db.rename(t,name);reload();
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
                reload();
            }).show();
    }
}
