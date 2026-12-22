package cn.jingyu.app;

import android.content.Context;
import android.graphics.*;
import android.view.View;

final class SpectrumView extends View {
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d=getResources().getDisplayMetrics().density;
    private final float[] bars=new float[48];
    private boolean empty=true;
    private Shader fill;
    private static final String[] LABELS={"30","100","500","2k","8k","16k Hz"};
    private static final int[] HZ={30,100,500,2000,8000,16000};

    SpectrumView(Context context) {
        super(context);
        setContentDescription("30 赫兹到 16 千赫兹，对数频谱");
    }

    void update(float[] db) {
        if (db!=null) {
            for (int i=0;i<bars.length;i++) bars[i]=db[i];
        }
        empty=db==null;
        invalidate();
    }

    protected void onSizeChanged(int w,int h,int oldW,int oldH) {
        fill=new LinearGradient(0,0,0,h,0xffc8ffd2,0xff35c5ab,Shader.TileMode.CLAMP);
    }

    protected void onDraw(Canvas canvas) {
        float left=27*d, width=getWidth()-left, bottom=getHeight()-22*d, top=8*d;
        pen.setTextSize(10*d);
        pen.setTextAlign(Paint.Align.LEFT);
        pen.setStrokeWidth(d*.6f);
        for (int j=0;j<4;j++) {
            float y=top+(bottom-top)*j/3;
            pen.setColor(0xffa4c7c3);
            canvas.drawText(String.valueOf(-30*j),0,y+3*d,pen);
            pen.setColor(0x3038c7b1);
            canvas.drawLine(left,y,getWidth(),y,pen);
        }
        pen.setColor(0xffa4c7c3);
        for (int j=0;j<LABELS.length;j++) {
            float x=left+(float)(width*Math.log(HZ[j]/30.0)/Math.log(16000.0/30));
            pen.setTextAlign(j==0?Paint.Align.LEFT:j==LABELS.length-1?Paint.Align.RIGHT:Paint.Align.CENTER);
            if (width<280*d && j==4) continue;
            canvas.drawText(LABELS[j],x,getHeight()-5*d,pen);
        }
        if (empty) {
            pen.setTextSize(13*d);
            pen.setColor(0xffbeeadf);
            pen.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("采集或模拟后显示频谱",left+width/2,(bottom+top)/2+4*d,pen);
            return;
        }
        float step=width/bars.length;
        pen.setShader(fill);
        for (int i=0;i<bars.length;i++) {
            float value=Math.max(0,Math.min(1,1+bars[i]/90));
            float x=left+step*i;
            canvas.drawRoundRect(x+step*.13f,bottom-Math.max(d,value*(bottom-top)),
                    x+.87f*step,bottom,1.2f*d,1.2f*d,pen);
        }
        pen.setShader(null);
    }
}
