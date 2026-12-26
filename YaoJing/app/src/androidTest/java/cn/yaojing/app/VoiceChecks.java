package cn.yaojing.app;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;
import android.content.Intent;
import android.graphics.Bitmap;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.io.*;
import java.nio.*;

public final class VoiceChecks extends Instrumentation {
    private boolean ui;
    @Override public void onCreate(Bundle args){
        super.onCreate(args);ui="true".equals(args.getString("ui"));start();
    }
    @Override public void onStart(){
        Bundle out=new Bundle();
        try{
            for(int i=0;i<2;i++){
                String text=sample(i+".wav");
                if(text.length()<4||!text.matches(".*[一-龥].*"))throw new AssertionError("No Chinese transcript");
                checkPacket(text);
                out.putString("sample"+i,text);
            }
            checkPacket("中文，ABC！\n\t🚀".repeat(100));
            for(int length:new int[]{1,2,62,63,64,65,2048})checkPacket("字".repeat(length));
            if(!"打开遥境设置帧率".equals(VoiceWords.correct("打开姚镜设置真率",VoiceWords.DEFAULTS))
                    ||!"乙丙".equals(VoiceWords.correct("甲甲乙","甲=丙\n甲甲=乙\n乙=丙"))
                    ||!"姚镜".equals(VoiceWords.correct("姚镜",""))||VoiceWords.valid("甲="))
                throw new AssertionError("Word correction failed");
            try(SpeechDecoder decoder=new SpeechDecoder(getTargetContext().getAssets())){
                decoder.accept(new short[32000],32000);
                if(!decoder.finish().isEmpty())throw new AssertionError("Silence produced text");
            }
            if(ui)checkSheet(out.getString("sample0"));
            out.putString("checks","passed");
            finish(Activity.RESULT_OK,out);
        }catch(Throwable t){
            out.putString("error",android.util.Log.getStackTraceString(t));
            finish(Activity.RESULT_CANCELED,out);
        }
    }
    private static View find(View v,String title){
        if(title==null?v instanceof EditText:v instanceof TextView&&title.contentEquals(((TextView)v).getText()))return v;
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++){
                View item=find(g.getChildAt(i),title);
                if(item!=null)return item;
            }
        }
        return null;
    }
    private void onUi(Runnable action){
        java.util.concurrent.atomic.AtomicReference<Throwable> error=new java.util.concurrent.atomic.AtomicReference<>();
        runOnMainSync(()->{try{action.run();}catch(Throwable t){error.set(t);}});
        if(error.get()!=null)throw new AssertionError(error.get());
    }
    // Run with -e ui true only on a fresh emulator with a simulated microphone.
    private void checkSheet(String words)throws Exception{
        if(getTargetContext().getSharedPreferences("desktop",0).contains("id"))
            throw new AssertionError("Use an unpaired emulator");
        Main main=(Main)startActivitySync(new Intent(getTargetContext(),Main.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Link peer=new Link(main,"::1","000000000000000000000000");
        waitForIdleSync();
        onUi(()->{
            main.link=peer;
            main.frame(Bitmap.createBitmap(800,600,Bitmap.Config.ARGB_8888));
        });
        Thread.sleep(1600);
        onUi(()->{
            main.controls.edge.performClick();
            main.controls.rail.getChildAt(3).performClick();
        });
        for(int i=0;i<40;i++){
            Thread.sleep(150);
            boolean[] ready={false};
            onUi(()->{
                View button=find(main.controls.panel,"输入电脑");
                ready[0]=button!=null&&button.isEnabled()&&find(main.controls.panel,"停止识别")!=null;
            });
            if(ready[0])break;
        }
        onUi(()->{
            View panel=main.controls.panel;
            if(find(panel,"停止识别")==null||!find(panel,"输入电脑").isEnabled())
                throw new AssertionError("Recorder not active, page="+main.controls.page+" focus="+main.hasWindowFocus());
            find(panel,"停止识别").performClick();
        });
        Thread.sleep(800);
        onUi(()->{
            View panel=main.controls.panel;
            EditText field=(EditText)find(panel,null);
            field.setText(words);
            find(panel,"输入电脑").performClick();
            if(main.controls.voice!=null||main.controls.page!=-1)throw new AssertionError("Panel did not close");
            long packets=peer.events.stream().filter(p->p[0]==7).count();
            if(packets!=1)throw new AssertionError("Expected one text packet");
            main.controls.edge.performClick();
            main.controls.rail.getChildAt(3).performClick();
            find(panel,"取消").performClick();
            if(main.controls.voice!=null)throw new AssertionError("Cancel failed");
            main.controls.edge.performClick();
            main.controls.rail.getChildAt(3).performClick();
        });
        Thread.sleep(800);
        onUi(()->{
            main.finishLink("test");
            main.finish();
        });
        Thread.sleep(550);
        if(peer.events.stream().filter(p->p[0]==7).count()!=1)throw new AssertionError("Stale text packet");
    }
    String sample(String file)throws IOException{
        try(InputStream wav=getContext().getAssets().open(file);
            SpeechDecoder decoder=new SpeechDecoder(getTargetContext().getAssets())){
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            byte[] buf=new byte[4096];
            for(int n;(n=wav.read(buf))!=-1;)bytes.write(buf,0,n);
            ByteBuffer b=ByteBuffer.wrap(bytes.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
            if(b.getInt(24)!=16000||b.getShort(22)!=1||b.getShort(34)!=16)
                throw new AssertionError("Unexpected WAV format");
            b.position(12);
            while(b.getInt()!=0x61746164){
                int size=b.getInt();
                b.position(b.position()+size+(size&1));
            }
            int length=b.getInt();
            b.limit(b.position()+length);
            short[] chunk=new short[1600];
            boolean live=false;
            while(b.hasRemaining()){
                int count=Math.min(chunk.length,b.remaining()/2);
                for(int i=0;i<count;i++)chunk[i]=b.getShort();
                if(!decoder.accept(chunk,count).isEmpty())live=true;
            }
            if(!live)throw new AssertionError("No partial transcript");
            return decoder.finish();
        }
    }
    static void checkPacket(String text)throws Exception{
        Link peer=new Link(null,"::1","000000000000000000000000");
        try{
            peer.send(6,0,0);
            if(!peer.typeText(text))throw new AssertionError("Not enqueued");
            peer.send(0,120,100);
            ByteArrayOutputStream wire=new ByteArrayOutputStream();
            while(!peer.events.isEmpty())peer.writePending(wire,new byte[9*64]);
            ByteBuffer data=ByteBuffer.wrap(wire.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
            if(data.get()!=6||data.getLong()!=0)throw new AssertionError("Missing release");
            StringBuilder result=new StringBuilder();
            while(data.remaining()>9){
                if(data.get()!=7)throw new AssertionError("Non-text operation");
                int c=data.getInt();
                if(c<32||data.getInt()!=0)throw new AssertionError("Unexpected key command");
                result.append((char)c);
            }
            if(data.get()!=0||data.getInt()!=120||data.getInt()!=100)throw new AssertionError("Lost frame ACK");
            if(!text.replace('\n',' ').replace('\t',' ').contentEquals(result))throw new AssertionError("Text mismatch");
        }finally{peer.close();}
    }
}
