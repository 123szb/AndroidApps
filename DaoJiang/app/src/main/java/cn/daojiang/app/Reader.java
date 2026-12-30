package cn.daojiang.app;

import android.graphics.Bitmap;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import java.util.concurrent.TimeUnit;

/** Run on the single capture worker. Only small game regions are passed to local OCR. */
final class Reader {
    private TextRecognizer client;
    void close(){ if(client!=null) client.close(); }
    String read(Bitmap src,int x,int y,int w,int h,boolean inverse)throws Exception{
        if(client==null)client=TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
        float scale=src.getHeight()/(float)Scene.H;
        x-=Scene.inset(src.getWidth(),src.getHeight());
        if(x<0||x+w>Scene.contentWidth(src.getWidth(),src.getHeight()))return "";
        int sw=Math.round(scale*w),sh=Math.round(scale*h);
        int[] data=new int[sw*sh];
        src.getPixels(data,0,sw,Math.round(scale*x),Math.round(scale*y),sw,sh);
        if(inverse)for(int i=0;i<data.length;i++){
            int v=255-Math.min(Scene.r(data[i]),Math.min(Scene.g(data[i]),Scene.b(data[i])));
            data[i]=0xff000000|(v*0x10101);
        }
        Bitmap crop=Bitmap.createBitmap(data,sw,sh,Bitmap.Config.ARGB_8888);
        // The build clock is only 15 logical pixels high. Keep OCR above
        // the minimum input size even on a 720p landscape device.
        if(Math.min(sw,sh)<48){
            int factor=(47+Math.min(sw,sh))/Math.min(sw,sh);
            Bitmap larger=Bitmap.createScaledBitmap(crop,sw*factor,sh*factor,true);
            crop.recycle();crop=larger;
        }
        try{
            return Tasks.await(client.process(InputImage.fromBitmap(crop,0)),4,TimeUnit.SECONDS)
                    .getText().replaceAll("\\s","");
        }finally{crop.recycle();}
    }
    long time(Bitmap src,int x,int y,int w,int h)throws Exception{
        for(boolean inv:new boolean[]{true,false}){
            String value=read(src,x,y,w,h,inv);
            long s=Rules.seconds(value);
            if(s>0)return s;
        }
        return 0;
    }
    private long constructionTime(Bitmap raw,int y)throws Exception{
        // Reading a wide empty area after the small clock can drop the leading
        // 1. Cross-check the same glyphs with a tight crop and a white-ink mask.
        float scale=raw.getHeight()/(float)Scene.H;
        int w=Math.round(170*scale),h=Math.round(29*scale);
        int left=Math.round((729-Scene.inset(raw.getWidth(),raw.getHeight()))*scale);
        int[] data=new int[w*h];
        raw.getPixels(data,0,w,left,Math.round((y-13)*scale),w,h);
        long digits=MinuteClock.read(data,w,h,208);
        if(digits>0&&digits==MinuteClock.read(data,w,h,211))return digits;
        // Keep a short clock tightly cropped, but leave room for the hour prefix.
        int last=0;
        for(int i=0;i<data.length;i++){
            if(Scene.b(data[i])>201&&Scene.g(data[i])>205&&Scene.r(data[i])>205){
                last=Math.max(last,i%w+1);
                data[i]=0xff000000;
            }else data[i]=0xffffffff;
        }
        int tight=Math.min(170,Math.max(48,Math.round(last/scale)+6));
        long plain=MinuteClock.parse(read(raw,729,y-13,tight,28,false));
        long inverse=MinuteClock.parse(read(raw,730,y-15,190,31,true));
        if(plain>0&&plain==inverse)return plain;
        if(digits>0&&(plain==digits||inverse==digits))return digits;
        Bitmap mask=Bitmap.createBitmap(data,w,h,Bitmap.Config.ARGB_8888);
        Bitmap large=Bitmap.createScaledBitmap(mask,w*2,h*2,true);
        try{
            int width=Scene.contentWidth(w,h);
            long masked=MinuteClock.parse(read(large,Scene.inset(w,h),0,width-1,Scene.H,false));
            return Rules.clockReading(plain,inverse,masked);
        }finally{large.recycle();mask.recycle();}
    }
    record Result(Scene scene,boolean free,String name,String action,long seconds,java.util.List<Scene.Row> rows,java.util.Map<String,String> catalog,Scene.Point armoryLink,Catalog.Offer offer){}
    Result analyze(Bitmap raw,boolean checkIdle,String buildTarget)throws Exception{
        int width=Scene.contentWidth(raw.getWidth(),raw.getHeight());
        int inset=Scene.inset(raw.getWidth(),raw.getHeight());
        Bitmap small=Bitmap.createScaledBitmap(raw,width,Scene.H,true);
        int[] data=new int[Scene.W*Scene.H];
        small.getPixels(data,Math.max(0,inset),Scene.W,Math.max(0,-inset),0,Math.min(width,Scene.W),Scene.H);
        if(raw!=small)small.recycle();
        Scene s=new Scene(data,inset);
        java.util.ArrayList<Scene.Row> rows=new java.util.ArrayList<>();
        boolean free=false;
        long seconds=0;
        String name="",action="";
        java.util.Map<String,String> catalog=java.util.Collections.emptyMap();
        Scene.Point armoryLink=null;
        Catalog.Offer offer=null;
        if(Catalog.menu(s)){
            catalog=Catalog.read(s,this,raw);
            if("未建造".equals(catalog.get(buildTarget)))offer=Catalog.offer(s,this,raw,buildTarget);
        }else if(s.advisor()&&checkIdle){
            String words=s.inset>100?read(raw,s.inset+136,137,176,69,false):read(raw,140,98,208,72,false);
            free=Rules.freeWorker(words);
            if(!free){
                words=read(raw,409,126,424,398,false);
                free=Rules.freeWorker(words);
            }
        }
        if(s.advisor()){
            for(int y:new int[]{169,280,396,497}){
                if(s.count(860,y-20,80,40,Scene.LIME)<1100)continue;
                String row=read(raw,413,y-39,422,75,false);
                if(row.contains("研究所")&&(row.contains("空闲")||row.contains("闲置"))
                        &&read(raw,864,y-23,75,44,true).startsWith("出发")){
                    armoryLink=new Scene.Point(902,y);break;
                }
            }
        }else if(s.detail()){
            action=read(raw,930,484,52,34,true);
            if(!"升级".equals(action)) action=read(raw,930,484,52,34,false);
            seconds=time(raw,688,481,67,39);
            if(seconds==0)seconds=time(raw,693,481,62,39);
            if(seconds==0)seconds=time(raw,677,481,78,39);
            name=read(raw,294,89,320,49,true).replaceAll("[^一-龥0-9]","");
        }else if(s.info()){
            name=read(raw,294,89,320,49,true).replaceAll("[^一-龥0-9]","");
        }else if(s.list()){
            for(Scene.Row row:s.rows()){
                String label=read(raw,364,row.y()-15,180,35,false).replaceAll("[^一-龥]","");
                long remaining=row.busy()?constructionTime(raw,row.y()):0;
                rows.add(new Scene.Row(row.y(),row.level(),row.busy(),s.rowLabel(row.y(),label),remaining));
                if(remaining>0&&(seconds==0||remaining<seconds))seconds=remaining;
            }
        }else if(s.rewardOffer()){
            action=read(raw,609,423,101,38,true);
            if(!"观看广告".equals(action))action=read(raw,609,423,101,38,false);
        }else if(Armory.magnifier(s)!=null){
            Scene.Point lens=Armory.magnifier(s);
            int y=lens.y()-53;
            if(y>0){
                seconds=time(raw,lens.x()-33,y-12,95,27);
                if(seconds==0)seconds=time(raw,lens.x()-24,y-10,82,22);
                if(seconds==0)seconds=time(raw,lens.x()-26,y-9,83,21);
            }
        }else if(s.busyFactory()){
            seconds=time(raw,636,284,94,31);
        }else if(s.enterGame()!=null){
            Scene.Point p=s.enterGame();
            for(boolean inv:new boolean[]{true,false}){
                String heading=read(raw,617,82,86,51,inv);
                action=read(raw,p.x()-56,p.y()-22,112,46,inv);
                if("公告".equals(heading)&&"进入游戏".equals(action))break;
                action="";
            }
        }else if(s.login()){
            action=read(raw,601,468,116,43,false);
        }
        if((s.info()||s.detail())&&s.flameTitle())name="超级烈焰战车";
        if((s.info()||s.detail())&&Plan.KNOWN.stream().noneMatch(name::equals)){
            String original=read(raw,294,89,320,49,false).replaceAll("[^一-龥0-9]","");
            if(Plan.KNOWN.contains(original))name=original;
        }
        return new Result(s,free||s.workerIcon(),name,action,seconds,rows,catalog,armoryLink,offer);
    }
}
