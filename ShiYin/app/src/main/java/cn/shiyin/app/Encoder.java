package cn.shiyin.app;

import android.media.*;
import java.io.*;
import java.nio.*;

final class Encoder implements AutoCloseable {
    final MediaCodec codec;
    final MediaMuxer mux;
    final MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
    int track=-1;
    long frames;
    Encoder(File file) throws IOException {
        MediaFormat format=MediaFormat.createAudioFormat("audio/mp4a-latm",48000,2);
        format.setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        format.setInteger(MediaFormat.KEY_BIT_RATE,256000);
        codec=MediaCodec.createEncoderByType("audio/mp4a-latm");
        try {
            codec.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);
            codec.start();
            mux=new MediaMuxer(file.getPath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        } catch(Exception e){codec.release();throw e;}
    }
    void push(byte[] data) throws IOException {
        for(int retry=0;retry<100;retry++){
            drain(false);
            int i=codec.dequeueInputBuffer(20000);
            if(i<0) continue;
            int n=data==null?0:data.length;
            if(n>0) codec.getInputBuffer(i).put(data);
            codec.queueInputBuffer(i,0,n,frames*1000000/48000,n==0?MediaCodec.BUFFER_FLAG_END_OF_STREAM:0);
            frames+=n/4;
            return;
        }
        throw new IOException("编码器无响应");
    }
    void drain(boolean end) throws IOException {
        int waits=0;
        while(true){
            int i=codec.dequeueOutputBuffer(info,end?20000:0);
            if(i==MediaCodec.INFO_TRY_AGAIN_LATER){
                if(!end)return;
                if(++waits>100)throw new IOException("编码超时");
            } else if(i==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                track=mux.addTrack(codec.getOutputFormat());
                mux.start();
            } else if(i>=0){
                if(info.size>0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0)
                    mux.writeSampleData(track,codec.getOutputBuffer(i),info);
                codec.releaseOutputBuffer(i,false);
                if((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)return;
            }
        }
    }
    public void close() throws IOException {
        try {push(null);drain(true);mux.stop();}
        finally {try{codec.release();}finally{mux.release();}}
    }
}
