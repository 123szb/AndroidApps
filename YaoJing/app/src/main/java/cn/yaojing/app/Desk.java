package cn.yaojing.app;

import android.graphics.*;
import android.view.*;

final class Desk extends View {
    final Main owner;
    final Link link;
    Bitmap image;
    float zoom=1,dx,dy,startX,startY,span,cx,cy;
    boolean drag,multi,right;
    int held;
    final RectF dest=new RectF();
    final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
    final Runnable longPress=()->{if(!multi&&!drag){right=true;move(startX,startY);click(8);}};
    final Runnable menu;
    boolean waiting,second;
    float lastX,lastY;
    Desk(Main m,Link l){
        super(m);owner=m;link=l;setFocusableInTouchMode(true);setBackgroundColor(0xff081a21);
        menu=()->{waiting=false;if(owner.desk==this)owner.panel.setVisibility(VISIBLE);};
    }
    void reset(){zoom=1;dx=dy=0;invalidate();}
    @Override protected void onDraw(Canvas c){
        if(image==null)return;
        float w=getWidth(),h=getHeight();
        float s=Math.min(w/image.getWidth(),h/image.getHeight())*zoom;
        float a=image.getWidth()*s,b=image.getHeight()*s;
        float mx=Math.max(0,(a-w)/2),my=Math.max(0,(b-h)/2);
        dx=Math.max(-mx,Math.min(mx,dx));dy=Math.max(-my,Math.min(my,dy));
        dest.set((w-a)/2+dx,(h-b)/2+dy,(w+a)/2+dx,(h+b)/2+dy);
        c.drawBitmap(image,null,dest,paint);
    }
    void move(float x,float y) {
        if(!dest.isEmpty())link.send(1,Math.round((x-dest.left)*65535/dest.width()),Math.round((y-dest.top)*65535/dest.height()));
    }
    void click(int k){link.send(3,k,1);link.send(3,k,0);}
    @Override public boolean onTouchEvent(MotionEvent e){
        if(e.isFromSource(InputDevice.SOURCE_MOUSE))return mouse(e,false);
        int a=e.getActionMasked();float x=e.getX(),y=e.getY();
        if(a==MotionEvent.ACTION_DOWN){
            second=waiting && Math.hypot(lastX-x,lastY-y)<ViewConfiguration.get(owner).getScaledDoubleTapSlop();
            removeCallbacks(menu);waiting=false;
            startX=x;startY=y;drag=right=multi=false;
            if(dest.contains(x,y))postDelayed(longPress,550);
        } else if(e.getPointerCount()>1){
            removeCallbacks(longPress);multi=true;
            if(drag){link.send(3,2,0);drag=false;}
            float d=(float)Math.hypot(x-e.getX(1),y-e.getY(1));
            float u=(x+e.getX(1))/2,v=(y+e.getY(1))/2;
            if(a==MotionEvent.ACTION_MOVE && span>0){
                float z=Math.max(1,Math.min(5,zoom*d/span));
                dx=u-getWidth()/2f-(cx-getWidth()/2f-dx)*z/zoom;
                dy=v-getHeight()/2f-(cy-getHeight()/2f-dy)*z/zoom;
                zoom=z;invalidate();
            }
            span=d;cx=u;cy=v;
        } else if(a==MotionEvent.ACTION_MOVE&&!multi&&!right&&dest.contains(startX,startY)){
            if(!drag && Math.hypot(x-startX,y-startY)>owner.dp(7)){
                removeCallbacks(longPress);drag=true;move(startX,startY);link.send(3,2,1);
            }
            if(drag)move(x,y);
        } else if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL){
            removeCallbacks(longPress);
            if(drag) link.send(3,2,0);
            else if(!multi&&!right&&a==MotionEvent.ACTION_UP){
                if(second && dest.contains(x,y)){move(x,y);click(2);}
                else {lastX=x;lastY=y;waiting=true;postDelayed(menu,ViewConfiguration.getDoubleTapTimeout());}
            }
        }
        return true;
    }
    @Override public void onPointerCaptureChange(boolean captured){
        super.onPointerCaptureChange(captured);
        if(owner.desk==this)owner.capture.setText(captured?"释放":"捕获");
        held=0;link.send(6,0,0);
    }
    @Override public boolean onCapturedPointerEvent(MotionEvent e){return mouse(e,true);}
    @Override public boolean onGenericMotionEvent(MotionEvent e){
        if(e.isFromSource(InputDevice.SOURCE_MOUSE))return mouse(e,false);
        return super.onGenericMotionEvent(e);
    }
    boolean mouse(MotionEvent e,boolean relative){
        if(!owner.active)return false;
        int a=e.getActionMasked();
        if(relative && a==MotionEvent.ACTION_MOVE){
            for(int i=0;i<e.getHistorySize();i++)link.send(2,Math.round(e.getHistoricalX(i)),Math.round(e.getHistoricalY(i)));
            link.send(2,Math.round(e.getX()),Math.round(e.getY()));
        } else if(!relative && dest.contains(e.getX(),e.getY())) move(e.getX(),e.getY());
        else if(!relative && held==0)return true;
        if(a==MotionEvent.ACTION_SCROLL)link.send(4,0,Math.round(120*e.getAxisValue(MotionEvent.AXIS_VSCROLL)));
        int mask=e.getButtonState();
        // Some input bridges send DOWN/UP without a mouse button mask.
        if(a==MotionEvent.ACTION_DOWN && mask==0)mask=MotionEvent.BUTTON_PRIMARY;
        if(a==MotionEvent.ACTION_UP || a==MotionEvent.ACTION_CANCEL)mask=0;
        for(int bit=1;bit<=4;bit*=2)if(((mask^held)&bit)!=0)
            link.send(3,bit==1?2:bit==2?8:32,(mask&bit)!=0?1:0);
        held=mask;return true;
    }
    static int vk(int k){
        if(k>=29&&k<=54)return k-29+65;
        if(k>=7&&k<=16)return k-7+48;
        if(k>=131&&k<=142)return k-131+112;
        if(k>=144&&k<=153)return k-144+96;
        return switch(k){
            case 19->38;case 20->40;case 21->37;case 22->39;
            case 55->188;case 56->190;case 57->164;case 58->165;
            case 59->160;case 60->161;case 61->9;case 62->32;
            case 66,160->13;case 67->8;case 68->192;case 69->189;case 70->187;
            case 71->219;case 72->221;case 73->220;case 74->186;case 75->222;case 76->191;
            case 92->33;case 93->34;case 111->27;case 112->46;case 113->162;case 114->163;
            case 115->20;case 116->145;case 117,118->91;case 120->44;case 121->19;
            case 122->36;case 123->35;case 124->45;case 143->144;case 154->111;
            case 155->106;case 156->109;case 157->107;case 158->110;default->0;
        };
    }
}
