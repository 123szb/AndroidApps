package cn.jingyu.app;

import java.util.Arrays;

/** Streaming mono PCM16 analysis. Use one instance per continuous recording. */
public final class SpectrumAnalyzer {
    public static final int SIZE = 8192, HOP = 1024, BANDS = 48;
    private static final double MIN_HZ = 30;

    public static final class Frame {
        /** Integrated power of each log band, from 30 Hz to min(16 kHz, Nyquist). */
        public final float[] bands;
        /** AC RMS in dBFS, strongest in-range frequency (0 for no peak), local contrast in dB. */
        public final float rmsDb, peakHz, prominenceDb, stableSeconds;
        public final boolean tonal;

        private Frame(float[] bands, float rms, float peak, float prominence, float seconds) {
            this.bands = bands;
            rmsDb = rms;
            peakHz = peak;
            prominenceDb = prominence;
            stableSeconds = seconds;
            tonal = seconds >= 0.5f;
        }
    }

    private final int rate;
    private final double binHz, maxHz;
    private final short[] ring = new short[SIZE];
    private final double[] window = new double[SIZE];
    private final double[] real = new double[SIZE], imag = new double[SIZE];
    private final double[] cos = new double[SIZE / 2], sin = new double[SIZE / 2];
    private final double[] power = new double[SIZE / 2 + 1];
    private final int[] reversed = new int[SIZE];
    private final double[] edges = new double[BANDS + 1];
    private int cursor, untilFrame = SIZE;
    private double lockHz;
    private long lockedSamples;

    public SpectrumAnalyzer(int sampleRate) {
        if (sampleRate < 8000) throw new IllegalArgumentException("sampleRate");
        rate = sampleRate;
        binHz = (double) rate / SIZE;
        maxHz = Math.min(16000, rate / 2.0);
        for (int i = 0; i < SIZE; i++) {
            reversed[i] = Integer.reverse(i) >>> (32 - Integer.numberOfTrailingZeros(SIZE));
            window[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / SIZE);
        }
        for (int i = 0; i < SIZE / 2; i++) {
            cos[i] = Math.cos(2 * Math.PI * i / SIZE);
            sin[i] = -Math.sin(2 * Math.PI * i / SIZE);
        }
        for (int i = 0; i <= BANDS; i++) {
            edges[i] = MIN_HZ * Math.pow(maxHz / MIN_HZ, i / (double) BANDS) / binHz;
        }
    }

    /** Analysis is aligned to HOP, independent of read sizes. Returns only the newest frame. */
    public Frame push(short[] samples, int count) {
        if (count < 0 || count > samples.length) throw new IllegalArgumentException("count");
        Frame newest = null;
        for (int i = 0; i < count; i++) {
            ring[cursor] = samples[i];
            cursor = (cursor + 1) & (SIZE - 1);
            if (--untilFrame == 0) {
                newest = analyze();
                untilFrame = HOP;
            }
        }
        return newest;
    }

    private Frame analyze() {
        double sum = 0, squares = 0;
        for (short value : ring) {
            sum += value;
            squares += (double) value * value;
        }
        double mean = sum / SIZE;
        double rmsPower = (squares / SIZE - mean * mean) / (32768.0 * 32768.0);
        for (int i = 0; i < SIZE; i++) {
            real[reversed[i]] = (ring[(cursor + i) & (SIZE - 1)] - mean) * window[i] / 32768.0;
        }
        Arrays.fill(imag, 0);
        fft();
        // One-sided spectrum, normalized by the periodic Hann mean square of 3/8.
        for (int i = 1; i <= SIZE / 2; i++) {
            power[i] = (real[i] * real[i] + imag[i] * imag[i]) * (16.0 / (3.0 * SIZE * SIZE));
        }
        power[SIZE / 2] *= 0.5;
        float[] bands = new float[BANDS];
        for (int b = 0; b < BANDS; b++) {
            // Split power in proportion to bin overlap, including sub-bin low bands.
            double low = edges[b], high = edges[b + 1], total = 0;
            for (int k = (int) (low + 0.5); k - 0.5 < high && k <= SIZE / 2; k++) {
                total += power[k] * (Math.min(high, k + 0.5) - Math.max(low, k - 0.5));
            }
            bands[b] = db(total);
        }

        int peak = 0;
        double hz = 0;
        for (int k = Math.max(1, (int) (edges[0] + 0.5)); k < SIZE / 2 && k <= edges[BANDS] + 0.5; k++) {
            if (power[k] <= Math.max(1e-12, power[peak])
                    || power[k] < power[k - 1] || power[k] < power[k + 1]) continue;
            // Three-bin Hann interpolation of the strongest local maximum.
            double left = Math.sqrt(power[k - 1]), right = Math.sqrt(power[k + 1]);
            double offset = 2 * (right - left) / (left + 2 * Math.sqrt(power[k]) + right);
            double f = (k + offset) * binHz;
            // Allow small interpolation errors at the two band edges.
            if (f < MIN_HZ - 0.1 || f > maxHz + 0.1) continue;
            peak = k;
            hz = Math.max(MIN_HZ, Math.min(maxHz, f));
        }
        float contrast = 0;
        if (peak != 0) {
            double surround = 0;
            int bins = 0;
            for (int k = Math.max(1, peak - 20); k <= Math.min(SIZE / 2, peak + 20); k++) {
                if (Math.abs(k - peak) > 2) {
                    surround += power[k];
                    bins++;
                }
            }
            contrast = Math.max(0, db(power[peak]) - db(surround / bins));
        }
        // Frequency must stay close to the original lock. Following the last frame alone
        // would label slow sweeps as stationary. Require both local and global dominance.
        if (contrast < 14 || power[peak] < Math.max(1e-9, 0.02 * rmsPower)) {
            lockedSamples = 0;
            lockHz = 0;
        } else if (Math.abs(hz - lockHz) > Math.max(1.5, 0.001 * lockHz)) {
            lockHz = hz;
            lockedSamples = 0;
        } else {
            lockedSamples += HOP;
        }
        return new Frame(bands, db(rmsPower), (float) hz, contrast, (float) lockedSamples / rate);
    }

    private static float db(double power) {
        return (float) (10 * Math.log10(Math.max(power, 1e-12)));
    }

    private void fft() {
        for (int half = 1; half < SIZE; half *= 2) {
            int step = SIZE / (2 * half);
            for (int start = 0; start < SIZE; start += 2 * half) {
                for (int i = start, k = 0; i < start + half; i++, k += step) {
                    int j = i + half;
                    double r = real[j] * cos[k] - imag[j] * sin[k];
                    double t = real[j] * sin[k] + imag[j] * cos[k];
                    real[j] = real[i] - r;
                    imag[j] = imag[i] - t;
                    real[i] += r;
                    imag[i] += t;
                }
            }
        }
    }
}
