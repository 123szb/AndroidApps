package cn.daojiang.app;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Rules {
    static final int PREVIEW=0, LOOP=2;
    static final int DEFAULT_TRANSPARENCY=30,MAX_TRANSPARENCY=100;
    static final long LEAD_MS=5000L,RETRY_MS=30000L;
    static float barAlpha(int transparency){
        return (100-Math.max(0,Math.min(MAX_TRANSPARENCY,transparency)))/100f;
    }
    private static final Pattern TIME=Pattern.compile("(?:(\\d+)天)?(?:(\\d+)(?:小时|时))?(?:(\\d+)分(?:钟)?)?(?:(\\d+)秒)?");
    static long seconds(String word){
        Matcher m=TIME.matcher(word.replaceAll("\\s","").replace('O','0').replace('o','0'));
        if(!m.matches())return 0;
        long total=0;
        for(int i=1;i<=4;i++){
            if(m.group(i)==null)continue;
            if(m.group(i).length()>3)return 0;
            int n=Integer.parseInt(m.group(i));
            if(n>120)return 0;
            total+=n*new int[]{0,86400,3600,60,1}[i];
        }
        return total;
    }
    static long clockReading(long plain,long inverse,long masked){
        if(plain>0&&(plain==inverse||plain==masked))return plain;
        if(inverse>0&&inverse==masked)return inverse;
        // Uncertain readings get a short worker recheck, never a guessed duration.
        return 0;
    }
    static String duration(long seconds){
        long h=seconds/3600,m=seconds/60%60,s=seconds%60;
        return (h>0?h+"小时":"")+(m>0?m+"分":"")+(s>0||seconds==0?s+"秒":"");
    }
    static boolean permitted(int from,long time,String button){
        return from>=1&&from<=30&&time>=1&&time<=7*86400
                &&"升级".equals(button.replaceAll("\\s",""));
    }
    static boolean freeWorker(String words){
        String s=words.replaceAll("\\s","");
        if(s.contains("没有")||s.contains("暂无")||s.contains("无空")
                ||s.contains("0位")||s.contains("0个")||s.contains("不空")||s.contains("忙碌"))return false;
        return s.contains("工人空闲")||s.contains("工人空閒")
                ||s.matches(".*有[一1]位空闲的建[筑造]工人.*");
    }
    // Zero means there is no pending job. A positive timestamp that passed
    // during another operation should trigger a quick recheck.
    static long nextCheck(long now,long build,long lab,long fallback){
        return nextVisit(now,fallback,build,lab);
    }
    // The screenshot, not the end of OCR or a later dialog, timestamps a clock.
    // Unknown times may keep a known end, but must never invent a job duration.
    static long busyUntil(long captured,long saved,long seconds){
        return seconds>0?captured+seconds*1000L:saved>captured?saved:0;
    }
    static boolean sameJob(String oldName,int oldLevel,String name,int level){
        return (name.isEmpty()||oldName.isEmpty()||name.equals(oldName))
                &&(level<=0||oldLevel<=0||level==oldLevel);
    }
    static boolean dueSoon(long left){
        return left<=LEAD_MS+1000;
    }
    // Only this conversion applies the lead. The job and pause timers keep
    // their own absolute deadlines so reconnects cannot subtract it twice.
    static long nextVisit(long now,long fallback,long... deadlines){
        long due=Long.MAX_VALUE;
        for(long time:deadlines)if(time>0)due=Math.min(due,time);
        return due==Long.MAX_VALUE?now+fallback:Math.max(now,due-LEAD_MS);
    }
    static boolean viewport(int width,int height){
        // Minimum room for the centered upgrade sheet and a readable timer.
        return height>=720&&Scene.contentWidth(width,height)>=760&&width>height;
    }
}
