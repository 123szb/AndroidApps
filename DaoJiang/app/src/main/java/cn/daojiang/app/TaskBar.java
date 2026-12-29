package cn.daojiang.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Keep the controls stationary even when the status changes every second. */
@android.annotation.SuppressLint("ViewConstructor") // Programmatic overlay, never inflated from XML.
final class TaskBar extends LinearLayout {
    private final TextView status;
    private final Button pause,check;

    TaskBar(Context context,Runnable togglePause,Runnable checkNow,Runnable stop){
        super(context);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(dp(8),dp(3),dp(4),dp(3));
        int base=Edition.INTERNATIONAL?0xff144a86:0xff074d45;
        setBackground(round(base,16));
        status=new TextView(context);
        status.setGravity(Gravity.CENTER);
        status.setTextColor(Color.WHITE);
        status.setTextSize(13);
        status.setMaxLines(1);
        status.setEllipsize(TextUtils.TruncateAt.END);
        status.setFontFeatureSettings("tnum");
        addView(status,new LayoutParams(0,dp(36),1));
        pause=action("暂停",54,0x25ffffff,Color.WHITE,togglePause);
        check=action("立即检查",82,Edition.INTERNATIONAL?0xffd8efff:0xffc9f9e7,base,checkNow);
        action("停止",54,0xffffe1df,0xff8f2520,stop);
        render("",false,false,false);
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable round(int color,int radius){
        GradientDrawable shape=new GradientDrawable();
        shape.setCornerRadius(dp(radius));
        shape.setColor(color);
        return shape;
    }
    private Button action(String name,int width,int fill,int ink,Runnable click){
        Button button=new Button(getContext(),null,0);
        button.setText(name);
        button.setTextColor(ink);
        button.setGravity(Gravity.CENTER);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setMaxLines(1);
        button.setPadding(0,0,0,0);
        button.setAutoSizeTextTypeUniformWithConfiguration(11,15,1,TypedValue.COMPLEX_UNIT_DIP);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x35000000),round(fill,12),null));
        if(click!=null)button.setOnClickListener(v->click.run());
        else{button.setClickable(false);button.setFocusable(false);}
        LayoutParams params=new LayoutParams(dp(width),dp(36));
        params.setMarginStart(dp(4));
        addView(button,params);
        return button;
    }
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int width=resolveSize(dp(336),widthSpec);
        super.onMeasure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.EXACTLY),heightSpec);
    }
    void render(String label,boolean paused,boolean pausePending,boolean canCheck){
        status.setText(TextUtils.isEmpty(label)?Edition.SERVER:label);
        String text=paused?"继续":"暂停";
        if(!text.contentEquals(pause.getText()))pause.setText(text);
        pause.setEnabled(!pausePending);
        pause.setAlpha(pausePending?.55f:1f);
        check.setEnabled(canCheck&&!pausePending);
        check.setAlpha(check.isEnabled()?1f:.55f);
    }
}
