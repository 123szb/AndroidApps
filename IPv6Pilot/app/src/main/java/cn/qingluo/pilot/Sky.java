package cn.qingluo.pilot;

import android.content.Context;
import android.graphics.*;
import android.view.View;

final class Sky extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private static final int[][] STARS={{-70,-36},{-35,-60},{58,17},{24,52},{-24,43},{61,-34}};
    private LinearGradient sky;
    Sky(Context context){super(context);}
    private void poly(Canvas c,int color,float... xy){
        path.reset();path.moveTo(xy[0],xy[1]);
        for(int n=2;n<xy.length;n+=2)path.lineTo(xy[n],xy[n+1]);
        path.close();p.setStyle(Paint.Style.FILL);p.setColor(color);c.drawPath(path,p);
    }
    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
        sky=new LinearGradient(0,h,w,0,new int[]{0xff073643,0xff075659,0xff008578},null,Shader.TileMode.CLAMP);
    }
    @Override protected void onDraw(Canvas c) {
        int w=getWidth(),h=getHeight();
        p.setShader(sky);
        c.drawRect(0,0,w,h,p);p.setShader(null);
        c.save();
        float s=Math.min(w/350f,Math.min(h/193f, getResources().getDisplayMetrics().density));
        c.translate(w-101*s,68*s);c.scale(s,s);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(.8f);
        for(int r=50;r<210;r+=16){
            p.setColor(Color.argb(Math.max(4,63-r/3),105,241,212));
            c.drawCircle(0,0,r,p);
        }
        c.save();c.scale(.8f,.68f);c.rotate(-20);
        p.setColor(0x77a2fddc);p.setStrokeWidth(1.15f);
        c.drawOval(-98,-28,98,28,p);
        p.setStyle(Paint.Style.FILL);p.setColor(0xffffce75);
        c.drawCircle(-89,11,4.5f,p);c.drawCircle(81,15,2.8f,p);
        p.setColor(0x36ffcb68);c.drawCircle(-89,11,8,p);
        c.restore();
        p.setColor(0x3052e7ca);
        c.drawCircle(0,0,41,p);
        p.setColor(0xffa4ffdc);
        for(int[] a:STARS)c.drawCircle(a[0],a[1],1.4f,p);
        c.scale(.87f,.87f);
        poly(c,0x30233546,-52,8,45,-30,21,43,1,27,-16,37,-21,19);
        poly(c,0xffebfff8,-55,1,43,-38,-19,12);
        poly(c,0xff25c7a7,-19,12,43,-38,-11,34);
        poly(c,0xff068a80,-11,34,-5,15,8,20);
        poly(c,0xff91f7d7,-7,15,43,-38,22,36);
        c.restore();
    }
}
