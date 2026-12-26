package cn.yaojing.app;

import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

class Kit {
    static final int WHITE=0xfff4f7ff, MUTED=0xffadbbd2, BLUE=0xff477bff, LIGHT=0xff91b8ff,
        TILE=0xff263349, BG=0xff101726, RED=0xffffa69f;
    final Main m;
    Kit(Main activity){m=activity;}
    int d(int n){return m.dp(n);}
    GradientDrawable box(int color,int radius){
        GradientDrawable shape=new GradientDrawable();shape.setColor(color);shape.setCornerRadius(d(radius));return shape;
    }
    void surface(View v,int color,int radius){
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x35cde4ff),box(color,radius),box(WHITE,radius)));
    }
    LinearLayout stack(boolean horizontal){
        LinearLayout v=new LinearLayout(m);v.setOrientation(horizontal?0:1);v.setGravity(Gravity.CENTER_VERTICAL);return v;
    }
    TextView text(String s,int size,int color){
        TextView t=new TextView(m);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        t.setGravity(Gravity.CENTER_VERTICAL);t.setIncludeFontPadding(false);return t;
    }
    TextView key(String title,int color,Runnable action){
        TextView v=text(title,14,WHITE);v.setGravity(Gravity.CENTER);v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setPadding(d(3),0,d(3),0);surface(v,color,11);v.setOnClickListener(x->action.run());return v;
    }
    void row(LinearLayout p, View child,int h,int top){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,h<0?h:d(h));lp.topMargin=d(top);p.addView(child,lp);
    }
    void share(LinearLayout p,View child,int h,int gap){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,d(h),1);lp.setMargins(d(gap),0,d(gap),0);p.addView(child,lp);
    }
    FrameLayout.LayoutParams place(int w,int h,int gravity){
        return new FrameLayout.LayoutParams(w<0?w:d(w),h<0?h:d(h),gravity);
    }
    View icon(int kind){
        return new View(m){
            final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c){
                c.scale(getWidth()/24f,getHeight()/24f);
                pen.setColor(WHITE);pen.setStyle(Paint.Style.STROKE);
                pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeWidth(1.65f);
                switch(kind){
                    case 0:
                        c.drawLine(3,7,7,7,pen);c.drawCircle(10,7,3,pen);c.drawLine(13,7,21,7,pen);
                        c.drawLine(3,17,12,17,pen);c.drawCircle(15,17,3,pen);c.drawLine(18,17,21,17,pen);break;
                    case 1:
                        c.drawRoundRect(1.5f,4,22.5f,20,3,3,pen);
                        for(int y=8;y<14;y+=4)for(int x=6;x<=18;x+=4)c.drawPoint(x,y,pen);
                        c.drawLine(8,16,16,16,pen);break;
                    case 2:
                        c.drawRoundRect(2,3,22,17,2,2,pen);c.drawLine(12,17,12,21,pen);c.drawLine(7,21,17,21,pen);break;
                    case 3:
                        c.drawRoundRect(8.5f,2,15.5f,14,3.5f,3.5f,pen);
                        c.drawArc(5,4,19,18,0,180,false,pen);
                        c.drawLine(12,18,12,22,pen);c.drawLine(9,22,15,22,pen);break;
                    case 4: case 5:
                        c.drawRoundRect(5,1,19,23,7,7,pen);c.drawLine(5,11,19,11,pen);c.drawLine(12,1,12,11,pen);
                        pen.setStyle(Paint.Style.FILL);pen.setColor(LIGHT);
                        c.drawRoundRect(kind==4?6:13,4,kind==4?11:18,10,2,2,pen);break;
                    case 6:
                        c.drawLine(8,6,12,2,pen);c.drawLine(12,2,16,6,pen);c.drawLine(8,18,12,22,pen);
                        c.drawLine(12,22,16,18,pen);c.drawRoundRect(10,9,14,15,2,2,pen);break;
                    default:
                        c.drawLine(14,6,8,12,pen);c.drawLine(8,12,14,18,pen);
                }
            }
        };
    }
}
