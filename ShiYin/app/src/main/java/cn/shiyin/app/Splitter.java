package cn.shiyin.app;

import java.io.*;
import java.util.*;

// 20 ms stereo PCM blocks. Hold quiet audio until the next onset reveals its role.
final class Splitter {
    record Song(String source,String title,String artist,boolean paused) {
        String key(){return source+"\n"+title+"\n"+artist;}
    }
    final Library library;
    final File dir;
    final ArrayDeque<byte[]> quiet=new ArrayDeque<>();
    Song song;
    Encoder out;
    File file;
    int saved;
    boolean pauseSeen;
    long lastSound;

    Splitter(File dir,Library library){ this.dir=dir; this.library=library; }

    void accept(byte[] block,Song current) throws IOException {
        if(current!=null){
            if(song!=null&&!song.key().equals(current.key()))finish();
            song=current;
        }
        int peak=0;
        for(int j=0;j<block.length;j+=2)
            peak=Math.max(peak,Math.abs((block[j+1]<<8)|(block[j]&255)));
        if(peak<32){
            quiet.add(block.clone());
            if(current!=null&&current.paused)pauseSeen=true;
            if(out!=null&&song==null&&quiet.size()>=125)finish();
            if(out==null||pauseSeen)while(quiet.size()>10)quiet.removeFirst();
            // Bound memory for long digital silence in a named song.
            if(quiet.size()>250)quiet.removeFirst();
            return;
        }
        lastSound=android.os.SystemClock.elapsedRealtime();
        if(out==null){
            if(dir.getUsableSpace()<32L*1024*1024)throw new IOException("剩余空间不足");
            file=File.createTempFile("song_",".m4a",dir);
            out=new Encoder(file);
        }
        while(!quiet.isEmpty())out.push(quiet.removeFirst());
        pauseSeen=false;
        out.push(block);
    }
    void finish() throws IOException {
        Encoder encoder=out;
        out=null;
        if(encoder!=null){
            try(encoder){
                for(int i=0;i<10&&!quiet.isEmpty();i++)encoder.push(quiet.removeFirst());
            }
            library.add(file,song==null?"未命名 · "+new java.text.SimpleDateFormat("MM/dd HH:mm:ss",Locale.CHINA).format(new Date()):song.title,
                    song==null?"未知歌手":song.artist,encoder.frames/48);
            saved++;
        }
        quiet.clear();pauseSeen=false;song=null;
    }
}
