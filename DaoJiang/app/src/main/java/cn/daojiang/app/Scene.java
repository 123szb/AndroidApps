package cn.daojiang.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Coordinates are in the landscape viewport used by this version of the game. */
final class Scene {
    static final int W=1320,H=597;
    final int[] pixels;
    final int inset;
    Scene(int[] pixels){this(pixels,0);}
    Scene(int[] pixels,int inset){this.pixels=pixels;this.inset=inset;}
    static int contentWidth(int width,int height){return Math.round(width*(float)H/height);}
    static int inset(int width,int height){return (W-contentWidth(width,height))/2;}
    static float screenX(int x,int width,int height){
        return (x-inset(width,height))*width/(float)contentWidth(width,height);
    }
    private Point avatar;
    private boolean searched;
    Point assistant(){
        if(searched)return avatar;
        searched=true;
        // Detect the advisor portrait and its frame relative to the left edge.
        // Both system cutouts and in-game insets can shift the HUD.
        int left=Math.max(inset,0), right=W-left;
        if(count(left+4,490,100,88,BLUE)<390 ||
                count(right-190,17,166,121,PINK)<76 ||
                count(right-111,487,108,105,c->r(c)>203&&g(c)>128&&b(c)<110)<285)return null;
        // The international HUD can omit the left rail of blue shortcuts.
        boolean compactHud=count(right-70,67,64,138,BLUE)>750;
        for(int y=90;y<=217;y++)for(int x=left+30;x<left+191;x++){
            if(!close(x+1,y-10,0xfcaa83,39)||!close(x-2,y+18,0xec946b,40)
                    ||!close(x-27,y-22,0xd8d8cf,25)||!close(x-27,y+22,0xd8d8cf,25)
                    ||!close(x+20,y-23,0xd8d8cf,25)||!close(x-7,y-6,0x502708,44)
                    ||!close(x-12,y+5,0xb3785c,48))continue;
            if(x>=left+106&&count(x-105,y-48,49,90,BLUE)>480
                    ||x<left+85&&compactHud)return avatar=new Point(x,y);
        }
        return null;
    }
    record Point(int x,int y){}
    record Row(int y,int level,boolean busy,String name,long seconds){
        Row(int y,int level,boolean busy,String name){this(y,level,busy,name,0);}
        String title(){
            String label=name.isEmpty()?"建筑":name;
            return level>0?label+" "+level+"→"+(level+1):label;
        }
    }
    static int r(int c){return c>>16&255;}
    static int g(int c){return c>>8&255;}
    static int b(int c){return c&255;}
    int at(int x,int y){return pixels[y*W+x];}
    interface Test {boolean check(int c);}
    static final Test WHITE=c->r(c)>220&&g(c)>220&&b(c)>220;
    static final Test GREEN=c->g(c)>150&&g(c)-r(c)>62&&b(c)<136;
    static final Test LIME=c->g(c)>166&&r(c)>110&&g(c)>r(c)+24&&b(c)<115;
    static final Test BLUE=c->b(c)>148&&b(c)>r(c)+90&&g(c)>84;
    static final Test SAND=c->r(c)>207&&g(c)>188&&b(c)>145&&r(c)-b(c)>30;
    static final Test WOOD=c->r(c)>139&&r(c)>g(c)+39&&g(c)>b(c)+25&&b(c)<129;
    static final Test PINK=c->r(c)>175&&b(c)>160&&g(c)<r(c)-46&&b(c)>g(c)+45;
    int count(int x,int y,int w,int h,Test test){
        int n=0;
        for(int j=y;j<y+h;j++) for(int i=x;i<x+w;i++) if(test.check(at(i,j))) n++;
        return n;
    }
    boolean close(int x,int y,int color,int tolerance){
        int c=at(x,y);
        return Math.abs(r(c)-r(color))<tolerance && Math.abs(g(c)-g(color))<tolerance
                && Math.abs(b(c)-b(color))<tolerance;
    }
    boolean home(){return assistant()!=null;}
    // The startup notice has two actions. Only the right green button can be
    // considered, and the reader must independently match the title and text.
    Point enterGame(){
        if(!close(400,104,0x387488,29)||!close(820,105,0x387a90,29)
                ||!SAND.check(at(418,289))||!SAND.check(at(941,205))
                ||count(626,88,68,38,WHITE)<108
                ||count(474,436,140,43,c->r(c)>190&&r(c)>g(c)+67&&b(c)<110)<2300)return null;
        return greenButton(692,427,870,484,153,56);
    }
    boolean rewardOffer(){
        return close(330,93,0x3a748b,22)&&close(965,90,0x3a748a,22)
                &&close(974,107,0x364350,30)&&SAND.check(at(975,450))
                &&count(586,417,147,53,LIME)>3300&&count(606,426,106,36,WHITE)>160
                &&count(665,259,80,98,PINK)>70;
    }
    boolean login(){
        return count(587,471,145,38,LIME)>2200&&count(594,475,130,32,WHITE)>155
                &&count(539,394,251,37,c->r(c)<83&&g(c)<97&&b(c)<112)>4900
                &&(inset>100||count(1153,19,81,32,BLUE)>500);
    }
    boolean panel(){
        return close(977,99,0x377387,33)&&(close(898,88,0x3698b1,32)||close(898,88,0x38768b,24))
                &&close(319,125,0xe5d4af,34)&&count(943,125,43,390,SAND)>11000;
    }
    boolean advisor(){return panel()&&close(590,99,0x3494af,31)&&SAND.check(at(552,100));}
    boolean list(){return panel()&&close(552,100,0x3494af,31)&&SAND.check(at(590,99));}
    boolean detail(){
        return close(590,99,0x175973,31)&&close(741,99,0x185a74,36)
                &&count(967,93,26,28,WHITE)>138&&close(700,450,0x44bac8,42)
                &&count(794,106,135,26,BLUE)>2100;
    }
    // Find an isolated, single-resource speech bubble over land. A boat may have
    // several icons in one bubble. Reject the whole component and the sea around it.
    List<Point> drops(){
        ArrayList<Point> out=new ArrayList<>();
        if(!home())return out;
        boolean[] seen=new boolean[W*H];
        int[] q=new int[W*H];
        int[] steps={-1,1,-W,W};
        for(int y=84;y<554;y++)for(int x=174;x<1165;x++){
            int p=y*W+x;
            if(seen[p]||!paper(at(x,y))) continue;
            seen[p]=true; q[0]=p;
            int end=1,l=x,t=y,h=y,u=x;
            for(int k=0;k<end;k++){
                int i=q[k],a=i%W,z=i/W;
                l=Math.min(l,a);u=Math.max(u,a);t=Math.min(t,z);h=Math.max(h,z);
                if(a==0||a==W-1||z==0||z==H-1) continue;
                for(int d:steps)if(!seen[i+d]&&paper(pixels[i+d])){
                    seen[i+d]=true;q[end++]=i+d;
                }
            }
            if(u-l<20||u-l>33||h-t<19||h-t>34||end<200||t<80||h>568||l<172||u>1167)continue;
            int cx=(l+u)/2, cy=(t+h)/2;
            if(count(cx-9,t+2,19,2,Scene::paper)<24
                ||count(cx-1,cy-2,4,5,Scene::paper)>5
                ||count(l+1,cy-6,2,12,Scene::paper)<12
                ||count(u-2,cy-6,2,12,Scene::paper)<12)continue;
            if(cy>558||cx<inset+100||cx>W-inset-88||cy<93
                    ||cx<inset+244&&cy<210||cy>460&&cx>W-inset-242
                    ||cx>387&&cx<548&&cy>=448)continue;
            int sea=count(cx-49,cy-13,99,Math.min(62,H-cy+13),c->g(c)>117&&b(c)>125&&r(c)<109&&g(c)>r(c)+43&&b(c)>r(c)+43&&b(c)-g(c)<34);
            int land=count(cx-61,cy-19,123,Math.min(69,H-cy+19),c->g(c)>94&&g(c)>r(c)+17&&r(c)>b(c)+25);
            if(sea>370)continue;
            // Winter islands replace grass with blue-white snow. Require a
            // broad patch around the bubble, well above the size of its paper.
            if(land<100){
                Test snow=c->r(c)>155&&b(c)>175&&g(c)>r(c)&&b(c)>r(c)
                        &&g(c)-r(c)<30&&b(c)-r(c)<39;
                if(sea>115||count(cx-61,cy-19,123,Math.min(69,H-cy+19),snow)<1800)continue;
            }
            int gold=count(cx-8,cy-9,17,17,c->r(c)>226&&g(c)>143&&g(c)<240&&b(c)<77);
            int wood=count(cx-9,cy-8,19,16,WOOD);
            int stone=count(cx-9,cy-8,19,16,c->r(c)>161&&r(c)-g(c)>14&&r(c)-g(c)<53&&g(c)-b(c)>9&&g(c)-b(c)<34);
            int iron=count(cx-10,cy-8,21,16,c->b(c)-r(c)>17&&b(c)>112&&r(c)>56&&b(c)-g(c)>12&&b(c)-r(c)<68);
            if(gold>70||wood>48||stone>60||iron>41)out.add(new Point(cx,cy));
        }
        return out;
    }
    static boolean paper(int c){return r(c)>233&&g(c)>230&&b(c)>221&&r(c)-b(c)<27;}
    Point arrow(){
        if(!home())return null;
        for(int y=169;y<485;y+=2)for(int x=451;x<874;x+=2){
            if(!GREEN.check(at(x,y))||!GREEN.check(at(x,y+10))
                    ||!GREEN.check(at(x-8,y-3))||!GREEN.check(at(x+8,y-3))) continue;
            if(count(x-4,y-9,9,20,GREEN)<146 || count(x-21,y-11,8,25,WHITE)<95
                    ||count(x+14,y-11,8,25,WHITE)<95||count(x-77,y-17,32,32,BLUE)<325
                    ||count(x-68,y-10,15,21,WHITE)<40)continue;
            return new Point(x,y);
        }
        return null;
    }
    // Read linked white/green digit pairs independently. The two values must be consecutive.
    static final int[][] DIGITS={
        {14,31,27,51,51,51,54,62,28},{7,15,14,14,12,28,28,56,56},
        {14,31,27,7,14,28,56,62,60},{31,31,6,12,30,6,2,62,28},
        {12,27,27,27,55,63,62,6,14},{31,31,24,60,31,7,54,62,60},
        {6,15,24,56,60,62,51,62,28},{31,63,14,14,12,28,24,56,48},
        {14,31,27,30,30,55,54,62,60},{12,30,55,63,31,7,6,28,24},
        {8,27,31,63,62,63,62,14,4},{15,31,14,12,28,30,2,62,28}};
    int digit(int x,int y,int w,int h,Test ink){
        boolean[] mark=new boolean[w*h];
        int[] q=new int[w*h];
        int value=0;
        for(int i=0;i<w;i++)for(int j=0;j<h;j++){
            int p=j*w+i;
            if(mark[p]||!ink.check(at(x+i,y+j)))continue;
            int l=i,t=j,r=i,d=j,end=1;
            q[0]=p;mark[p]=true;
            for(int o=0;o<end;o++){
                int a=q[o]%w,k=q[o]/w;
                l=Math.min(l,a);r=Math.max(r,a);t=Math.min(t,k);d=Math.max(d,k);
                for(int nx=Math.max(0,a-1);nx<=Math.min(w-1,a+1);nx++)
                    for(int ny=Math.max(0,k-1);ny<=Math.min(h-1,k+1);ny++){
                        int f=ny*w+nx;
                        if(!mark[f]&&ink.check(at(x+nx,y+ny))){mark[f]=true;q[end++]=f;}
                    }
            }
            if(end<15)continue;
            int a=r-l+1,k=d-t+1;
            if(k<13||k>23||a<4||a>k*.98)return -1;
            int best=-1,min=16;
            for(int n=0;n<DIGITS.length;n++){
                if(n==1&&a>k*.52)continue;
                int err=0;
                for(int yy=0;yy<9;yy++)for(int xx=0;xx<6;xx++){
                    int left=l+Math.round(xx*a/6f),right=l+Math.round((xx+1)*a/6f);
                    int top=t+Math.round(yy*k/9f),bottom=t+Math.round((yy+1)*k/9f);
                    int hits=0;
                    for(int s=0;s<end;s++)if(q[s]%w>=left&&q[s]%w<right&&q[s]/w>=top&&q[s]/w<bottom)hits++;
                    if((2*hits>=(right-left)*(bottom-top))!=((DIGITS[n][yy]&(32>>xx))!=0))err++;
                }
                if(err<min){min=err;best=n==10?4:n==11?3:n;}
            }
            if(a<k*.48)best=1;
            if(best<0||value==0&&best==0)return -1;
            value=value*10+best;
        }
        return value;
    }
    List<Row> rows(){
        List<Row> rows=new ArrayList<>();
        if(!list())return rows;
        int begin=0;
        for(int j=119;j<=539;j++){
            if(count(586,j,35,1,BLUE)>8){
                if(begin==0)begin=j;
            }else if(begin>0){
                int y=(begin+j)/2+2,length=j-begin;begin=0;
                if(y<139||y>520||length<14||length>24)continue;
                int curr=digit(548,y-14,37,29,WHITE);
                int target=digit(620,y-14,39,29,GREEN);
                boolean busy=count(687,y-22,38,44,c->b(c)>120&&b(c)-r(c)>12&&b(c)-r(c)<67&&g(c)>117)>130
                        &&count(678,y-13,35,28,WOOD)<33;
                if(busy || (curr>=1&&curr<=30&&target==curr+1 &&count(678,y-14,35,28,WOOD)>85))
                    rows.add(new Row(y,curr==target-1?curr:0,busy,""));
            }
        }
        return rows;
    }
    boolean confirm(int from){
        // The instant-finish button is in the left half. Only inspect the
        // normal resource panel here. The gesture layer independently enforces this.
        return from>=1&&from<=30&&detail()&&close(331,510,0x1fadbd,36)&&digit(815,155,43,33,GREEN)==from+1
                &&currentLevel()==from
                &&count(909,477,92,46,LIME)>2750 &&count(933,487,44,26,WHITE)>45
                &&count(765,472,139,58,WOOD)>40
                &&count(755,464,257,69,PINK)==0
                &&count(763,473,140,56,c->r(c)>200&&g(c)<114&&b(c)<108)<12
                &&count(652,474,106,54,c->r(c)<63&&g(c)<127&&b(c)<130)>3550;
    }
    Point upgradeButton(){
        if(!detail())return null;
        return greenButton(891,456,1014,542,112,62);
    }
    private Point greenButton(int x0,int y0,int x1,int y1,int maxWidth,int maxHeight){
        int left=x1,right=0,top=y1,bottom=0;
        for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++){
            if(!LIME.check(at(x,y)))continue;
            left=Math.min(x,left);right=Math.max(x,right);top=Math.min(y,top);bottom=Math.max(y,bottom);
        }
        if(right-left<76||right-left>maxWidth||bottom-top<36||bottom-top>maxHeight)return null;
        return new Point((right+left)/2,(top+bottom)/2);
    }
    boolean factory(){
        return count(324,65,135,28,WHITE)>400 && close(817,91,0x3594af,39)
                &&SAND.check(at(543,87))&&BLUE.check(at(867,89));
    }
    boolean grid(){
        return count(324,65,135,28,WHITE)>400&&SAND.check(at(867,89))
                &&BLUE.check(at(543,87))&&SAND.check(at(1007,108))&&close(338,507,0x3a738a,37);
    }
    boolean info(){
        return close(590,99,0x175973,31)&&count(967,93,26,28,WHITE)>138
                &&count(659,106,125,26,BLUE)>2050&&close(338,507,0x2d3d58,42);
    }
    boolean flameTitle(){
        // A second check for the six-character heading when OCR confuses 焰.
        if(!close(470,320,0x541007,54)||!close(508,324,0xfcb282,44)
                ||!close(387,302,0x411d23,42)||!close(476,284,0xc6b986,43))return false;
        int[] strokeCounts={5,77,34,58,39,39,39,45,51,9,48,26,22,22,57,43,33,47,25,42,35,64,12,40,58,48,19,0};
        for(int start=295;start<=299;start++){
            int error=0;
            for(int i=0;i<strokeCounts.length;i++)error+=Math.abs(strokeCounts[i]-
                    count(start+6*i,95,6,39,c->Math.min(r(c),Math.min(g(c),b(c)))>178));
            if(error<216)return true;
        }
        return false;
    }
    String rowLabel(int y,String ocr){
        Test dark=c->r(c)<119&&g(c)<119&&b(c)<119;
        int tail=count(469,y-13,41,30,dark);
        int navy=count(316,y-19,46,37,c->b(c)-r(c)>47&&b(c)>90);
        if(navy>240&&tail>38&&count(364,y-13,150,30,dark)>710
                &&count(482,y-13,30,30,dark)>19)return "原型部队工厂";
        if(count(435,y-13,64,30,dark)<15&&navy==0){
            int wood=count(316,y-19,46,37,c->r(c)-g(c)>26&&g(c)-b(c)>15&&b(c)<116);
            int strokes=count(364,y-13,70,30,dark);
            if(strokes>430&&strokes<568&&count(371,y-13,8,30,dark)<85){
                if(wood>115&&wood<227)return "迫击炮";
                if(wood<12&&count(316,y-19,46,37,c->g(c)>b(c)+12&&r(c)<132&&g(c)>54)>43)
                    return "加农炮";
            }
        }
        return ocr;
    }
    boolean workerIcon(){
        if(!advisor())return false;
        for(int y:new int[]{165,276,394}){
            int wood=count(333,y-43,78,86,c->r(c)>138&&r(c)>g(c)+44&&g(c)>b(c)+40&&b(c)<100);
            int metal=count(333,y-43,78,86,c->r(c)>63&&r(c)<180&&Math.abs(g(c)-r(c))<16&&Math.abs(g(c)-b(c))<32);
            if(wood>260&&wood<440&&metal>410&&metal<770)return true;
        }
        return false;
    }
    boolean researchConfirm(int from){
        return from>0&&from<31&&detail()&&currentLevel()==from&&digit(815,155,43,33,GREEN)==from+1
                &&close(338,507,0x2d3d58,42)&&close(552,172,0x5789ab,33)
                &&count(918,480,82,45,LIME)>2180 &&count(936,486,47,28,WHITE)>38
                &&count(755,464,257,69,PINK)==0&&count(810,487,24,26,BLUE)>38
                &&count(763,473,148,56,c->r(c)>200&&g(c)<114&&b(c)<108)<10;
    }
    Point troop(int i){
        if(!grid()||i<0||i>=15)return null;
        boolean bottom=i>=8;
        int x=372+i%4*160,y=(bottom?217:121)+(i/4-(bottom?2:0))*148;
        return count(x-10,y-10,21,20,BLUE)>180&&count(x-7,y-10,14,21,WHITE)>20?new Point(x,y):null;
    }
    // A busy factory shows a red cancel icon and blue lightning bolt.
    // Read only the adjacent clock. These buttons are never a gesture target.
    boolean busyFactory(){
        if(!home())return false;
        return count(588,319,35,35,c->r(c)>110&&r(c)>g(c)+65&&b(c)<80)>115
                &&count(699,307,51,49,c->g(c)>155&&b(c)>195&&b(c)-r(c)>45)>510
                &&count(639,326,52,40,c->b(c)>88&&b(c)-r(c)>54&&r(c)<105)>380
                &&count(631,286,92,25,WHITE)>55;
    }
    int currentLevel(){
        if(!detail()&&!info())return 0;
        int edge=663;
        while(edge<705&&count(edge,160,1,26,WHITE)==0)edge++;
        // Exclude the trailing 级 glyph, retaining both digits at level 10+.
        int end=727;
        while(end>edge&&count(end,160,1,26,WHITE)==0)end--;
        int right=end-17;
        if(right<=edge||right-edge>31)return 0;
        return digit(edge,160,right-edge,26,WHITE);
    }
    Point factoryIcon(){
        if(!home())return null;
        for(int y=165;y<447;y+=2)for(int x=476;x<957;x+=2){
            if(!GREEN.check(at(x,y))||!GREEN.check(at(x,y+11)))continue;
            for(int offset=48;offset<=88;offset+=2){
                int cy=y-offset/6;
                if(count(x-offset-14,cy-13,28,26,BLUE)<330
                        ||count(x-offset-5,cy-14,10,28,WHITE)<59
                        ||count(x+offset-17,cy-14,34,28,c->b(c)>90&&b(c)-r(c)>52&&r(c)<100)<315
                        ||count(x+offset-24,cy-20,48,40,c->r(c)>197&&g(c)>197&&b(c)>197)<300)continue;
                return new Point(x+offset,cy);
            }
        }
        return null;
    }
    int pageKey(){
        int[] samples=new int[399];
        for(int j=0;j<399;j++)samples[j]=count(550,126+j,110,1,c->r(c)<108&&g(c)<108);
        return Arrays.hashCode(samples);
    }
}
