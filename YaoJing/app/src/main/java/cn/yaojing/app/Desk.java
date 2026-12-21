package cn.yaojing.app;

import android.graphics.*;
import android.view.*;

final class Desk extends View {
    final Main owner;
    final Link link;
    Bitmap image;
    int drawn;
    private Bitmap lastDrawn;
    float zoom=1,dx,dy,startX,startY,span,cx,cy,lastX,lastY,carryX,carryY;
    boolean drag,multi,right,sliding,pad,tapEnabled;
    int held,speed,mousePercent;
    float countX,countY;
    final MouseAxis mouseX=new MouseAxis(),mouseY=new MouseAxis();
    final RectF dest=new RectF();
    final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
    final Runnable longPress=()->{
        if(!multi&&!drag&&!pad){right=true;move(startX,startY);click(8);}
    };
    Desk(Main m,Link l){
        super(m);owner=m;link=l;setFocusableInTouchMode(true);setBackgroundColor(0xff081a21);
        pad=m.prefs.getBoolean("pad",true);
        tapEnabled=m.prefs.getBoolean("tap",true);
        speed=m.prefs.getInt("speed",50);
        // Older percentages were relative to the Android pointer, not Windows.
        mousePercent=m.prefs.getInt("externalMousePercent",100);
    }
    void resetMouse(){
        countX=countY=0;
        mouseX.reset();mouseY.reset();
    }
    void cancelGesture(){
        resetMouse();
        removeCallbacks(longPress);
        if(drag)link.send(3,2,0);
        drag=false;multi=true;held=0;
    }
    // Preserve fractional pointer motion so low sensitivity still allows fine positioning.
    void relative(float x,float y){
        float factor=(0.45f+speed*0.019f)/zoom;
        carryX+=(x-lastX)*factor;carryY+=(y-lastY)*factor;
        int sx=Math.round(carryX),sy=Math.round(carryY);
        if(sx!=0||sy!=0)link.send(2,sx,sy);
        carryX-=sx;carryY-=sy;
        lastX=x;lastY=y;
    }
    void reset(){zoom=1;dx=dy=0;resetMouse();invalidate();}
    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
        super.onSizeChanged(w,h,oldW,oldH);
        resetMouse();
    }
    @Override protected void onDraw(Canvas c){
        if(image==null&&owner.video==null)return;
        float w=getWidth(),h=getHeight();
        float iw=image!=null?image.getWidth():link.width,ih=image!=null?image.getHeight():link.height;
        float s=Math.min(w/iw,h/ih)*zoom;
        boolean fill=owner.metrics!=null&&owner.metrics.fullscreen;
        float a=fill?w*zoom:iw*s,b=fill?h*zoom:ih*s;
        float mx=Math.max(0,(a-w)/2),my=Math.max(0,(b-h)/2);
        dx=Math.max(-mx,Math.min(mx,dx));dy=Math.max(-my,Math.min(my,dy));
        dest.set((w-a)/2+dx,(h-b)/2+dy,(w+a)/2+dx,(h+b)/2+dy);
        if(image!=null){
            c.drawBitmap(image,null,dest,paint);
            if(lastDrawn!=image){drawn++;lastDrawn=image;}
        }
        else {
            owner.video.setScaleX(a/w);owner.video.setScaleY(b/h);
            owner.video.setTranslationX(dx);owner.video.setTranslationY(dy);
        }
    }
    void move(float x,float y) {
        if(!dest.isEmpty())link.send(1,Math.round((x-dest.left)*65535/dest.width()),Math.round((y-dest.top)*65535/dest.height()));
    }
    void click(int k){link.send(3,k,1);link.send(3,k,0);}
    @Override public boolean onTouchEvent(MotionEvent e){
        if(e.isFromSource(InputDevice.SOURCE_MOUSE))return mouse(e);
        int a=e.getActionMasked();float x=e.getX(),y=e.getY();
        if(a==MotionEvent.ACTION_DOWN){
            resetMouse();
            requestUnbufferedDispatch(e);
            startX=lastX=x;startY=lastY=y;drag=right=multi=sliding=false;
            carryX=carryY=span=0;
            if(!pad&&dest.contains(x,y))postDelayed(longPress,550);
        } else if(a==MotionEvent.ACTION_CANCEL){
            cancelGesture();
        } else if(e.getPointerCount()>1){
            cancelGesture();
            float d=(float)Math.hypot(x-e.getX(1),y-e.getY(1));
            float u=(x+e.getX(1))/2,v=(y+e.getY(1))/2;
            if(a==MotionEvent.ACTION_MOVE && span>0){
                float z=Math.max(1,Math.min(5,zoom*d/span));
                dx=u-getWidth()/2f-(cx-getWidth()/2f-dx)*z/zoom;
                dy=v-getHeight()/2f-(cy-getHeight()/2f-dy)*z/zoom;
                zoom=z;invalidate();
            }
            span=d;cx=u;cy=v;
        } else if(!multi&&!right){
            float distance=(float)Math.hypot(x-startX,y-startY);
            // A held button already identifies a drag. Do not wait for tap slop.
            int slop=pad && (owner.controls.mouseDown||!tapEnabled)?0:ViewConfiguration.get(owner).getScaledTouchSlop();
            if(distance>slop){
                sliding=true;removeCallbacks(longPress);
            }
            if(sliding && pad)relative(x,y);
            else if(sliding && dest.contains(startX,startY)){
                if(!drag){drag=true;move(startX,startY);link.send(3,2,1);}
                move(x,y);
            }
            if(a==MotionEvent.ACTION_UP){
                removeCallbacks(longPress);
                if(drag){link.send(3,2,0);drag=false;}
                else if(!sliding && !owner.controls.mouseDown){
                    if(pad){
                        // Windows resolves the two independent clicks using its own double-click interval.
                        if(tapEnabled && e.getEventTime()-e.getDownTime()<350)click(2);
                    }else if(dest.contains(x,y)){move(x,y);click(2);}
                }
            }
        }
        return true;
    }
    boolean controlsDesktop(){
        return owner.desk==this && owner.active && owner.hasWindowFocus()
            && owner.controls!=null && owner.controls.page<0 && !link.closed;
    }
    void updatePointer(){
        boolean enabled=controlsDesktop();
        if(!enabled)releasePointerCapture();
        setPointerIcon(enabled?PointerIcon.getSystemIcon(owner,PointerIcon.TYPE_NULL):null);
    }
    @Override public void onPointerCaptureChange(boolean captured){
        super.onPointerCaptureChange(captured);
        if(captured){
            if(!controlsDesktop())releasePointerCapture();
        }else if(held!=0){
            held=0;
            link.send(6,0,0);
        }
    }
    @Override public boolean onCapturedPointerEvent(MotionEvent e){
        if(!controlsDesktop())return false;
        int a=e.getActionMasked();
        if(a==MotionEvent.ACTION_MOVE && !dest.isEmpty()){
            // Windows accelerates each relative report. Combining a batch first
            // would cause the same device to move faster as batching increases.
            float x=0,y=0;
            for(int i=0;i<=e.getHistorySize();i++){
                float rx=i==e.getHistorySize()?e.getX():e.getHistoricalX(i);
                float ry=i==e.getHistorySize()?e.getY():e.getHistoricalY(i);
                if(mousePercent==100){
                    countX+=rx;countY+=ry;
                    int sx=Math.round(countX),sy=Math.round(countY);
                    countX-=sx;countY-=sy;
                    if(sx!=0||sy!=0)link.send(2,sx,sy);
                    continue;
                }
                x=mouseX.advance(rx,Math.max(0,dest.left),Math.min(getWidth(),dest.right)-1,mousePercent);
                y=mouseY.advance(ry,Math.max(0,dest.top),Math.min(getHeight(),dest.bottom)-1,mousePercent);
            }
            if(mousePercent!=100)link.send(1,axis(x,dest.left,dest.width()),axis(y,dest.top,dest.height()));
        }
        return mouseButtons(e);
    }
    @Override public PointerIcon onResolvePointerIcon(MotionEvent e,int index){
        if(!controlsDesktop() || !e.isFromSource(InputDevice.SOURCE_MOUSE)
                || !dest.contains(e.getX(index),e.getY(index)))return null;
        return PointerIcon.getSystemIcon(owner,PointerIcon.TYPE_NULL);
    }
    @Override public boolean onHoverEvent(MotionEvent e){
        if(e.isFromSource(InputDevice.SOURCE_MOUSE))return mouse(e);
        return super.onHoverEvent(e);
    }
    @Override public boolean onGenericMotionEvent(MotionEvent e){
        if(e.isFromSource(InputDevice.SOURCE_MOUSE))return mouse(e);
        return super.onGenericMotionEvent(e);
    }
    // The host floors normalized coordinates to [0,size-1]. Include both edge pixels.
    static int axis(float p,float origin,float size){
        return (int)Math.ceil(Math.max(0,Math.min(1,(p-origin)/Math.max(1,size-1)))*65535d);
    }
    boolean mouse(MotionEvent e){
        if(!controlsDesktop())return false;
        int a=e.getActionMasked();
        if(a==MotionEvent.ACTION_HOVER_EXIT)return true;
        if(a==MotionEvent.ACTION_CANCEL)return mouseButtons(e);
        if(hasPointerCapture())return true;
        if(dest.contains(e.getX(),e.getY()) || held!=0){
            float x=e.getX(),y=e.getY();
            if(held==0 && (a==MotionEvent.ACTION_HOVER_ENTER||a==MotionEvent.ACTION_HOVER_MOVE)){
                mouseX.start(x);mouseY.start(y);
                requestFocus();
                requestPointerCapture();
            }
            // Do not jump to the tablet pointer while the capture request is in flight.
            if(mousePercent!=100)link.send(1,axis(x,dest.left,dest.width()),axis(y,dest.top,dest.height()));
        }else {resetMouse();return true;}
        if(a==MotionEvent.ACTION_HOVER_ENTER||a==MotionEvent.ACTION_HOVER_MOVE)return true;
        return mouseButtons(e);
    }
    boolean mouseButtons(MotionEvent e){
        int a=e.getActionMasked();
        if(a==MotionEvent.ACTION_CANCEL){held=0;resetMouse();link.send(6,0,0);return true;}
        if(a==MotionEvent.ACTION_SCROLL)link.send(4,0,Math.round(120*e.getAxisValue(MotionEvent.AXIS_VSCROLL)));
        int mask=e.getButtonState();
        // Some input bridges send DOWN/UP without a mouse button mask.
        if(a==MotionEvent.ACTION_DOWN && mask==0)mask=MotionEvent.BUTTON_PRIMARY;
        if(a==MotionEvent.ACTION_UP)mask=0;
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
