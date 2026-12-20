package cn.yaojing.app;


import android.media.*;
import android.os.SystemClock;
import android.view.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.concurrent.*;

final class StreamView extends SurfaceView implements SurfaceHolder.Callback {
    final Link link;
    final CountDownLatch ready=new CountDownLatch(1);
    final Presenter presenter;
    volatile int target=120;
    volatile int quality;
    int width,height,applied,appliedQuality;
    long sampleStart,baseline;
    double perMinute=-1;
    String sampleKey(int rate,int percent){
        return "usage."+link.reverse+"."+link.width+"."+link.height+"."+rate+"."+percent;
    }
    long bytes(){
        int uid=android.os.Process.myUid();
        return android.net.TrafficStats.getUidRxBytes(uid)+android.net.TrafficStats.getUidTxBytes(uid);
    }
    void measure(){
        if(applied!=target||appliedQuality!=quality){perMinute=-1;return;}
        long now=SystemClock.elapsedRealtime(),dt=now-sampleStart;
        if(dt<2000||baseline<0)return;
        long total=bytes();
        if(total<baseline)return;
        perMinute=(total-baseline)*0.06/dt;
        if(dt>=9000){
            link.owner.prefs.edit().putFloat(sampleKey(applied,quality),(float)perMinute).apply();
            sampleStart=now;baseline=total;
        }
    }
    String estimate(int n){
        float saved=link.owner.prefs.getFloat(sampleKey(n,quality),-1);
        if(saved>=0)return Math.round(saved)+" MB";
        int mbps=link.reverse?(n==60?3:n==120?5:6):(n==60?6:n==120?10:12);
        return "约"+Math.round(Math.max(2,(mbps*quality+50)/100)*7.5f)+" MB";
    }
    StreamView(Main m,Link l){
        super(m);link=l;presenter=new Presenter(this);getHolder().addCallback(this);getHolder().setFixedSize(l.width,l.height);
        width=l.width;height=l.height;quality=m.prefs.getInt("quality",100);
        if(android.os.Build.VERSION.SDK_INT>=35)setRequestedFrameRate(120);
    }
    public void surfaceCreated(SurfaceHolder h){ready.countDown();}
    public void surfaceChanged(SurfaceHolder h,int fmt,int w,int height){}
    public void surfaceDestroyed(SurfaceHolder h){link.close();}
    void setTarget(int n){
        target=n;
        if(android.os.Build.VERSION.SDK_INT>=35)setRequestedFrameRate(n);
        if(getHolder().getSurface().isValid() && android.os.Build.VERSION.SDK_INT>=31)
            getHolder().getSurface().setFrameRate(n,Surface.FRAME_RATE_COMPATIBILITY_DEFAULT,Surface.CHANGE_FRAME_RATE_ALWAYS);
    }
    void decode(DataInputStream in) throws Exception {
        if(!ready.await(5,TimeUnit.SECONDS)||link.closed)throw new IOException();
        post(()->setTarget(target));
        MediaFormat format=MediaFormat.createVideoFormat("video/avc",link.width,link.height);
        format.setInteger(MediaFormat.KEY_MAX_WIDTH,link.width);
        format.setInteger(MediaFormat.KEY_MAX_HEIGHT,link.height);
        format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,4194304);
        format.setInteger(MediaFormat.KEY_FRAME_RATE,target);
        if(android.os.Build.VERSION.SDK_INT>=30)format.setInteger(MediaFormat.KEY_LOW_LATENCY,1);
        format.setInteger(MediaFormat.KEY_OPERATING_RATE,180);
        MediaCodec codec=MediaCodec.createDecoderByType("video/avc");
        try {
            Surface surface=presenter.start(getHolder().getSurface());
            codec.configure(format,surface,null,0);
            codec.start();
            Thread output=new Thread(()->{
                MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
                try{
                    while(!link.closed){
                        int i=codec.dequeueOutputBuffer(info,25000);
                        if(i>=0)presenter.offer(codec,i);
                    }
                }catch(Exception e){link.close();}
            },"desktop-render");
            output.start();
            byte[] data=new byte[524288];
            long nextMarker=System.nanoTime()+400_000_000L;
            int stamp=0;
            boolean requestMotion=true;
            try{
                while(!link.closed){
                    int n=Integer.reverseBytes(in.readInt());
                    if(n==-64){link.lastInput=System.nanoTime();continue;}
                    if(n==-63){link.readPrivacy(in);continue;}
                    if(n==-62){stamp=Integer.reverseBytes(in.readInt());continue;}
                    if(n==-61){
                        int rate=Integer.reverseBytes(in.readInt()),percent=Integer.reverseBytes(in.readInt());
                        int w=Integer.reverseBytes(in.readInt()),h=Integer.reverseBytes(in.readInt());
                        in.readInt();
                        post(()->{
                            applied=rate;appliedQuality=percent;width=w;height=h;
                            sampleStart=SystemClock.elapsedRealtime();baseline=bytes();perMinute=-1;
                        });
                        continue;
                    }
                    if(n<1||n>4194304)throw new IOException();
                    if(n>data.length)data=new byte[n];
                    in.readFully(data,0,n);
                    int i=codec.dequeueInputBuffer(2000000);
                    if(i<0)throw new IOException("Decoder timeout");
                    ByteBuffer buf=codec.getInputBuffer(i);buf.clear();buf.put(data,0,n);
                    long pts=System.nanoTime()/1000;
                    if(stamp!=0){presenter.mark(pts*1000,stamp);stamp=0;}
                    codec.queueInputBuffer(i,0,n,pts,0);
                    long now=System.nanoTime();
                    if(requestMotion){
                        // Replaces one video ACK. Older hosts ignore the unknown profile.
                        link.send(0,-64,1);
                        requestMotion=false;
                    }else if(now>=nextMarker){
                        // This is still one ACK per frame. Older hosts ignore invalid profiles.
                        link.send(0,-62,(int)(now/1_000_000L));
                        nextMarker=now+500_000_000L;
                    }else link.ack(target,quality);
                }
            }finally{link.close();output.join(500);}
        }finally{presenter.close();codec.release();}
    }
}
