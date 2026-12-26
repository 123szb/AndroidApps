package cn.yaojing.app;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

final class VoiceSheet extends Kit implements Dictation.Listener {
    static final int MIC_REQUEST=78;
    private final Controls controls;
    private final LinearLayout sheet;
    private final TextView status,talk,insert;
    private final EditText draft;
    private final ProgressBar level;
    private Dictation session;
    private boolean pending,finishing,insertAfterStop;
    private String prefix="";

    VoiceSheet(Controls controls){
        super(controls.m);this.controls=controls;
        sheet=stack(false);sheet.setClickable(true);sheet.setBackground(box(0xfc161f31,20));
        sheet.setPadding(d(14),d(8),d(14),d(14));
        LinearLayout head=stack(true);row(sheet,head,40,0);
        head.addView(icon(3),d(22),d(22));
        TextView title=text("  语音输入",17,WHITE);title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title,new LinearLayout.LayoutParams(0,-1,1));
        TextView words=key("纠错词表",0,this::editWords);words.setTextColor(0xff77e6c8);
        head.addView(words,d(78),-1);
        TextView cancel=key("取消",0,controls::hide);head.addView(cancel,d(56),-1);

        status=text("准备中…",13,LIGHT);row(sheet,status,36,0);
        level=new ProgressBar(m,null,android.R.attr.progressBarStyleHorizontal);
        level.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff77e6c8));
        row(sheet,level,6,0);
        draft=new EditText(m);draft.setTextSize(17);draft.setTextColor(WHITE);
        draft.setHintTextColor(MUTED);draft.setHint("文字会出现在这里");
        draft.setBackground(box(BG,12));draft.setPadding(d(10),d(8),d(10),d(8));
        draft.setGravity(Gravity.TOP|Gravity.START);
        draft.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        draft.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI|EditorInfo.IME_FLAG_NO_FULLSCREEN|
                EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        draft.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        row(sheet,draft,86,7);
        LinearLayout actions=stack(true);row(sheet,actions,46,10);
        talk=key("开始说话",TILE,()->{if(session==null)request();else stop(false);});
        insert=key("输入电脑",BLUE,()->{if(session==null)send();else stop(true);});
        share(actions,talk,46,2);share(actions,insert,46,2);
    }
    void open(){
        int width=Math.min(d(440),m.getResources().getDisplayMetrics().widthPixels-d(24));
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(width,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        p.bottomMargin=d(12);
        controls.panel.addView(sheet,p);
        controls.panel.setOnApplyWindowInsetsListener((v,insets)->{
            int ime=android.os.Build.VERSION.SDK_INT>=30?insets.getInsets(WindowInsets.Type.ime()).bottom:
                    insets.getSystemWindowInsetBottom();
            int available=v.getHeight()-ime-d(24);
            // Keep the editor and action row above landscape keyboards.
            boolean compact=available<d(235);
            sheet.getChildAt(0).setVisibility(compact?View.GONE:View.VISIBLE);
            status.setVisibility(compact?View.GONE:View.VISIBLE);
            level.setVisibility(compact?View.GONE:View.VISIBLE);
            draft.getLayoutParams().height=Math.max(d(42),Math.min(d(86),available-d(compact?85:167)));
            sheet.setTranslationY(-ime);sheet.requestLayout();
            return insets;
        });
        sheet.requestApplyInsets();request();
    }
    private boolean current(){
        return m.controls==controls&&controls.voice==this&&m.link==controls.link&&!controls.link.closed;
    }
    private boolean allowed(){return m.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;}
    private void request(){
        if(!current()||session!=null||pending)return;
        m.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(sheet.getWindowToken(),0);
        if(!allowed()){
            status.setText("允许使用本机麦克风后即可说话");
            m.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},MIC_REQUEST);
        }else{pending=true;begin();}
    }
    void permissionResult(){
        if(!allowed()){status.setText("麦克风未授权，可在系统设置中允许");return;}
        pending=true;begin();
    }
    private void begin(){
        if(!pending||!current()||!m.hasWindowFocus()||session!=null)return;
        pending=false;finishing=false;insertAfterStop=false;
        prefix=draft.getText().toString();
        draft.clearFocus();draft.setFocusable(false);
        talk.setText("停止识别");talk.setTextColor(RED);
        status.setText("正在准备本机语音识别…");enableActions(false);
        session=new Dictation(m.getAssets(),this);session.start();
    }
    void windowFocus(boolean focus){
        if(focus){begin();return;}
        if(session!=null){
            session.cancel();session=null;
            idle("已暂停，点下方按钮可重新开始");
        }
    }
    void close(){
        pending=false;
        if(session!=null){session.cancel();session=null;}
    }
    private void enableActions(boolean enabled){
        for(TextView button:new TextView[]{talk,insert}){
            button.setEnabled(enabled);button.setAlpha(enabled?1f:0.55f);
        }
    }
    private void display(String partial){
        String text=prefix+partial;
        if(!text.contentEquals(draft.getText())){
            draft.setText(text);draft.setSelection(text.length());
        }
    }
    public void progress(Dictation source,String text,int seconds,int peak){
        if(source!=session||finishing||!current())return;
        enableActions(true);display(text);level.setProgress(peak);
        status.setText("本机识别中  ·  "+seconds+" / 60 秒   ·   停止后可修改");
    }
    private void stop(boolean send){
        finishing=true;insertAfterStop=send;enableActions(false);
        status.setText("正在识别最后几个字…");session.stop();
    }
    private void idle(String message){
        status.setText(message);level.setProgress(0);enableActions(true);
        draft.setFocusableInTouchMode(true);draft.setFocusable(true);
        talk.setText(draft.length()==0?"开始说话":"继续说话");talk.setTextColor(WHITE);
    }
    public void complete(Dictation source,String text,String error){
        if(source!=session||!current())return;
        session=null;display(VoiceWords.correct(text,m.prefs.getString("voiceWords",VoiceWords.DEFAULTS)));
        idle(error.isEmpty()?"可修改文字，输入电脑后不会自动按回车":error);
        if(insertAfterStop&&error.isEmpty())send();
    }
    private void editWords(){
        if(session!=null){
            Toast.makeText(m,"请先停止识别，再编辑纠错词表",Toast.LENGTH_SHORT).show();
            return;
        }
        EditText rules=new EditText(m);
        rules.setMinLines(2);rules.setMaxLines(5);rules.setTextSize(16);
        rules.setHint("错词=正确词");
        rules.setText(m.prefs.getString("voiceWords",VoiceWords.DEFAULTS));
        rules.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        rules.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(2048)});
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(m)
            .setTitle("语音纠错词表")
            .setMessage("每行写一组「错词=正确词」。只在本机生效。清空后保存可停用。")
            .setView(rules).setPositiveButton("保存",null).setNegativeButton("取消",null)
            .setNeutralButton("恢复默认",null).create();
        dialog.show();
        dialog.getButton(-3).setOnClickListener(v->rules.setText(VoiceWords.DEFAULTS));
        dialog.getButton(-1).setOnClickListener(v->{
            String value=rules.getText().toString().replace('＝','=').trim();
            if(!VoiceWords.valid(value)){rules.setError("请按「错词=正确词」填写，每项最多 32 字");return;}
            m.prefs.edit().putString("voiceWords",value).apply();
            dialog.dismiss();status.setText("已保存，下次识别时生效");
        });
    }
    private void send(){
        if(!current()||!m.hasWindowFocus())return;
        String text=draft.getText().toString().trim();
        if(text.isEmpty()){status.setText("请先说话或输入文字");return;}
        if(text.length()>2048){status.setText("文字超过 2048 字，请分段输入");return;}
        if(controls.link.typeText(text))controls.hide();
        else status.setText("连接繁忙，请稍后再试");
    }
}
