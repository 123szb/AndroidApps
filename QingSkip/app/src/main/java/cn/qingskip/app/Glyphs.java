package cn.qingskip.app;

import android.graphics.*;
import java.util.HashMap;
import java.util.Map;

/** Match short, known labels rendered with the device's current font. No captured glyphs persist. */
final class Glyphs {
    private final Map<String,float[]> templates=new HashMap<>();
    private final Bitmap image;
    Glyphs(Bitmap image){ this.image=image; }

    private float[] template(String s){
        return templates.computeIfAbsent(s,key->{
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setTextSize(44);p.setColor(Color.WHITE);
            Bitmap b=Bitmap.createBitmap((int)p.measureText(key)+20,80,Bitmap.Config.ARGB_8888);
            Canvas c=new Canvas(b);
            c.drawColor(Color.BLACK);
            c.drawText(key,10,56,p);
            float[] m=mask(b,new Rect(0,0,b.getWidth(),b.getHeight()),true,key.length());
            b.recycle();
            return m;
        });
    }

    private static float[] mask(Bitmap b,Rect rect,boolean white,int letters){
        Rect r=new Rect(rect);
        if(!r.intersect(0,0,b.getWidth(),b.getHeight())) return null;
        int w=r.width(),h=r.height();
        if(w<8 || h<10 || w*h>90000) return null;
        int[] pixels=new int[w*h];
        b.getPixels(pixels,0,w,r.left,r.top,w,h);
        int low=255,high=0;
        for(int i=0;i<pixels.length;i++){
            int v=Color.green(pixels[i]);
            pixels[i]=white?v:255-v;
            low=Math.min(low,pixels[i]); high=Math.max(high,pixels[i]);
        }
        if(high-low<45) return null;
        int cut=low+(high-low)*40/100;
        int l=w,t=h,right=0,bottom=0,n=0;
        for(int i=0;i<pixels.length;i++) if(pixels[i]>cut){
            int x=i%w,y=i/w;
            l=Math.min(l,x);t=Math.min(t,y);right=Math.max(right,x);bottom=Math.max(bottom,y);n++;
        }
        int width=right-l+1,height=bottom-t+1;
        if(height<9 || width<height*letters*(letters==1?.25:.66) || width>height*letters*1.65 ||
                n<width*height*.045 || n>width*height*.46) return null;
        int cols=letters*10;
        float[] bins=new float[cols*10];
        for(int y=t;y<=bottom;y++) for(int x=l;x<=right;x++) if(pixels[y*w+x]>cut){
            float u=(x-l+.5f)*cols/width-.5f,v=(y-t+.5f)*10/height-.5f;
            for(int j=Math.max(0,(int)v);j<=Math.min(9,(int)v+1);j++)
                for(int k=Math.max(0,(int)u);k<=Math.min(cols-1,(int)u+1);k++)
                    bins[j*cols+k]+=Math.max(0,1-Math.abs(u-k))*Math.max(0,1-Math.abs(v-j));
        }
        float norm=0;
        for(float f:bins) norm+=f*f;
        for(int i=0;i<bins.length;i++) bins[i]/=(float)Math.sqrt(norm);
        return bins;
    }

    boolean matches(Rect rect,String label){
        float[] ref=template(label);
        if(ref==null) return false;
        for(int parity=0;parity<2;parity++){
            float[] m=mask(image,rect,parity==0,label.length());
            if(m==null) continue;
            float dot=0;
            for(int i=0;i<m.length;i++) dot+=ref[i]*m[i];
            if(dot>.895f) return true;
        }
        return false;
    }

    // Project bright ink onto rows and columns of a dark, rounded skip button.
    private Rect counter;
    boolean hasCounter(VisualRules.Hit pill){
        if(counter==null) return false;
        for(int i=1;i<=9;i++) if(matches(counter,Integer.toString(i))) return true;
        return false;
    }

    VisualRules.Hit pill(){
        int w=image.getWidth(),h=image.getHeight(),x0=w*70/100,y0=h/30;
        int width=w-x0,height=h/7;
        int[] pix=new int[width*height];
        image.getPixels(pix,0,width,x0,y0,width,height);
        for(int i=0;i<pix.length;i++){
            int c=pix[i];
            pix[i]=Math.min(Color.red(c),Math.min(Color.blue(c),Color.green(c)));
        }
        int top=-1;
        for(int y=0;y<height;y++){
            int n=0;
            for(int x=0;x<width;x++) if(pix[y*width+x]>207)n++;
            if(n>0 && n<width*.55){if(top<0)top=y; continue;}
            int size=y-top;
            if(top>=0 && size>w*.016 && size<w*.065){
                int right=-1;
                for(int x=width-1;x>=0;x--){
                    boolean ink=false;
                    for(int j=top;j<y;j++) if(pix[j*width+x]>207){ink=true;break;}
                    if(!ink) continue;
                    if(right<0) right=x;
                    if(right-x<size*1.75) continue;
                    if(right-x>size*2.75) break;
                    if(x>0 && pix[(top+size/2)*width+x-1]>207) continue;
                    Rect box=new Rect(x0+x,y0+top,x0+right+1,y0+y);
                    if(matches(box,"跳过")){
                        int cx=box.centerX(),cy=box.centerY();
                        // Require a contrasting bar extending beyond the text, not plain subtitles.
                        int above=cy-size,below=cy+size;
                        if(above<0 || below>=h) continue;
                        int bg=Color.green(image.getPixel(cx,above));
                        if(cx-2*size<0 || cx+size>=w || bg>190 || Math.abs(bg-Color.green(image.getPixel(cx,below)))>26) continue;
                        int outside=Color.green(image.getPixel(cx,cy-2*size));
                        if(Math.abs(outside-bg)<18 && Math.abs(Color.green(image.getPixel(cx,cy+2*size))-bg)<18) continue;
                        counter=new Rect(box.left-size,box.top-2,box.left-1,box.bottom+2);
                        return new VisualRules.Hit((float)cx/w,(float)cy/h,"glyph");
                    }
                }
            }
            top=-1;
        }
        return null;
    }
}
