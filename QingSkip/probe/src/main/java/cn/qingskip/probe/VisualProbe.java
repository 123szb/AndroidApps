package cn.qingskip.probe;

import android.content.Context;
import android.graphics.*;
import android.util.Log;
import android.view.*;

// No accessibility labels or child views. A successful tap must land on the drawing.
final class VisualProbe extends View {
    private final String mode;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean done;
    private long start;
    VisualProbe(Context context,String mode){
        super(context);
        this.mode=mode;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    @Override protected void onDraw(Canvas c){
        int w=getWidth(),h=getHeight();
        float x=.875f*w,y=.09f*h;
        c.drawColor(0xff173452);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(Color.WHITE);
        p.setTextSize(.05f*w);
        if(done){c.drawText("测试结束",w/2f,h/2f,p);return;}
        if(start==0){start=android.os.SystemClock.uptimeMillis();Log.i("SkipProbe","shown "+mode);}
        if(!mode.equals("normal")){
            c.drawText("开屏广告",.5f*w,.42f*h,p);
            c.drawText("滑动跳转",.5f*w,.8f*h,p);
        }
        if(mode.equals("text")){
            c.drawText("跳过广告",x,y+.018f*w,p);
        } else {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(.005f*w);
            c.drawCircle(x,y,.052f*w,p);
            p.setStyle(Paint.Style.FILL);
            if(mode.equals("ring")) c.drawText("5",x,y+.018f*w,p);
            else {
                float r=.019f*w;
                c.drawLine(x-r,y-r,x+r,y+r,p);
                c.drawLine(x+r,y-r,x-r,y+r,p);
            }
        }
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        if(e.getAction()==MotionEvent.ACTION_UP){
            boolean ok=!done && !mode.equals("normal") && Math.abs(e.getX()/getWidth()-.875f)<.06f &&
                    Math.abs(e.getY()/getHeight()-.09f)<.035f;
            Log.i("SkipProbe",(ok?"hit ":"wrong ")+mode+" point="+e.getX()+","+e.getY()+" expected="+(.875f*getWidth())+","+(.09f*getHeight())+" ms="+(android.os.SystemClock.uptimeMillis()-start));
            done=ok;
            invalidate();
        }
        return true;
    }
}
