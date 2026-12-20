package cn.yaojing.app;

import android.graphics.Typeface;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.LinkedHashSet;

final class KeyboardSheet extends Kit {
    final Controls controls;
    final LinearLayout sheet, tabs, area;
    final LinkedHashSet<Integer> mods=new LinkedHashSet<>();
    final EditText input;
    KeyboardSheet(Controls c){
        super(c.m);controls=c;sheet=stack(false);tabs=stack(true);area=stack(false);
        input=new EditText(m);input.setSingleLine();input.setHint("用手机输入文字");input.setHintTextColor(MUTED);
        input.setTextColor(WHITE);input.setTextSize(16);
        input.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI|EditorInfo.IME_FLAG_NO_FULLSCREEN|EditorInfo.IME_ACTION_SEND);
        input.setOnEditorActionListener((v,id,e)->{
            if(id!=EditorInfo.IME_ACTION_SEND)return false;
            sendText();return true;
        });
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(200)});
    }
    void sendText(){
        String s=input.getText().toString();
        for(int j=0;j<s.length();j++)controls.link.send(7,s.charAt(j),0);
        input.setText("");
    }
    void open(){
        sheet.setBackground(box(0xfc101726,16));sheet.setClickable(true);
        sheet.setPadding(d(8),d(4),d(8),d(12));
        controls.panel.addView(sheet,place(-1,-2,Gravity.BOTTOM));
        row(sheet,tabs,44,0);row(sheet,area,-2,3);
        String[] titles={"输入法","快捷键","虚拟键盘"};
        for(int i=0;i<3;i++){
            int n=i;share(tabs,key(titles[i],0,()->select(n)),40,2);
        }
        TextView close=key("×",TILE,controls::hide);close.setContentDescription("关闭键盘");close.setTextSize(22);
        tabs.addView(close,d(42),d(38));select(1);
        controls.panel.setOnApplyWindowInsetsListener((v,insets)->{
            if(android.os.Build.VERSION.SDK_INT>=30){
                int height=insets.getInsets(WindowInsets.Type.ime()).bottom;
                sheet.setTranslationY(-height);
            }
            return insets;
        });
        sheet.requestApplyInsets();
    }
    void select(int index){
        InputMethodManager ime=m.getSystemService(InputMethodManager.class);
        if(index!=0)ime.hideSoftInputFromWindow(sheet.getWindowToken(),0);
        for(int j=0;j<3;j++)surface(tabs.getChildAt(j),index==j?BLUE:0,10);
        mods.clear();area.removeAllViews();
        if(index==0){
            LinearLayout line=stack(true);row(area,line,54,4);
            line.addView(input,new LinearLayout.LayoutParams(0,-1,1));
            line.addView(key("发送",BLUE,this::sendText),d(70),d(46));
            input.requestFocus();input.post(()->ime.showSoftInput(input,InputMethodManager.SHOW_IMPLICIT));
        }else if(index==1){
            String[][] names={{"复制","粘贴","剪切","全选"},{"撤销","重做","保存","查找"},{"切换窗口","开始","回车","退格"},{"Esc","Tab","上一页","下一页"}};
            int[][] keys={{17,67},{17,86},{17,88},{17,65},{17,90},{17,89},{17,83},{17,70},
                {18,9},{91},{13},{8},{27},{9},{33},{34}};
            int n=0;
            for(String[] line:names){
                LinearLayout group=stack(true);row(area,group,43,4);
                for(String s:line){int[] combo=keys[n++];share(group,key(s,TILE,()->controls.combo(combo)),43,2);}
            }
        }else{
            int h=Math.min(44,Math.max(28,(m.getResources().getConfiguration().screenHeightDp-86)/8));
            LinearLayout mod=stack(true);row(area,mod,h,3);
            String[] names={"Ctrl","Shift","Alt","Win"};
            int[] codes={17,16,18,91};
            for(int i=0;i<4;i++){
                int code=codes[i];TextView k=key(names[i],TILE,()->{});
                k.setOnClickListener(v->{
                    if(!mods.add(code))mods.remove(code);
                    surface(v,mods.contains(code)?BLUE:TILE,9);
                });share(mod,k,h,2);
            }
            String[] lines={"1234567890","QWERTYUIOP","ASDFGHJKL","ZXCVBNM"};
            for(String line:lines){
                LinearLayout group=stack(true);row(area,group,h,3);
                for(char ch:line.toCharArray())add(group,String.valueOf(ch),ch,h);
            }
            LinearLayout nav=stack(true);row(area,nav,h,3);
            String[] labels={"←","↑","↓","→","空格","退格","回车"};
            int[] keys={37,38,40,39,32,8,13};
            for(int j=0;j<keys.length;j++)add(nav,labels[j],keys[j],h);
        }
    }
    void add(LinearLayout group,String label,int code,int h){
        TextView v=key(label,TILE,()->{
            int[] combo=new int[mods.size()+1];int i=0;
            for(int mod:mods)combo[i++]=mod;combo[i]=code;controls.combo(combo);
            if(!mods.isEmpty())select(2);
        });
        v.setTypeface(Typeface.DEFAULT);v.setTextSize(14);share(group,v,h,1);
    }
}
