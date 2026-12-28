package cn.daojiang.app;

import java.util.ArrayList;
import java.util.List;
import static cn.daojiang.app.Scene.*;

/** Visual checks in Scene's landscape coordinates. No fallback tap locations. */
final class Armory {
    private Armory(){}

    private static final Test INK=c->r(c)>178&&g(c)>178&&b(c)>178;
    private static final Test CYAN=c->r(c)<90&&g(c)>130&&b(c)>185&&b(c)-r(c)>110;
    private static final Test GRAY_CARD=c->r(c)>=g(c)&&r(c)-g(c)<44&&g(c)>=b(c)&&g(c)-b(c)<45
            &&b(c)>49&&r(c)<215;
    private static final Test GOLD=c->r(c)>217&&g(c)>146&&b(c)<74;
    private static final Test RED=c->r(c)>170&&g(c)<134&&r(c)-g(c)>65&&r(c)-b(c)>83;
    private static final Test LENS=c->r(c)>166&&r(c)<219&&g(c)>197&&b(c)>217&&b(c)-r(c)>21;
    private static final Test RIM=c->Math.max(r(c),Math.max(g(c),b(c)))<112;
    private static final Test HANDLE=c->r(c)>100&&r(c)-g(c)>60&&g(c)>b(c)+15&&b(c)<71;
    private static final int[] OFFSETS={0,-1,1,-2,2};

    // The lens, white glint, rim and diagonal handle belong to a single button.
    // Neither the cancel button nor the lightning bolt is used as an anchor.
    static Point magnifier(Scene s){
        if(!s.home())return null;
        Point found=null;
        for(int y=159;y<=454;y++)for(int x=449;x<=953;x++){
            if(!LENS.check(s.at(x,y))||!LENS.check(s.at(x-4,y+2))
                    ||!HANDLE.check(s.at(x+14,y+14))||!WHITE.check(s.at(x+3,y-3)))continue;
            if(s.count(x-7,y-7,15,15,LENS)<111||s.count(x+1,y-6,6,6,WHITE)<6
                    ||s.count(x-13,y-5,4,10,RIM)<10||s.count(x+10,y-5,4,10,RIM)<10
                    ||s.count(x-6,y+10,12,4,RIM)<10||s.count(x+8,y+8,13,13,HANDLE)<54
                    ||s.count(x+15,y-5,9,11,WHITE)<59||s.count(x-5,y+16,11,7,WHITE)<48)continue;
            if(found!=null&&(Math.abs(found.x()-x-4)>5||Math.abs(found.y()-y-4)>5))return null;
            found=new Point(x+4,y+4);
        }
        return found;
    }

    private static boolean frame(Scene s){
        return s.close(430,105,0x37778f,26)&&s.close(924,104,0x387488,26)
                &&s.close(965,105,0x2f4550,25)&&s.close(677,510,0x3a758c,25)
                &&s.count(325,146,9,341,SAND)>2140&&s.count(968,146,11,341,SAND)>2400;
    }

    // A complete i has blue above and below the two white strokes, including
    // when a partial extra row peeks through the bottom of the scroll area.
    private static boolean infoIcon(Scene s,int x,int y){
        return CYAN.check(s.at(x-7,y))&&CYAN.check(s.at(x+7,y))
                &&s.count(x-8,y-7,4,14,CYAN)>=48&&s.count(x+5,y-7,4,14,CYAN)>=48
                &&s.count(x-8,y-9,17,2,CYAN)>=22&&s.count(x-8,y+6,17,2,CYAN)>=20
                &&s.count(x-3,y-7,7,5,INK)>=10&&s.count(x-3,y-1,7,7,INK)>=18;
    }
    static List<Point> icons(Scene s){
        List<Point> result=new ArrayList<>();
        if(!frame(s))return result;
        for(int y=144;y<=490;y++){
            int start=result.size();
            for(int x=347;x<=859;x+=128){
                for(int dx:OFFSETS){
                    if(infoIcon(s,x+dx,y)){result.add(new Point(x+dx,y));break;}
                }
            }
            if(result.size()>start)y+=20;
        }
        return result;
    }
    static boolean grid(Scene s){return icons(s).size()>=5;}

    // White stroke counts for the fixed 正在升级 title stay visible after scrolling.
    private static final int[] BUSY_TITLE={8,49,20,65,30,18,16,57,41,58,30,16,
            18,55,30,36,54,4,40,48,58,42,61,8};
    static boolean busy(Scene s){
        if(!grid(s))return false;
        for(int x=586;x<=592;x++){
            int error=0;
            for(int i=0;i<BUSY_TITLE.length;i++)
                error+=Math.abs(BUSY_TITLE[i]-s.count(x+5*i,95,5,30,INK));
            if(error<220)return true;
        }
        // First card has a centered status label, not a cost or a lock at its foot.
        return s.count(354,165,87,74,GRAY_CARD)>5350&&s.count(369,214,48,13,INK)>72
                &&s.count(369,214,48,13,RIM)>120&&s.count(360,231,80,15,GOLD)==0;
    }

    // The caller must also OCR the project name, duration and exact 升级 label.
    // A green 补足 button has two lines, a gem and a red price or warning.
    static boolean confirm(Scene s,int from){
        if(from<1||from>=30||!s.detail()||s.currentLevel()!=from
                ||s.digit(815,155,43,33,GREEN)!=from+1||s.count(794,159,19,25,GREEN)<40
                ||s.count(650,447,361,88,RED)!=0||s.count(650,447,361,88,PINK)!=0)return false;
        Point button=s.upgradeButton();
        if(button==null||Math.abs(button.x()-957)>6||Math.abs(button.y()-501)>3)return false;
        int x=button.x(),y=button.y();
        int label=s.count(x-19,y-9,38,18,WHITE);
        if(s.count(x-44,y-21,88,42,LIME)<2500||label<55||label>210
                ||s.count(x-28,y-20,56,10,WHITE)>2||s.count(x-28,y+10,56,11,WHITE)>2
                ||s.count(x-39,y-9,18,18,WHITE)>2||s.count(x+21,y-9,18,18,WHITE)>2
                ||s.count(x-17,y-2,17,4,INK)<12||s.count(x-8,y-7,6,14,INK)<10
                ||s.count(x+1,y-7,18,14,INK)<30)return false;
        // Single gold coin followed by a white price, with the clock on its left.
        return s.count(652,474,105,54,c->r(c)<63&&g(c)<127&&b(c)<130)>3550
                &&s.count(658,485,96,32,WHITE)>32
                &&s.count(789,488,50,23,GOLD)>100&&s.count(823,489,76,23,WHITE)>32
                &&s.count(773,475,125,12,WHITE)<3&&s.count(773,514,125,13,WHITE)<3;
    }
}
