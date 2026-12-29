package cn.daojiang.app;

/** Read the small white countdown on a busy builder row. A normal OCR pass
 * still handles hours, days and unknown font scales. Never use this for costs. */
final class MinuteClock {
    private MinuteClock(){}
    // Six-column occupancy, top to bottom. 10 and 11 are 分 and 秒.
    private static final int[][] SHAPES={
        {30,50,35,35,35,35,50,30,28},{63,15,15,15,15,15,15,15,15},
        {30,55,3,6,12,24,24,63,63},{62,14,12,30,7,3,7,62,28},
        {4,12,24,22,62,63,6,6,6},{62,48,48,62,7,3,7,62,28},
        {30,18,48,62,51,51,51,30,12},{63,55,6,14,12,8,24,24,16},
        {30,51,51,30,55,51,51,31,28},{28,54,35,63,31,3,6,30,28},
        {16,18,0,63,10,2,18,18,36},{16,4,17,25,16,49,2,4,8},
        {63,15,7,7,7,7,7,7,7},{28,54,54,30,55,35,35,62,28},
        {30,51,51,49,49,51,51,30,12},{30,48,32,62,50,35,50,30,28},
        {16,16,17,25,16,49,18,20,24},{12,8,24,54,62,63,14,6,6}
    };
    private static final int[] VALUES={0,1,2,3,4,5,6,7,8,9,10,11,1,8,0,6,11,4};
    private static int split(int n,int count,int i){
        return n/count*i+Math.min(n%count,i);
    }
    private static int glyph(boolean[] ink,int width,int left,int right,int top,int bottom){
        int w=right-left,h=bottom-top;
        if(w<6||h<12||w>h*1.25)return -1;
        int[] bits=new int[9];
        for(int y=0;y<9;y++)for(int x=0;x<6;x++){
            int l=left+split(w,6,x),r=left+split(w,6,x+1);
            int t=top+split(h,9,y),b=top+split(h,9,y+1);
            int hits=0;
            for(int j=t;j<b;j++)for(int i=l;i<r;i++)if(ink[j*width+i])hits++;
            if(2*hits>(b-t)*(r-l))bits[y]|=32>>x;
        }
        int best=7,answer=-1;
        for(int n=0;n<SHAPES.length;n++){
            int error=0;
            for(int i=0;i<9;i++)error+=Integer.bitCount(bits[i]^SHAPES[n][i]);
            if(error<best){best=error;answer=VALUES[n];}
            else if(error==best&&answer!=VALUES[n])answer=-1;
        }
        return answer;
    }
    static long read(int[] pixels,int width,int height,int threshold){
        boolean[] ink=new boolean[width*height];
        int begin=-1,top=height,bottom=0;
        StringBuilder text=new StringBuilder();
        for(int x=0;x<=width;x++){
            boolean occupied=false;
            if(x<width)for(int y=0;y<height;y++){
                int i=y*width+x,c=pixels[i];
                if(Math.min(Scene.b(c),Math.min(Scene.r(c),Scene.g(c)))<=threshold)continue;
                ink[i]=occupied=true;top=Math.min(top,y);bottom=Math.max(bottom,y+1);
            }
            if(occupied){if(begin<0)begin=x;continue;}
            if(begin<0)continue;
            int value=glyph(ink,width,begin,x,top,bottom);
            if(value<0)return 0;
            text.append("0123456789分秒".charAt(value));
            begin=-1;top=height;bottom=0;
        }
        String result=text.toString();
        return result.matches("[1-5]?[0-9]分[1-5]?[0-9]秒")?Rules.seconds(result):0;
    }
}
