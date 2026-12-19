package cn.shiyin.probe;

import android.media.*;
import android.media.session.*;
import android.app.Activity;
import android.os.Bundle;

public class Tone extends Activity {
    public void onCreate(Bundle b){
        super.onCreate(b);
        new Thread(()->{
            MediaSession s=new MediaSession(this,"tones");
            s.setActive(true);
            AudioTrack a=new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(19200).build();
            a.play();
            short[] data=new short[1920];
            for(int i=0;i<550;i++){
                if(i==0||i==300)s.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,i==0?"春潮":"晚风").putString(MediaMetadata.METADATA_KEY_ARTIST,"拾音测试").build());
                boolean silent=i<50||i>=150&&i<250||i>=500;
                if(i==0||i==150||i==250)s.setPlaybackState(new PlaybackState.Builder().setState(i==150?2:3,0,1).build());
                for(int j=0;j<960;j++)data[2*j]=data[2*j+1]=(short)(silent?0:8000*Math.sin(2*Math.PI*j*(i<300?450:750)/48000));
                a.write(data,0,data.length);
            }
            a.release();s.release();finish();
        }).start();
    }
}
