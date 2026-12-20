package cn.yaojing.app;

import android.graphics.*;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import java.io.IOException;

final class LinkStats extends FrameLayout implements Runnable {
    static { System.loadLibrary("linkstats"); }
    private static native int rttMicros(int fd);

    final Main owner;
    final Link session;
    final FrameLayout stage;
    final TextView latency,rate,traffic;
    final int sourceW,sourceH;


    boolean vertical;
    boolean visible,fullscreen;

    LinkStats(Main m,Link link,Bitmap first){
        super(m);owner=m;session=link;
        sourceW=first==null?link.width:first.getWidth();
        sourceH=first==null?link.height:first.getHeight();
        stage=new FrameLayout(m);
        // MATCH_PARENT already subtracts the metric margins. Centering this
        // container adds half the top inset again and clips the taskbar.
        // Desk centers the desktop within the remaining area.
        addView(stage,new LayoutParams(-1,-1,Gravity.TOP|Gravity.LEFT));
        latency=metric("延迟",0xff79e4c8);
        rate=metric("帧率",0xff9bbdff);
        traffic=metric("流量",0xffc1cfdf);
        restoreLayout();
    }
    String layoutKey(){
        return owner.landscape()?"fillLandscape":"fillPortrait";
    }
    void restoreLayout(){
        fullscreen=owner.prefs.getBoolean(layoutKey(),false);
        setMetrics(owner.prefs.getBoolean("metrics",true));
    }
    void setFullscreen(boolean enabled){
        owner.prefs.edit().putBoolean(layoutKey(),enabled).apply();
        restoreLayout();
        owner.desk.reset();
    }
    void setMetrics(boolean enabled){
        visible=enabled;
        for(TextView t:new TextView[]{latency,rate,traffic})t.setVisibility(enabled&&!fullscreen?VISIBLE:GONE);
        requestLayout();
    }
    TextView metric(String label,int color){
        TextView t=new TextView(owner);
        t.setTextColor(color);t.setTextSize(13);
        t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);t.setIncludeFontPadding(false);
        t.setText(label+"  —");t.setFocusable(false);
        addView(t);return t;
    }
    @Override protected void onMeasure(int ws,int hs){
        int w=MeasureSpec.getSize(ws),h=MeasureSpec.getSize(hs);
        int spareX=(w-Math.round(h*sourceW/(float)sourceH))/2;
        int spareY=(h-Math.round(w*sourceH/(float)sourceW))/2;
        vertical=!fullscreen && spareX>=owner.dp(76);
        int side=vertical&&visible?owner.dp(76):0;
        // Keep the native fit whenever letterboxing already makes room. At full
        // bleed reserve a narrow row, including when the user zooms the video.
        int top=fullscreen||vertical||!visible?0:owner.dp(32);
        LayoutParams scene=(LayoutParams)stage.getLayoutParams();
        scene.setMargins(side,top,side,spareY>=top?top:0);
        int unit=vertical?side:Math.min(w/3,owner.dp(150));
        int height=vertical?owner.dp(48):top;
        for(TextView t:new TextView[]{latency,rate,traffic}){
            int index=t==latency?0:t==rate?1:2;
            LayoutParams p=(LayoutParams)t.getLayoutParams();
            p.width=unit;p.height=height;
            p.gravity=Gravity.TOP|Gravity.LEFT;
            p.leftMargin=vertical?0:(w-3*unit)/2+index*unit;
            p.topMargin=vertical?owner.dp(12)+index*height:Math.max(0,(spareY-top)/2);
            t.setTextSize(vertical?13:11);
        }
        super.onMeasure(ws,hs);
    }
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();postDelayed(this,1000);
    }
    @Override protected void onDetachedFromWindow(){
        removeCallbacks(this);super.onDetachedFromWindow();
    }
    @Override public void run(){
        if(owner.link!=session||session.closed||owner.desk==null)return;
        if(owner.video!=null)owner.video.measure();
        if(!visible){postDelayed(this,1100);return;}
        int trip=owner.video==null?0:owner.video.presenter.roundTripMs();
        int micros=-1;
        // fromSocket duplicates only this connection's fd; do not close the stream.
        if(trip<=0)try(ParcelFileDescriptor copy=ParcelFileDescriptor.fromSocket(session.socket)){
            if(copy!=null)micros=rttMicros(copy.getFd());
        }catch(IOException|RuntimeException ignored){}
        int fps=owner.video==null?-1:owner.video.presenter.fps;
        String gap=vertical?"\n":"  ";
        latency.setText(trip>0?"往返上屏"+gap+trip+" ms":
                "TCP 往返"+gap+(micros<=0?"—":Math.max(1,Math.round(micros/1000f))+" ms"));
        rate.setText("显示帧率"+gap+(fps<0?"—":fps+" FPS"));
        double usage=owner.video==null?-1:owner.video.perMinute;
        traffic.setText((vertical?"MB / 分钟\n":"")+(usage<0?"—":String.format(java.util.Locale.ROOT,"%.1f",usage))+(vertical?"":" MB/分"));
        postDelayed(this,1100);
    }
}
