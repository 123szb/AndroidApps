package cn.qingswipe.app;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** All measurements are fractions of a single play-through. Never infer an end from elapsed wall time alone. */
final class PlaybackTracker {
    private static final Pattern TIMES = Pattern.compile(
            "(?<![\\d:])((?:\\d{1,2}:)?\\d{1,3}:\\d{2})\\s*(?:/|／|共|of)\\s*((?:\\d{1,2}:)?\\d{1,3}:\\d{2})(?![\\d:])");
    private float last = -1, step;
    private long lastSample, firstMotion, lastMotion, atEnd;
    private int rises;

    static int[] times(CharSequence label) {
        if (label == null || label.length() > 64) return null;
        Matcher m = TIMES.matcher(label);
        if (!m.find()) return null;
        int pos = seconds(m.group(1)), length = seconds(m.group(2));
        return pos >= 0 && length > 0 && pos <= length ? new int[]{pos, length} : null;
    }
    private static int seconds(String s) {
        int result = 0, index = 0;
        for (String part : s.split(":")) {
            int n = Integer.parseInt(part);
            if (index++ > 0 && n > 59) return -1;
            result = result * 60 + n;
        }
        return result;
    }

    void reset() {
        last = -1;
        rises = 0;
        atEnd = lastMotion = firstMotion = lastSample = 0;
        step = 0;
    }

    boolean ended(long now) {
        return rises >= 2 && last >= .90f && now - lastMotion <= 1800;
    }

    boolean sample(float value, long now, boolean exact) {
        if (!(value >= 0 && value <= 1)) { reset(); return false; }
        if (now - lastSample > 1900) reset();
        float delta = value - last;
        boolean progressed = rises >= 2 && now - firstMotion >= 550 && now - lastMotion <= 1800;
        boolean wrap = progressed && last >= .82f && value <= .18f
                && (1 - last + value) <= Math.min(.26f, Math.max(.045f, 2.5f * step));
        if (wrap) { reset(); return true; }
        if (last >= 0 && (delta < -.003f || delta > .26f)) reset();
        if (last >= 0 && delta > .00001f) {
            if (rises == 0) firstMotion = lastSample;
            rises++;
            lastMotion = now;
            step = Math.max(delta, step * .65f);
        }
        lastSample = now;
        last = value;
        // Some players stop at their reported duration instead of looping.
        if (exact && value == 1 && progressed) {
            if (atEnd == 0) atEnd = now;
            if (now - atEnd >= 320) { reset(); return true; }
        } else atEnd = 0;
        return false;
    }
}
