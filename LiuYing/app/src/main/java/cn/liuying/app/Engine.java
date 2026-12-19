package cn.liuying.app;

import android.graphics.SurfaceTexture;
import android.opengl.GLSurfaceView;
import java.util.concurrent.atomic.*;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;
import static android.opengl.GLES30.*;

final class Engine implements GLSurfaceView.Renderer {
    static final int COARSE=20,FINE=8;
    final Flow host;
    final AtomicInteger received=new AtomicInteger(),sent=new AtomicInteger();
    final AtomicBoolean pending=new AtomicBoolean();
    volatile boolean enabled=true;
    volatile SurfaceTexture source;
    final int[] tex=new int[5],fb=new int[1];
    final float[] matrix=new float[16];
    int copy,estimate,refine,warp,width,height,w,h,cur,count;
    long start,stamp,period;
    volatile boolean interpolating;
    boolean needsFrame(){return pending.get() || (enabled && interpolating);}
    boolean failed;
    Engine(Flow host){this.host=host;}
    static final String VERT="""
        #version 300 es
        out vec2 uv;
        void main(){
            uv=vec2(float((gl_VertexID<<1)&2),float(gl_VertexID&2));
            gl_Position=vec4(uv*2.-1.,0.,1.);
        }
        """;
    static final String COPY="""
        #version 300 es
        #extension GL_OES_EGL_image_external_essl3 : require
        precision highp float;
        in vec2 uv; out vec4 color;
        uniform samplerExternalOES src;
        uniform mat4 transform;
        void main(){color=texture(src,(transform*vec4(uv,0.,1.)).xy);}
        """;
    static final String COMMON="""
        #version 300 es
        precision highp float;
        in vec2 uv; out vec4 color;
        uniform sampler2D a,b;
        """;
    // Symmetric block matching on a coarse grid. Reject ambiguous motion at cuts.
    static final String MATCH=COMMON+"""
        float cost(vec2 d,vec2 px){
            float err=0.;
            for(int j=-1;j<=1;j++)for(int i=-1;i<=1;i++){
                vec2 p=uv+vec2(i,j)*px*10.;
                vec3 diff=abs(texture(a,p-d*.5).rgb-texture(b,p+d*.5).rgb);
                err+=dot(diff,vec3(.3,.55,.15));
            }
            return err;
        }
        void main(){
            vec2 px=1./vec2(textureSize(a,0));
            vec2 best=vec2(0.);
            float err=cost(best,px);
            if(err>.025){
                for(int pass=0;pass<6;pass++){
                    int k=pass==0?8:pass==1?32:pass==2?16:pass==3?4:pass==4?2:1;
                    vec2 center=best;
                    for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){
                        if(i==0&&j==0)continue;
                        vec2 d=center+vec2(i,j)*float(k);
                        float c=cost(d*px,px)+.003*length(d);
                        if(c<err){err=c;best=d;}
                    }
                }
            }
            color=vec4((best+64.)/128.,min(err,1.),1.);
        }
        """;
    // Propagate coarse vectors into 8px cells, scoring at full resolution.
    static final String REFINE=COMMON+"""
        uniform sampler2D coarse;
        float score(vec2 d,vec2 px){
            vec2 mv=.5*d*px;
            float err=0.;
            for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){
                vec2 p=uv+vec2(i,j)*px*4.;
                vec3 delta=abs(texture(a,p-mv).rgb-texture(b,p+mv).rgb);
                err+=dot(delta,vec3(.3,.55,.15));
            }
            return err+.001*length(d);
        }
        void main(){
            vec2 px=1./vec2(textureSize(a,0));
            vec2 best=vec2(0.);
            float err=score(best,px);
            if(err>.02){
                vec2 sz=vec2(textureSize(coarse,0));
                vec2 origin=floor(uv*sz-.5)+.5;
                for(int i=0;i<=1;i++)for(int j=0;j<=1;j++){
                    vec2 d=round(texture(coarse,(origin+vec2(i,j))/sz).xy*128.-64.);
                    float c=score(d,px);
                    if(c<err){err=c;best=d;}
                }
                for(int step=4;step>0;step/=4){
                    if(err<.04)break;
                    vec2 base=best;
                    vec2 axis=vec2(float(step),0.);
                    for(int i=0;i<4;i++){
                        vec2 d=base+axis;
                        float c=score(d,px);
                        if(c<err){err=c;best=d;}
                        axis=vec2(-axis.y,axis.x);
                    }
                }
            }
            color=vec4((best+64.)/128.,min(err,1.),1.);
        }
        """;
    static final String WARP=COMMON+"""
        uniform sampler2D field;
        uniform float t;
        void main(){
            if(t>=1.){color=texture(b,uv);return;}
            vec3 f=texture(field,uv).rgb;
            vec2 d=(round(f.xy*128.-64.))/vec2(textureSize(a,0));
            vec3 x=texture(a,uv-d*t).rgb,y=texture(b,uv+d*(1.-t)).rgb;
            vec3 rgb=f.z>.65?texture(b,uv).rgb:mix(x,y,t);
            if(length(x-y)>.45)rgb=t<.5?x:y;
            color=vec4(rgb,1.);
        }
        """;
    int shader(int type,String code){
        int s=glCreateShader(type);glShaderSource(s,code);glCompileShader(s);
        int[] ok={0};glGetShaderiv(s,GL_COMPILE_STATUS,ok,0);
        if(ok[0]==0)throw new IllegalStateException(glGetShaderInfoLog(s));
        return s;
    }
    int program(String code){
        int p=glCreateProgram();glAttachShader(p,shader(GL_VERTEX_SHADER,VERT));
        glAttachShader(p,shader(GL_FRAGMENT_SHADER,code));glLinkProgram(p);
        int[] ok={0};glGetProgramiv(p,GL_LINK_STATUS,ok,0);
        if(ok[0]==0)throw new IllegalStateException(glGetProgramInfoLog(p));
        return p;
    }
    static final int EXT=0x8d65;
    public void onSurfaceCreated(GL10 gl,EGLConfig config){
        try{
            copy=program(COPY);estimate=program(MATCH);refine=program(REFINE);warp=program(WARP);
            glGenTextures(5,tex,0);glGenFramebuffers(1,fb,0);
            for(int i=0;i<5;i++){
                int type=i==3?EXT:GL_TEXTURE_2D;
                glBindTexture(type,tex[i]);
                glTexParameteri(type,GL_TEXTURE_MIN_FILTER,GL_LINEAR);glTexParameteri(type,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
                glTexParameteri(type,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);glTexParameteri(type,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
            }
            if(source!=null)source.release();
            SurfaceTexture s=new SurfaceTexture(tex[3]);source=s;
            s.setOnFrameAvailableListener(v->pending.set(true),host.ui);
            w=0;count=0;host.ui.post(()->{
                if(host.closed)return;
                SurfaceHints.request(host);
                host.attach(s);
            });
        }catch(RuntimeException e){failed=true;host.fail(e);}
    }
    static class SurfaceHints {
        static void request(Flow host){
            android.view.Surface surface=host.layer.getHolder().getSurface();
            if(surface.isValid())try{
                surface.setFrameRate(host.fps,android.view.Surface.FRAME_RATE_COMPATIBILITY_DEFAULT);
            }catch(IllegalStateException ignored){ /* surface replaced during rotation */ }
        }
    }
    public void onSurfaceChanged(GL10 gl,int x,int y){width=x;height=y;}
    void target(int index,int x,int y){
        glBindFramebuffer(GL_FRAMEBUFFER,fb[0]);
        glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,tex[index],0);
        glViewport(0,0,x,y);
    }
    void bind(int p,int unit,String name,int i){
        glActiveTexture(GL_TEXTURE0+unit);glBindTexture(i==3?EXT:GL_TEXTURE_2D,tex[i]);
        glUniform1i(glGetUniformLocation(p,name),unit);
    }
    void pair(int p){
        glUseProgram(p);bind(p,0,"a",cur^1);bind(p,1,"b",cur);
    }
    void capture(){
        glActiveTexture(GL_TEXTURE0);source.updateTexImage();
        long now=source.getTimestamp();
        if(now==stamp&&count>0)return;
        received.incrementAndGet();
        if(host.passthrough || !enabled){count=0;stamp=now;return;}
        int x=host.w,y=host.h;
        if(w!=x||h!=y){
            w=x;h=y;count=0;
            for(int i:new int[]{0,1,2,4}){
                int step=i==2?COARSE:i==4?FINE:1;
                glBindTexture(GL_TEXTURE_2D,tex[i]);
                glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,Math.max(1,w/step),Math.max(1,h/step),0,GL_RGBA,GL_UNSIGNED_BYTE,null);
            }
        }
        period=now-stamp;stamp=now;start=System.nanoTime();
        if(period<=0||period>100000000)count=0;
        cur^=1;target(cur,w,h);glUseProgram(copy);bind(copy,0,"src",3);
        source.getTransformMatrix(matrix);
        glUniformMatrix4fv(glGetUniformLocation(copy,"transform"),1,false,matrix,0);
        glDrawArrays(GL_TRIANGLES,0,3);
        if(count++==0){
            glBindTexture(GL_TEXTURE_2D,tex[cur^1]);
            glCopyTexSubImage2D(GL_TEXTURE_2D,0,0,0,0,0,w,h);
        }
        if(enabled){
            target(2,Math.max(1,w/COARSE),Math.max(1,h/COARSE));pair(estimate);glDrawArrays(GL_TRIANGLES,0,3);
            target(4,Math.max(1,w/FINE),Math.max(1,h/FINE));pair(refine);bind(refine,2,"coarse",2);
            glDrawArrays(GL_TRIANGLES,0,3);
        }
    }
    public void onDrawFrame(GL10 gl){
        if(failed)return;
        try{
            if(pending.getAndSet(false))capture();
            glBindFramebuffer(GL_FRAMEBUFFER,0);glViewport(0,0,width,height);
            glClearColor(0,0,0,0);glClear(GL_COLOR_BUFFER_BIT);
            if(host.passthrough||!enabled||count==0){interpolating=false;return;}
            long elapsed=System.nanoTime()-start;
            long interval=1000000000L/Math.max(1,Math.min(host.fps,host.screenHz));
            float t=count<2 || period<interval*1.15?1:Math.min(1,(elapsed+(host.video?0:interval))/(float)period);
            pair(warp);bind(warp,2,"field",4);
            glUniform1f(glGetUniformLocation(warp,"t"),t);
            glDrawArrays(GL_TRIANGLES,0,3);
            interpolating=t<1;
            sent.incrementAndGet();
        }catch(RuntimeException e){failed=true;host.fail(e);}
    }
}
