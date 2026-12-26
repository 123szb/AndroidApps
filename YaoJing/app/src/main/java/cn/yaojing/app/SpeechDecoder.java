package cn.yaojing.app;

import android.content.res.AssetManager;
import com.k2fsa.sherpa.onnx.OnlineRecognizer;
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OnlineStream;

// Confined to one worker. "Online" in sherpa means streaming, not a network service.
final class SpeechDecoder implements AutoCloseable {
    static final int RATE=16000;
    private final OnlineRecognizer recognizer;
    private final OnlineStream stream;
    SpeechDecoder(AssetManager assets){
        OnlineRecognizerConfig config=new OnlineRecognizerConfig();
        var transducer=config.getModelConfig().getTransducer();
        transducer.setEncoder("voice/encoder.onnx");
        transducer.setDecoder("voice/decoder.onnx");
        transducer.setJoiner("voice/joiner.onnx");
        config.setDecodingMethod("modified_beam_search");
        config.setMaxActivePaths(4);
        config.getModelConfig().setTokens("voice/tokens.txt");
        config.getModelConfig().setNumThreads(2);
        config.setEnableEndpoint(false);
        recognizer=new OnlineRecognizer(assets,config);
        stream=recognizer.createStream("");
    }
    String accept(short[] samples,int count){
        float[] pcm=new float[count];
        for(int i=0;i<count;i++)pcm[i]=samples[i]/32768f;
        stream.acceptWaveform(pcm,RATE);
        return decode();
    }
    String finish(){
        // Flush the acoustic model's right context, including the last syllable.
        stream.acceptWaveform(new float[RATE/2],RATE);
        stream.inputFinished();
        return decode();
    }
    private String decode(){
        while(recognizer.isReady(stream))recognizer.decode(stream);
        return recognizer.getResult(stream).getText().trim();
    }
    public void close(){stream.release();recognizer.release();}
}
