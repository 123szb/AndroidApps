package cn.daojiang.app;

import android.graphics.Bitmap;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import static cn.daojiang.app.Scene.*;

/** Re-read one specific 0/N card before entering the game's placement preview. */
final class Catalog {
    record Offer(String name,Point point,long seconds){}
    private static final int[] TABS={375,562,750,938};
    private static final Pattern UNLOCK=Pattern.compile("司令部升至([1-9][0-9]?)级以解锁");
    private static final Pattern COUNT=Pattern.compile("([0-9]{1,2})/([1-9][0-9]?)$");
    private static final Scene.Test CARD=c->r(c)>185&&g(c)>162&&b(c)>125&&r(c)-b(c)>23&&r(c)-b(c)<75;
    private static final Scene.Test GREY=c->r(c)>86&&r(c)<171&&g(c)<160&&b(c)>70&&r(c)>b(c)&&r(c)-b(c)<43;

    private Catalog(){}
    static Point hammer(Scene s){
        if(!s.home())return null;
        int left=Math.max(0,s.inset);
        // Handle, two ends of the metal head, and blue background on both sides.
        for(int y=505;y<556;y++)for(int x=left+32;x<left+106;x++){
            if(!s.close(x-8,y+11,0xc07b2e,39)||!s.close(x-17,y+22,0xc4812f,39)
                    ||!s.close(x+4,y-21,0xd8cdab,36)||!s.close(x+21,y,0xccc2a0,39)
                    ||!s.close(x-16,y,0x76c9f2,32)||!s.close(x+14,y+18,0x76c8ef,32))continue;
            if(s.count(x-25,y+1,26,34,WOOD)>205&&s.count(x-28,y-4,55,32,BLUE)>540)
                return new Point(x,y);
        }
        return null;
    }

    static Point tabButton(int i){
        return i>=0&&i<3?new Point(TABS[i],571):null;
    }
    static boolean menu(Scene s){return active(s)>=0;}
    static int tab(Scene s){
        int i=active(s);
        return i==3?-1:i; // Decorations are outside the upgrade plan.
    }
    private static int active(Scene s){
        if(s.count(329,547,658,6,SAND)<3200||
                !s.close(309,593,0x4a7d9a,25)||!s.close(1003,593,0x4a7d9a,25))return -1;
        int selected=-1;
        for(int i=0;i<TABS.length;i++){
            int x=TABS[i]-70;
            int sand=s.count(x,558,140,25,SAND),blue=s.count(x,558,140,25,BLUE);
            if(sand>1350&&blue<240&&selected<0)selected=i;
            else if(blue<1260||sand>540)return -1;
        }
        return selected>=0&&centers(s).size()>=2?selected:-1;
    }

    private static List<Integer> centers(Scene s){
        List<Integer> result=new ArrayList<>();
        int left=Math.max(0,s.inset),end=W-left,begin=-1;
        // A beige strip spans each full card from the title to the description.
        // Ignore the cropped cards at the edges of a scrolled carousel.
        for(int x=left;x<=end;x++){
            if(x<end&&s.count(x,353,1,85,CARD)>25){
                if(begin<0)begin=x;
            }else if(begin>=0){
                if(x-begin>=178&&x-begin<=193&&begin>left&&x<end)
                    result.add((begin+x)/2);
                begin=-1;
            }
        }
        return result;
    }

    static Map<String,String> read(Scene s,Reader reader,Bitmap raw)throws Exception{
        Map<String,String> result=new LinkedHashMap<>();
        if(tab(s)<0)return result;
        for(int x:centers(s)){
            boolean grey=s.count(x-82,445,164,84,GREY)>8800;
            String words=card(raw,reader,x,grey);
            String name=title(words);
            if(name==null)continue;
            String status=classify(words.substring(name.length()),grey);
            if(status!=null)result.put(name,status);
        }
        return result;
    }

    static Offer offer(Scene s,Reader reader,Bitmap raw,String target)throws Exception{
        if(tab(s)<0||!Plan.BUILDINGS.contains(target))return null;
        Offer result=null;
        for(int x:centers(s)){
            if(!Placement.ordinaryCard(s,x))continue;
            String words=card(raw,reader,x,false).replace('／','/');
            if(!target.equals(title(words))||!words.substring(target.length()).matches("0/[1-9][0-9]?"))continue;
            long seconds=reader.time(raw,x-90,519,90,15);
            if(seconds==0)seconds=reader.time(raw,x-90,518,56,17);
            if(seconds==0){
                String clock=reader.read(raw,x-90,505,116,29,false);
                seconds=Rules.seconds(clock.replaceFirst("^建造时间[：:]?",""));
            }
            if(seconds<=0||seconds>7*86400||result!=null)return null;
            result=new Offer(target,new Point(x,389),seconds);
        }
        return result;
    }

    private static String title(String words){
        for(String[] group:Plan.GROUPS)for(int i=1;i<group.length;i++){
            String name=group[i];
            // HQ is mentioned in every lock notice, but is never a new building card.
            if(!"司令部".equals(name)&&words.startsWith(name))return name;
        }
        return null;
    }
    private static String classify(String words,boolean grey){
        if(grey){
            if(words.contains("建造更多")||words.contains("数量已达上限"))return "已建造";
            if(!words.contains("解锁"))return null;
            Matcher m=UNLOCK.matcher(words);
            return m.find()&&Integer.parseInt(m.group(1))<=40?
                    "未解锁 · 司令部"+m.group(1)+"级":"未解锁";
        }
        Matcher m=COUNT.matcher(words.replace('／','/').replace('O','0'));
        if(!m.find())return null;
        int built=Integer.parseInt(m.group(1)),allowed=Integer.parseInt(m.group(2));
        if(built>allowed)return null;
        return built==0?"未建造":"已建造";
    }

    /** Keep the white title and the notice (or lower-right owned/allowed count)
     * in one crop. Ignore costs, descriptive text and neighboring cards. */
    private static String card(Bitmap raw,Reader reader,int center,boolean grey)throws Exception{
        float scale=raw.getHeight()/(float)H;
        int left=Math.round((center-inset(raw.getWidth(),raw.getHeight())-86)*scale);
        int top=Math.round(370*scale),w=Math.round(180*scale),h=Math.round(164*scale);
        if(left<0||left+w>raw.getWidth())return "";
        int[] data=new int[w*h];
        raw.getPixels(data,0,w,left,top,w,h);
        for(int i=0;i<data.length;i++){
            float y=i/w/scale;
            int c=data[i],light=Math.min(r(c),Math.min(g(c),b(c)));
            boolean ink=y<35?light>222:grey?y>=80&&y<150&&light>177:
                    y>=149&&i%w>134*scale&&i%w<176*scale&&light>202;
            data[i]=ink?0xff000000:0xffffffff;
        }
        Bitmap crop=Bitmap.createBitmap(data,w,h,Bitmap.Config.ARGB_8888);
        try{
            return reader.read(crop,inset(w,h),0,contentWidth(w,h)-1,H,false);
        }finally{crop.recycle();}
    }
}
