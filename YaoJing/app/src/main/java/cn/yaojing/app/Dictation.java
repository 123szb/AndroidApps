package cn.yaojing.app;

import android.content.res.AssetManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

final class Dictation implements Runnable {
    interface Listener {
        void progress(Dictation source,String text,int seconds,int level);
        void complete(Dictation source,String text,String error);
    }
    private static final Executor WORKER=Executors.newSingleThreadExecutor(r->new Thread(r,"voice-input"));
    private static final int RATE=SpeechDecoder.RATE;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final AssetManager assets;
    private final Listener listener;
    private volatile boolean cancelled,stopping;

    Dictation(AssetManager assets,Listener listener){this.assets=assets;this.listener=listener;}
    void start(){WORKER.execute(this);}
    void stop(){stopping=true;}
    void cancel(){cancelled=true;stopping=true;main.removeCallbacksAndMessages(null);}

    private void update(String text,int elapsed,int level){
        main.post(()->{if(!cancelled)listener.progress(this,text,elapsed,level);});
    }
    private void done(String text,String error){
        main.post(()->{if(!cancelled)listener.complete(this,text,error);});
    }
    @Override public void run(){
        if(cancelled)return;
        String text="";
        String error="语音识别暂不可用，可以手动输入";
        try(SpeechDecoder decoder=new SpeechDecoder(assets)){
            if(cancelled)return;
            error="无法使用麦克风，请检查权限或其他录音应用";
            int channel=AudioFormat.CHANNEL_IN_MONO,format=AudioFormat.ENCODING_PCM_16BIT;
            int min=AudioRecord.getMinBufferSize(RATE,channel,format);
            if(min<=0)throw new IllegalStateException();
            AudioRecord mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    RATE,channel,format,Math.max(min,RATE*2));
            try{
                if(cancelled)return;
                if(mic.getState()!=AudioRecord.STATE_INITIALIZED)throw new IllegalStateException();
                mic.startRecording();
                if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException();
                update("",0,0);
                short[] chunk=new short[RATE/10];
                int total=0,lastChange=0;
                while(!stopping&&total<60*RATE){
                    int n=mic.read(chunk,0,chunk.length);
                    if(cancelled)return;
                    if(n<=0)throw new IllegalStateException();
                    int peak=0;
                    for(int i=0;i<n;i++)peak=Math.max(peak,Math.abs((int)chunk[i]));
                    total+=n;
                    String partial=decoder.accept(chunk,n);
                    if(!partial.equals(text))lastChange=total;
                    text=partial;
                    update(text,total/RATE,Math.min(100,(int)Math.sqrt(peak*0.9)));
                    if(total-lastChange>RATE*(text.isEmpty()?10:5))break;
                }
            }finally{
                mic.release();
            }
            if(cancelled)return;
            String result=decoder.finish();
            done(result,result.isEmpty()?"没听清，点「开始说话」再试一次":"");
        }catch(RuntimeException|LinkageError failure){
            if(!cancelled)done(text,error);
        }
    }
}
