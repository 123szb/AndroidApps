package cn.qingluo.pilot;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Build;
import android.os.Bundle;
import android.view.*;
import android.widget.*;

abstract class Ui extends Activity {
    static final int BG=0xfff3f7f8, PAPER=0xffffffff, INK=0xff142f38, SUB=0xff526b74,
            GREEN=0xff007568, MINT=0xffdef5ed, LINE=0xffe4ebed, ORANGE=0xffbd5b27;
    LinearLayout page;
    int dp(float n) {return Math.round(getResources().getDisplayMetrics().density*n);}

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        page=box(true);
        FrameLayout inset=new FrameLayout(this);
        inset.addView(page,new FrameLayout.LayoutParams(Math.min(dp(520), getResources().getDisplayMetrics().widthPixels),-1,Gravity.CENTER_HORIZONTAL));
        inset.setOnApplyWindowInsetsListener((v,i)-> {
            int top=i.getSystemWindowInsetTop(), bottom=i.getSystemWindowInsetBottom();
            int left=i.getSystemWindowInsetLeft(), right=i.getSystemWindowInsetRight();
            if(Build.VERSION.SDK_INT>=30){
                Insets bars=i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                top=bars.top;bottom=bars.bottom;left=bars.left;right=bars.right;
            }
            v.setPadding(left,top,right,bottom);return i;
        });
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        else getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        setContentView(inset);
    }

    LinearLayout box(boolean vertical) {
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        l.setGravity(vertical?Gravity.START:Gravity.CENTER_VERTICAL);
        l.setBaselineAligned(false);
        return l;
    }
    <T extends View> T put(LinearLayout l,T v,int w,int h,float weight) {
        l.addView(v,new LinearLayout.LayoutParams(w>0?dp(w):w,h>0?dp(h):h,weight));return v;
    }
    void pad(View v,int h,int a){v.setPadding(dp(h),dp(a),dp(h),dp(a));}
    void gap(LinearLayout l,int n) {
        boolean column=l.getOrientation()==LinearLayout.VERTICAL;
        put(l,new Space(this),column?1:n,column?n:1,0);
    }
    TextView text(String s,int size,int color,boolean bold) {
        TextView v=new TextView(this);
        v.setIncludeFontPadding(false);
        v.setTextSize(size);v.setTextColor(color);v.setText(s);
        if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        return v;
    }
    TextView line(LinearLayout l,String s,int size,int color,boolean bold){
        return put(l,text(s,size,color,bold),-1,-2,0);
    }
    GradientDrawable shape(int color,int radius) {
        GradientDrawable g=new GradientDrawable();
        g.setColor(color);g.setCornerRadius(dp(radius));return g;
    }
    void tap(View v,View.OnClickListener action) {
        v.setOnClickListener(action);
        v.setFocusable(true);
        v.setForeground(new RippleDrawable(ColorStateList.valueOf(0x2200615a),null,shape(PAPER,15)));
    }
    TextView button(String label,int fill,int color,View.OnClickListener click) {
        TextView v=text(label,16,color,true);
        v.setBackground(shape(fill,17));v.setGravity(Gravity.CENTER);
        v.setMinHeight(dp(52));pad(v,14,13);tap(v,click);return v;
    }
    void divider(LinearLayout parent,int start) {
        View rule=put(parent,new View(this),-1,1,0);
        ((LinearLayout.LayoutParams)rule.getLayoutParams()).setMarginStart(dp(start));
        rule.setBackgroundColor(LINE);
    }
    ScrollView scroll(LinearLayout l) {
        ScrollView s=new ScrollView(this);
        s.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        s.setVerticalScrollBarEnabled(false);
        s.addView(l,new ScrollView.LayoutParams(-1,-2));
        return s;
    }

    class Sheet extends Dialog {
        final LinearLayout body=box(true);
        Sheet(String title) {
            super(Ui.this);
            requestWindowFeature(Window.FEATURE_NO_TITLE);
            getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            getWindow().setGravity(Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
            getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            LinearLayout all=box(true);all.setBackground(shape(PAPER,26));
            all.setPadding(dp(22),dp(14),dp(22),dp(20));
            LinearLayout header=put(all,box(false),-1,-2,0);
            put(header,text(title,21,INK,true),0,-2,1);
            View close=put(header,new Icon(Ui.this,"close",SUB),44,44,0);
            close.setContentDescription("关闭");tap(close,v->dismiss());
            gap(all,10);
            put(all,scroll(body),-1,-2,1);
            setContentView(all);
        }
        TextView note(String s){
            TextView v=line(body,s,14,SUB,false);
            v.setLineSpacing(dp(3),1);
            gap(body,14);
            return v;
        }
        void action(String s,View.OnClickListener click){
            gap(body,5);put(body,button(s,GREEN,PAPER,click),-1,-2,0);
        }
        @Override public void show(){
            super.show();
            getWindow().setLayout(Math.min(dp(508),getResources().getDisplayMetrics().widthPixels-dp(18)),-2);
        }
    }

    static class Icon extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final String type;int tint;
        Icon(Context c){this(c,"right",INK);}
        private static final float[] RIGHT={9,6,15,12,15,12,9,18};
        private static final float[] BACK={19,12,5,12,5,12,12,5,5,12,12,19};
        private static final float[] CLOSE={6,6,18,18,6,18,18,6};
        private static final float[] TUNE={3,7,7,7,13,7,21,7,21,17,17,17,11,17,3,17};
        private static final float[] FAST={5,6,11,12,11,12,5,18,13,6,19,12,19,12,13,18};
        private static final float[] CHART={5,19,5,13,12,19,12,5,19,19,19,9};
        Icon(Context c,String t,int col){super(c);type=t;tint=col;}
        @Override protected void onDraw(Canvas c){
            float scale=Math.min(getWidth(),getHeight())/24f;
            if(type.equals("close")||type.equals("back"))scale*=0.55f;
            c.translate(getWidth()/2f-scale*12,getHeight()/2f-scale*12);c.scale(scale,scale);
            p.setColor(tint);p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.85f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            switch(type){
                case "right" -> c.drawLines(RIGHT,p);
                case "back" -> c.drawLines(BACK,p);
                case "close" -> c.drawLines(CLOSE,p);
                case "wifi" -> {
                    c.drawArc(0,5,24,29,226,88,false,p);
                    c.drawArc(4,9,20,25,222,96,false,p);
                    c.drawArc(8,13,16,21,220,100,false,p);
                    c.drawCircle(12,18,0.65f,p);
                }
                case "grid" -> {
                    for(int x=4;x<=14;x+=10)for(int y=4;y<=14;y+=10)c.drawRoundRect(x,y,x+6,y+6,1.5f,1.5f,p);
                }
                case "limit" -> {
                    c.drawArc(3,4,21,22,144,252,false,p);
                    c.drawLine(12,13,17,8,p);c.drawCircle(12,13,1,p);c.drawLine(6,19,18,19,p);
                }
                case "tune" -> {
                    c.drawLines(TUNE,p);
                    c.drawCircle(10,7,2.7f,p);c.drawCircle(14,17,2.7f,p);
                }
                case "lock" -> {
                    c.drawRoundRect(5,10,19,21,3,3,p);c.drawArc(8,3,16,13,180,180,false,p);
                    c.drawLine(8,8,8,10,p);c.drawLine(16,8,16,10,p);c.drawLine(12,14,12,17,p);
                }
                case "fast" -> c.drawLines(FAST,p);
                case "chart" -> {p.setStrokeWidth(2.8f);c.drawLines(CHART,p);}
                case "power" -> {p.setStrokeWidth(2.3f);c.drawArc(3,3,21,21,-53,286,false,p);c.drawLine(12,2,12,11,p);}
            }
        }
    }
}
