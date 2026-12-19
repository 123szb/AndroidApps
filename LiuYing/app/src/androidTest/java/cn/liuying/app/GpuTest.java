package cn.liuying.app;

import android.app.Instrumentation;
import android.opengl.*;
import android.os.Bundle;
import static android.opengl.EGL14.*;
import static android.opengl.GLES30.*;

public class GpuTest extends Instrumentation {
    public void onCreate(Bundle args){super.onCreate(args);start();}
    public void onStart(){
        Bundle result=new Bundle();
        try{
            EGLDisplay d=eglGetDisplay(EGL_DEFAULT_DISPLAY);
            int[] n=new int[1];
            if(!eglInitialize(d,n,0,n,0))throw new IllegalStateException("eglInitialize");
            EGLConfig[] configs=new EGLConfig[1];
            int[] attrs={EGL_RENDERABLE_TYPE,64,EGL_SURFACE_TYPE,EGL_PBUFFER_BIT,EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_NONE};
            eglChooseConfig(d,attrs,0,configs,0,1,n,0);
            EGLContext c=eglCreateContext(d,configs[0],EGL_NO_CONTEXT,new int[]{EGL_CONTEXT_CLIENT_VERSION,3,EGL_NONE},0);
            EGLSurface s=eglCreatePbufferSurface(d,configs[0],new int[]{EGL_WIDTH,1216,EGL_HEIGHT,2688,EGL_NONE},0);
            if(!eglMakeCurrent(d,s,s,c))throw new IllegalStateException("context");
            Engine e=new Engine(null);
            e.estimate=e.program(Engine.MATCH);e.refine=e.program(Engine.REFINE);e.warp=e.program(Engine.WARP);
            glGenTextures(5,e.tex,0);glGenFramebuffers(1,e.fb,0);
            for(int w:new int[]{720,1216}){
                int h=w==720?1592:2688;
                for(int i:new int[]{0,1,2,4}){
                    int div=i==2?Engine.COARSE:i==4?Engine.FINE:1;
                    glBindTexture(GL_TEXTURE_2D,e.tex[i]);
                    glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
                    glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
                    glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
                    glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
                    glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,w/div,h/div,0,GL_RGBA,GL_UNSIGNED_BYTE,null);
                }
                for(int size:new int[]{160,24})for(int shift:new int[]{4,8,10,18}) {
                    if(size==24 && shift>10)continue;
                    for(int i=0;i<2;i++){
                        e.target(i,w,h);
                        glClearColor(0,0,0,1);glClear(GL_COLOR_BUFFER_BIT);
                        glEnable(GL_SCISSOR_TEST);glClearColor(.9f,.6f,.1f,1);
                        for(int x=i*shift;x<w;x+=size){
                            glScissor(x,0,size/2,h);glClear(GL_COLOR_BUFFER_BIT);
                        }
                        glDisable(GL_SCISSOR_TEST);
                    }
                    long[] samples=new long[100];
                    for(int k=-10;k<(shift==8?100:2);k++){
                        long start=System.nanoTime();
                        e.cur=k&1;
                        e.target(2,w/Engine.COARSE,h/Engine.COARSE);e.pair(e.estimate);glDrawArrays(GL_TRIANGLES,0,3);
                        e.target(4,w/Engine.FINE,h/Engine.FINE);e.pair(e.refine);e.bind(e.refine,2,"coarse",2);glDrawArrays(GL_TRIANGLES,0,3);
                        glBindFramebuffer(GL_FRAMEBUFFER,0);glViewport(0,0,w,h);
                        e.pair(e.warp);e.bind(e.warp,2,"field",4);
                        for(float t:new float[]{.5f,1f}){
                            glUniform1f(glGetUniformLocation(e.warp,"t"),t);glDrawArrays(GL_TRIANGLES,0,3);
                            glFinish();
                        }
                        if(k>=0)samples[k]=System.nanoTime()-start;
                        if(glGetError()!=0)throw new IllegalStateException("GL error");
                    }
                    // Compare a synthesized midpoint against exact half-displacement.
                    glUniform1f(glGetUniformLocation(e.warp,"t"),.5f);
                    glDrawArrays(GL_TRIANGLES,0,3);
                    java.nio.ByteBuffer scan=java.nio.ByteBuffer.allocateDirect(4*w);
                    glReadPixels(0,h/2,w,1,GL_RGBA,GL_UNSIGNED_BYTE,scan);
                    double err=0,original=0;
                    for(int x=size;x<w-size;x++){
                        int expected=(x-shift/2)%size<size/2?230:0;
                        err+=Math.abs((scan.get(x*4)&255)-expected);
                        original+=Math.abs((x%size<size/2?230:0)-expected);
                    }
                    result.putString("error_"+w+"_"+size+"_"+shift,"relative MAE "+err/original);
                    if(shift!=8)continue;
                    java.util.Arrays.sort(samples);
                    result.putString(w+"px_"+size+"stripe", "pair p50="+samples[49]/1e6+"ms p95="+samples[94]/1e6+"ms");
                }
            }
            eglMakeCurrent(d,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT);
            eglDestroySurface(d,s);eglDestroyContext(d,c);eglTerminate(d);
            finish(-1,result);
        }catch(Throwable t){result.putString("failure",t.toString());finish(0,result);}
    }
}
