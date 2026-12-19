package cn.shiyin.probe;

import android.app.Activity;
import android.media.*;
import android.os.Bundle;
import android.util.Log;
import java.io.File;
import java.nio.*;

public class Check extends Activity {
    public void onCreate(Bundle b){
        super.onCreate(b);
        new Thread(()->{
            for(File f:getFilesDir().listFiles()){
                if(!f.getName().endsWith(".m4a"))continue;
                try{verify(f);}catch(Exception e){Log.e("ToneCheck","decode",e);}
            }
            finish();
        }).start();
    }
    void verify(File f)throws Exception{
        MediaExtractor ex=new MediaExtractor();
        ex.setDataSource(f.getPath());ex.selectTrack(0);
        MediaFormat fmt=ex.getTrackFormat(0);
        MediaCodec c=MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
        c.configure(fmt,null,null,0);c.start();
        MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
        boolean end=false;
        StringBuilder result=new StringBuilder();
        int n=0,sign=0,cross=0;
        for(int k=0;k<2000;k++){
            if(!end){
                int i=c.dequeueInputBuffer(10000);
                if(i>=0){
                    int size=ex.readSampleData(c.getInputBuffer(i),0);
                    end=size<0;
                    c.queueInputBuffer(i,0,Math.max(0,size),end?0:ex.getSampleTime(),end?4:0);
                    if(!end)ex.advance();
                }
            }
            int j=c.dequeueOutputBuffer(info,10000);
            if(j<0)continue;
            ShortBuffer buf=c.getOutputBuffer(j).order(ByteOrder.nativeOrder()).asShortBuffer();
            while(buf.remaining()>=2){
                short v=buf.get();buf.get();
                if(v>500&&sign<=0){cross++;sign=1;}
                if(v< -500)sign=-1;
                if(++n%2400==0){result.append(cross<6?'.':cross<29?'A':'B');cross=0;}
            }
            c.releaseOutputBuffer(j,false);
            if((info.flags&4)!=0)break;
        }
        Log.i("ToneCheck",f.getName()+" "+n/48+"ms "+result);
        c.release();ex.release();
    }
}
