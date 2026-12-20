package cn.yaojing.app;

import android.graphics.SurfaceTexture;
import android.media.MediaCodec;
import android.opengl.*;
import android.os.*;
import android.view.*;
import java.nio.*;
import java.util.concurrent.*;

import static android.opengl.EGL14.*;
import static android.opengl.GLES20.*;

// Present only new desktop images. The HUD counts successful display presents,
// never codec callbacks, scheduled vsyncs, or buffers submitted for display.
final class Presenter implements Choreographer.FrameCallback {
    static { System.loadLibrary("linkstats"); }
    static native boolean enableTiming();
    static native long nextId();
    static native long presentTime(long id);

    final StreamView view;
    final HandlerThread render=new HandlerThread("desktop-present",android.os.Process.THREAD_PRIORITY_DISPLAY);
    final CompletableFuture<Surface> input=new CompletableFuture<>();
    final float[] transform=new float[16];
    final long[] ids=new long[32], times=new long[512];
    Handler handler;
    Choreographer clock;
    EGLDisplay display;
    EGLContext context;
    EGLSurface window;
    SurfaceTexture texture;
    Surface decoder;
    int pending,head,program,matrix;
    boolean dirty,timing,submitted;
    long lastImage=-1,deadline,lastPresent;
    int written;
    volatile boolean stopping;
    volatile int fps=-1;
    volatile boolean responsive;
    private final java.util.ArrayDeque<Integer> decoded=new java.util.ArrayDeque<>();
    private MediaCodec codec;
    private final long[] imageTimes=new long[ids.length];
    private long markedImage;
    private int markedAt;
    private volatile long measuredAt;
    private volatile int roundTrip;

    // Tag the first decoded image following the echoed marker. If it is dropped,
    // wait for the first *presented* replacement. Both clocks are phone monotonic.
    void mark(long image,int sent){
        handler.post(()->{markedAt=sent;markedImage=image;});
    }
    int roundTripMs(){
        return System.nanoTime()-measuredAt<2_500_000_000L?roundTrip:0;
    }

