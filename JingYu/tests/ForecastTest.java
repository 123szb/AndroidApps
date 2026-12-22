package cn.jingyu.app;
import java.util.Random;

public class ForecastTest {
    public static void main(String[] args) {
        for (int rate : new int[]{44100,48000}) {
            for (int scenario=0;scenario<5;scenario++) {
                Forecast model = new Forecast(rate);
                SpectrumAnalyzer fft = new SpectrumAnalyzer(rate);
                short[] block = new short[1024];
                Random r = new Random(19);
                for (int n=0;n<560;n++) {
                    for (int i=0;i<1024;i++) {
                        double t=(1024*n+i)/(double)rate;
                        double w=2*Math.PI*t* (scenario==3?500:121.35);
                        double v=4000*Math.sin(w)+1100*Math.cos(2*w+.3);
                        if (scenario==1) v=0;
                        if (scenario==2) v=1500*r.nextGaussian();
                        if (scenario==4 && ((int)(t/0.85)%2==0)) v=-v;
                        block[i]=(short)v;
                    }
                    model.push(block,fft.push(block,1024));
                }
                for (int k=0;k<3;k++) {
                    Forecast.History h=model.result(k);
                    double g=h.gain(false);
                    System.out.printf("%d scenario%d %dms %.2f dB / +1ms %.2f dB, used %d%n",
                        rate,scenario,k*100+50,g,h.gain(true),h.used);
                    if (scenario==0 && !(g>35) || (scenario==1 || scenario==2) && !Double.isNaN(g)
                        || scenario==3 && !(h.gain(true)<-5) || scenario==4 && k==2 && !(g<0))
                        throw new AssertionError();
                }
            }
        }
    }
}
