package cn.qingskip.app;

import android.graphics.Bitmap;
import android.graphics.Rect;
import com.google.mlkit.vision.text.Text;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** All coordinates here refer to the reduced, in-memory image. */
final class VisualRules {
    static final class Hit {
        final float x,y;
        final String kind;
        Hit(float x,float y,String kind){this.x=x; this.y=y; this.kind=kind;}
        String encode(){return kind+":"+Math.round(x*100)+":"+Math.round(y*100);}
        boolean near(String saved){
            if(saved==null || !saved.startsWith(kind+":")) return false;
            String[] a=saved.split(":");
            try {
                return a.length==3 && Math.abs(x*100-Integer.parseInt(a[1]))<4 &&
                        Math.abs(y*100-Integer.parseInt(a[2]))<4;
            } catch(NumberFormatException e){return false;}
        }
    }

    static final class Result {
        final List<Hit> hits=new ArrayList<>();
        boolean ad, blocked, readable;
        Hit choose(String saved){
            if(blocked || hits.isEmpty()) return null;
            for(Hit h:hits) if(h.near(saved)) return h;
            return hits.get(0);
        }
    }

    private static String clean(String s){
        return s.replaceAll("[\\s\\p{Z}]+","").toLowerCase(Locale.ROOT);
    }

    static Result read(Bitmap image, Text text, boolean marked, boolean rewardEnabled, boolean bili){
        int w=image.getWidth(),h=image.getHeight();
        Result out=new Result();
        out.ad=marked;
        List<Text.Line> lines=new ArrayList<>();
        boolean splash=false;
        Glyphs glyphs=new Glyphs(image);
        for(Text.TextBlock b:text.getTextBlocks()) for(Text.Line line:b.getLines()){
            lines.add(line);
            String s=clean(line.getText());
            Rect box=line.getBoundingBox();
            if(box!=null && box.width()>.08*w && box.width()<.36*w && box.height()>.01*h &&
                    box.height()<.06*h && box.width()>box.height()*2.5 && box.width()<box.height()*5.5){
                Rect padded=new Rect(box);
                padded.inset(-box.height()/5,-box.height()/5);
                if(glyphs.matches(padded,"滑动跳转") || glyphs.matches(padded,"摇一摇跳转")) splash=true;
                if(glyphs.matches(padded,"开屏广告")) out.ad=true;
            }
            if(s.matches("(互动|am|开屏|摇一摇)?广告|广告标识|广告反馈|关闭广告")) out.ad=true;
            if(s.contains("跳转详情页") || s.contains("第三方应用") || s.contains("扭动手机")
                    || s.contains("摇一摇跳转") || s.contains("滑动跳转")) splash=true;
            if(s.contains("确认支付") || s.contains("放弃奖励") || s.contains("验证码") ||
                    s.contains("输入密码") || s.contains("允许访问") || s.contains("隐私政策") ||
                    (!rewardEnabled && (s.contains("奖励") || s.contains("激励视频")))) out.blocked=true;
        }
        // A blank transition frame cannot confirm a dismissal. Custom fonts can leave
        // a valid next page with no OCR lines, so also check for real pixel contrast.
        int low=255,high=0;
        for(int y=h/8;y<h*7/8;y+=5) for(int x=w/8;x<w*7/8;x+=5){
            int tone=gray(image,x,y);
            low=Math.min(low,tone);high=Math.max(high,tone);
        }
        out.readable=high-low>55;
        out.ad|=splash;
        if(out.blocked) return out;
        for(Text.Line line:lines){
            Rect r=line.getBoundingBox();
            if(r==null || r.isEmpty() || r.width()>.55*w || r.height()>.09*h) continue;
            float x=r.exactCenterX()/w,y=r.exactCenterY()/h;
            if(y<.028 || y>.96 || x<.025 || x>.975) continue;
            String s=clean(line.getText());
            if(SkipService.explicitAd(s)){
                out.hits.add(new Hit(x,y,"ocr"));
                continue;
            }
            if((x>.25 && x<.75) || (y>.21 && y<.79)) continue;
            if(SkipService.matches(s) || (out.ad && s.matches("跳过|skip|关闭广告"))){
                out.hits.add(new Hit(x,y,"ocr"));
            } else if(splash && s.matches("[1-9][s秒]?") && ring(image,r.centerX(),r.centerY())){
                out.hits.add(new Hit(x,y,"ring"));
            }
        }
        // A feed ad or a vote alone never authorizes tapping a generic X.
        if(out.hits.isEmpty()){
            Hit pill=glyphs.pill();
            if(pill!=null && (out.ad || glyphs.hasCounter(pill))) out.hits.add(pill);
        }
        if(out.hits.isEmpty() && !bili && (splash || lines.stream().anyMatch(l->
                clean(l.getText()).matches("广告反馈|开屏广告|广告标识|关闭广告")))){
            Hit close=findCross(image);
            if(close!=null) out.hits.add(close);
            else if(splash){
                Hit timer=findTimer(image,glyphs);
                if(timer!=null) out.hits.add(timer);
            }
        }
        return out;
    }