    private boolean interactive(){
        return responsive && System.nanoTime()-view.link.lastInput<400_000_000L;
    }
    // A buffer released to SurfaceTexture still has to be latched and drawn.
    // During input, bypass the playout queue instead of waiting an extra vsync.
    synchronized void offer(MediaCodec c,int index){
        codec=c;
        if(interactive()){
            while(!decoded.isEmpty())c.releaseOutputBuffer(decoded.remove(),false);
            c.releaseOutputBuffer(index,true);
            return;
        }
        decoded.add(index);
    }
    private long previousTick;
    private synchronized void releaseNext(long vsync){
        long interval=vsync-previousTick;
        previousTick=vsync;
        if(decoded.isEmpty())return;
        // Absorb short delivery bursts only when the display is actually
        // keeping up. Never drain an idle buffer through a new drag.
        boolean fast=view.target>=120 && interval>0 && interval<11_000_000L;
        int max=responsive?(fast&&!interactive()?3:1):(view.target==60?3:5);
        while(decoded.size()>max)codec.releaseOutputBuffer(decoded.remove(),false);
        codec.releaseOutputBuffer(decoded.remove(),true);
    }
    Presenter(StreamView v){view=v;responsive=v.link.owner.prefs.getBoolean("responsive",true);}
    Surface start(Surface target) throws Exception {
        render.start();handler=new Handler(render.getLooper());
        handler.post(()->{
            try {
                init(target);
                clock=Choreographer.getInstance();
                clock.postFrameCallback(this);
                input.complete(decoder);
            }catch(Throwable e){input.completeExceptionally(e);}
        });
        return input.get(5,TimeUnit.SECONDS);
    }
    void init(Surface target){
        display=eglGetDisplay(EGL_DEFAULT_DISPLAY);
        int[] tmp=new int[2];
        if(!eglInitialize(display,tmp,0,tmp,1))throw new IllegalStateException("EGL init");
        int[] spec={EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_RENDERABLE_TYPE,EGL_OPENGL_ES2_BIT,
                EGL_SURFACE_TYPE,EGL_WINDOW_BIT,EGL_NONE};
        EGLConfig[] cfg=new EGLConfig[1];
        if(!eglChooseConfig(display,spec,0,cfg,0,1,tmp,0)||tmp[0]==0)throw new IllegalStateException("EGL config");
        context=eglCreateContext(display,cfg[0],EGL_NO_CONTEXT,new int[]{EGL_CONTEXT_CLIENT_VERSION,2,EGL_NONE},0);
        window=eglCreateWindowSurface(display,cfg[0],target,new int[]{EGL_NONE},0);
        if(!eglMakeCurrent(display,window,window,context))throw new IllegalStateException("EGL surface");
        eglSwapInterval(display,0);
        timing=enableTiming();
        program=glCreateProgram();
        shader(GL_VERTEX_SHADER,"attribute vec2 p; uniform mat4 uv; varying vec2 v; void main(){gl_Position=vec4(p,0.,1.);v=(uv*vec4(p*.5+.5,0.,1.)).xy;}");
        shader(GL_FRAGMENT_SHADER,"#extension GL_OES_EGL_image_external : require\nprecision highp float; uniform samplerExternalOES image; varying vec2 v; void main(){gl_FragColor=texture2D(image,v);}");
        glBindAttribLocation(program,0,"p");glLinkProgram(program);
        glGetProgramiv(program,GL_LINK_STATUS,tmp,0);
        if(tmp[0]!=GL_TRUE)throw new IllegalStateException(glGetProgramInfoLog(program));
        glUseProgram(program);matrix=glGetUniformLocation(program,"uv");
        FloatBuffer quad=ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
        quad.put(new float[]{-1,-1,1,-1,-1,1,1,1}).rewind();
        glGenBuffers(1,tmp,0);glBindBuffer(GL_ARRAY_BUFFER,tmp[0]);
        glBufferData(GL_ARRAY_BUFFER,32,quad,GL_STATIC_DRAW);
        glEnableVertexAttribArray(0);glVertexAttribPointer(0,2,GL_FLOAT,false,0,0);
        glGenTextures(1,tmp,0);
        int targetId=GLES11Ext.GL_TEXTURE_EXTERNAL_OES;
        glBindTexture(targetId,tmp[0]);
        glTexParameteri(targetId,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
        glTexParameteri(targetId,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
        texture=new SurfaceTexture(tmp[0]);
        texture.setDefaultBufferSize(view.link.width,view.link.height);
        texture.setOnFrameAvailableListener(t->{
            if(stopping||view.link.closed)return;
            dirty=true;
            if(interactive()&&!submitted)try{drawLatest();}catch(RuntimeException e){view.link.close();}
        },handler);
        decoder=new Surface(texture);
    }
    void shader(int kind,String source){
        int id=glCreateShader(kind);glShaderSource(id,source);glCompileShader(id);
        int[] result=new int[1];glGetShaderiv(id,GL_COMPILE_STATUS,result,0);
        if(result[0]!=GL_TRUE)throw new IllegalStateException(glGetShaderInfoLog(id));
        glAttachShader(program,id);glDeleteShader(id);
    }
    void collect(long now){
        if(!timing)return;
        while(pending>0){
            long t=presentTime(ids[head]);
            if(t==-2 && pending<16)break;
            if(t>lastPresent && markedImage>0 && imageTimes[head]>=markedImage && imageTimes[head]<=t){
                int elapsed=(int)(t/1_000_000L)-markedAt;
                if(elapsed>0 && elapsed<10000){
                    roundTrip=elapsed;
                    measuredAt=now;
                }
                markedImage=0;
            }
            head=(head+1)%ids.length;pending--;
            if(t>lastPresent){lastPresent=t;times[written++ & 511]=t;}
        }
        // Delay the rolling window slightly to allow the display fence to signal.
        long end=now-100_000_000L;
        if(written==0 || end<times[0] && written<512)return;
        int n=0;
        for(int i=written-1;i>=Math.max(0,written-512);i--){
            long t=times[i & 511];
            if(t<=end-1_000_000_000L)break;
            if(t<=end)n++;
        }
        if(written>=512 || end-times[0]>=1_000_000_000L)fps=n;
    }
    private void drawLatest(){
        if(!dirty)return;
        dirty=false;
        texture.updateTexImage();
        if(texture.getTimestamp()==lastImage)return;
        submitted=true;
        lastImage=texture.getTimestamp();
        texture.getTransformMatrix(transform);
        glUniformMatrix4fv(matrix,1,false,transform,0);
        glDrawArrays(GL_TRIANGLE_STRIP,0,4);
        if(pending>=16)collect(System.nanoTime());
        long id=timing?nextId():-1;
        if(!eglSwapBuffers(display,window))throw new IllegalStateException("display disconnected");
        if(id>=0){
            int slot=(head+pending++)%ids.length;
            ids[slot]=id;imageTimes[slot]=lastImage;
        }
    }
    public void doFrame(long vsync){
        if(stopping||view.link.closed)return;
        try{
            collect(System.nanoTime());
            if(vsync+1_000_000L>=deadline){
                submitted=false;
                drawLatest();
                releaseNext(vsync);
                long step=1_000_000_000L/view.target;
                deadline=(Math.abs(deadline-vsync)>step/2?vsync:deadline)+step;
            }
            clock.postFrameCallback(this);
        }catch(RuntimeException e){view.link.close();}
    }
    void close(){
        stopping=true;
        if(handler==null)return;
        handler.post(()->{
            if(clock!=null)clock.removeFrameCallback(this);
            if(decoder!=null)decoder.release();
            if(texture!=null)texture.release();
            if(display!=null){
                eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT);
                if(window!=null)eglDestroySurface(display,window);
                if(context!=null)eglDestroyContext(display,context);
                eglReleaseThread();eglTerminate(display);
            }
            render.quitSafely();
        });
        try{render.join(500);}catch(InterruptedException e){Thread.currentThread().interrupt();}
    }
}
