package cn.jingyu.app;

import java.util.Arrays;
import java.util.Random;

/** Synthetic signals only. No microphone input or sound output. */
public final class ProbeSignalTest {
    private static final int RATE = ProbeSignal.RATE;
    private static final long SEND_NS = 1_000_000_000L;

    public static void main(String[] args) {
        long[] arrivals = new long[RATE];
        for (int end = 480; end <= RATE; end += 480)
            arrivals[end - 1] = SEND_NS + end * 1_000_000_000L / RATE + 7_000_000;
        short[] captured = new short[RATE];
        Random random = new Random(725);
        for (int trial = 0; trial < 3; trial++) {
            short[] signal = ProbeSignal.sweep(trial);
            for (short s : signal) require(Math.abs(s) <= 650, "peak limit");
            require(signal[0] == 0 && signal[signal.length - 1] == 0, "taper");
            for (int i = 0; i < RATE; i++) captured[i] = (short) (random.nextGaussian() * 38);
            require(ProbeSignal.match(signal, captured) < 0, "white noise");
            int offset = (127 + trial * 41) * 48 + trial;
            for (int i = 0; i < signal.length; i++) captured[offset + i] -= (short) (signal[i] * 0.08);
            double measured = ProbeSignal.delayMs(trial, captured, arrivals, SEND_NS);
            require(Math.abs(measured - (offset / 48.0 + 7)) < 0.2, "timed noisy inverted chirp");
            require(Double.isNaN(ProbeSignal.delayMs(trial, captured, arrivals, SEND_NS + 300_000_000)),
                    "non-causal result");
            require(Double.isNaN(ProbeSignal.delayMs(trial, captured, new long[RATE], SEND_NS)),
                    "missing timestamps");
            require(ProbeSignal.match(ProbeSignal.sweep((trial + 1) % 3), captured) < 0, "wrong sweep");
            System.arraycopy(captured, offset, captured, offset + 4800, signal.length);
            require(ProbeSignal.match(signal, captured) < 0, "two equally strong echoes");
            Arrays.fill(captured, (short) 0);
            require(ProbeSignal.match(signal, captured) < 0, "silence");
            System.arraycopy(signal, 0, captured, offset, signal.length);
            captured[offset + 300] = Short.MAX_VALUE;
            require(ProbeSignal.match(signal, captured) < 0, "clipping");
        }
        for (int i = 0; i < RATE; i++) captured[i] = (short) (600 * Math.sin(2 * Math.PI * 800 * i / RATE));
        require(ProbeSignal.match(ProbeSignal.sweep(0), captured) < 0, "steady tone");
        System.out.println("ProbeSignalTest passed");
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }
}