    private static int gray(Bitmap b,int x,int y){
        int c=b.getPixel(x,y);
        return (((c>>16)&255)*3+((c>>8)&255)*6+(c&255))/10;
    }

    // Require a radial contrast edge in most directions at the same radius.
    private static boolean ring(Bitmap b,int x,int y){
        int w=b.getWidth(),h=b.getHeight();
        for(int r=w/32;r<=w/14;r+=2){
            if(x<=r+4 || y<=r+4 || x+r+4>=w || y+r+4>=h) break;
            int edges=0;
            for(int i=0;i<24;i++){
                double a=Math.PI*i/12;
                int low=255,high=0;
                for(int d=-3;d<=3;d++){
                    int v=gray(b,x+(int)Math.round((r+d)*Math.cos(a)),y+(int)Math.round((r+d)*Math.sin(a)));
                    low=Math.min(low,v); high=Math.max(high,v);
                }
                if(high-low>48) edges++;
            }
            if(edges>=20) return true;
        }
        return false;
    }

    private static Hit findTimer(Bitmap b,Glyphs glyphs){
        int w=b.getWidth(),h=b.getHeight();
        int left=w*3/4;
        for(int y=h/25;y<h/6;y+=2){
            int start=-1;
            for(int x=left;x<w;x++){
                if(gray(b,x,y)>185){
                    if(start<0)start=x;
                    continue;
                }
                int span=x-start;
                if(start>=0 && span>w*.018 && span<w*.068){
                    int cx=(start+x)/2;
                    for(int r=w/30;r<w/15;r+=2){
                        int cy=y+r;
                        if(cy+r>=h || cx+r>=w || gray(b,cx,cy+r)<170 ||
                                gray(b,cx-r,cy)<170 || gray(b,cx+r,cy)<170) continue;
                        int a=r*2/3;
                        Rect inside=new Rect(cx-a,cy-a,cx+a,cy+a);
                        for(int d=1;d<=9;d++){
                            if(glyphs.matches(inside,String.valueOf(d)) && ring(b,cx,cy))
                                return new Hit((float)cx/w,(float)cy/h,"ring");
                        }
                    }
                }
                start=-1;
            }
        }
        return null;
    }

    // Two equally colored diagonal strokes separated by four background gaps.
    private static Hit findCross(Bitmap b){
        int w=b.getWidth(),h=b.getHeight();
        int[] signs={-1,1};
        for(int y=h/24;y<h/5;y+=2) for(int x=w*4/5;x<w-w/30;x+=2){
            int center=gray(b,x,y);
            for(int d=Math.max(4,w/140);d<=w/55;d+=2){
                int delta=center-gray(b,x+d,y);
                if(Math.abs(delta)<85) break;
                boolean ok=true;
                for(int k:signs){
                    if(Math.abs(center-gray(b,x+k*d,y+d))>48 ||
                       Math.abs(center-gray(b,x+k*d,y-d))>48 ||
                       Math.abs(center-gray(b,x+k*d,y)-delta)>45 ||
                       Math.abs(center-gray(b,x,y+k*d)-delta)>45){ok=false;break;}
                }
                if(!ok) break;
                if(d>=w/88 && ring(b,x,y)) return new Hit((float)x/w,(float)y/h,"cross");
            }
        }
        return null;
    }
}
