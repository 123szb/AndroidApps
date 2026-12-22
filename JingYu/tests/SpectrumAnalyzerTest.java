package cn.jingyu.app;

import java.util.Arrays;
import java.util.Random;

public final class SpectrumAnalyzerTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void near(double got, double expected, double tolerance) {
        check(Math.abs(got - expected) <= tolerance, got + " != " + expected);
    }

    private static short[] tone(int rate, double hz) {
        short[] data = new short[rate * 2];
        for (int i = 0; i < data.length; i++) {
            data[i] = (short) Math.round(1120 + 16384 * Math.sin(2 * Math.PI * hz * i / rate));
        }
        return data;
    }

    private static void verifyTone(int rate, double hz) {
        short[] data = tone(rate, hz);
        SpectrumAnalyzer.Frame f = new SpectrumAnalyzer(rate).push(data, data.length);
        check(f.tonal, "missed " + hz + " Hz at " + rate + " Hz");
        near(f.peakHz, hz, 0.1);
        near(f.rmsDb, -9.031, 0.18);
        near(f.stableSeconds, 2 - 8192.0 / rate, 1024.0 / rate);
        check(f.bands.length == 48 && f.prominenceDb > 30, "weak peak");
        double total = 0;
        int peakBand = 0;
        for (int i = 0; i < f.bands.length; i++) {
            if (f.bands[i] > f.bands[peakBand]) peakBand = i;
            total += Math.pow(10, f.bands[i] / 10.0);
        }
        if (hz >= 50 && hz < 15000) near(10 * Math.log10(total), -9.031, 0.05);
        near(peakBand, Math.floor(48 * Math.log(hz / 30) / Math.log(Math.min(16000, rate / 2) / 30.0)), 1);
    }

    public static void main(String[] args) {
        for (int rate : new int[]{16000, 44100, 48000, 96000}) {
            for (double hz : new double[]{50, 60, 103.3, 440, 1000.5, 3050}) verifyTone(rate, hz);
        }
        verifyTone(48000, 30);
        verifyTone(48000, 15987);
        verifyTone(48000, 16000);
        SpectrumAnalyzer analyzer = new SpectrumAnalyzer(48000);
        short[] samples = new short[8192];
        Arrays.fill(samples, (short) 400);
        check(analyzer.push(samples, 8191) == null, "early frame");
        SpectrumAnalyzer.Frame f = analyzer.push(samples, 1);
        check(f.rmsDb == -120 && f.peakHz == 0 && !f.tonal, "DC or silence");
        for (float band : f.bands) check(band == -120, "DC spectrum");

        Random noise = new Random(42);
        for (int i = 0; i < 200; i++) {
            for (int j = 0; j < 1024; j++) samples[j] = (short) (noise.nextInt(20000) - 10000);
            check(!analyzer.push(samples, 1024).tonal, "white noise");
        }
        for (int i = 0; i < 200; i++) {
            for (int j = 0; j < 1024; j++) {
                double t = (i * 1024 + j) / 48000.0;
                samples[j] = (short) (16000 * Math.sin(2 * Math.PI * (100 + 10 * t) * t));
            }
            check(!analyzer.push(samples, 1024).tonal, "frequency sweep");
        }
        short[] mixed = tone(48000, 102.7);
        for (int i = 0; i < mixed.length; i++) mixed[i] += noise.nextInt(14000) - 7000;
        f = analyzer.push(mixed, mixed.length);
        check(f.tonal, "tone with noise");
        near(f.peakHz, 102.7, 0.2);
        short[] silence = new short[16384];
        f = analyzer.push(silence, silence.length);
        check(!f.tonal && f.peakHz == 0 && f.stableSeconds == 0, "lock failed to clear");

        SpectrumAnalyzer other = new SpectrumAnalyzer(48000);
        f = other.push(mixed, mixed.length);
        other = new SpectrumAnalyzer(48000);
        SpectrumAnalyzer.Frame last = null;
        for (int i = 0; i < mixed.length; i += 337) {
            short[] block = Arrays.copyOfRange(mixed, i, Math.min(i + 337, mixed.length));
            SpectrumAnalyzer.Frame next = other.push(block, block.length);
            if (next != null) last = next;
        }
        check(last != null && Arrays.equals(f.bands, last.bands)
                && f.stableSeconds == last.stableSeconds && f.peakHz == last.peakHz, "read alignment");
        System.out.println("SpectrumAnalyzerTest passed");
    }
}
