package cn.qingswipe.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.annotation.TargetApi;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.*;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

final class VideoMonitor {
    private static final Executor reader = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final PlaybackTracker tracker = new PlaybackTracker();
    private final SwipeService service;
    private String target;
    private final FloatingBar bar;
    private final Runnable next;
    private volatile int token;
    private boolean active;
    private int window = -1, duration, source;
    private long lastChange;
    private float previous = -1;

    VideoMonitor(SwipeService service, FloatingBar bar, Runnable next) {
        this.service = service;
        this.bar = bar;
        this.next = next;
    }

    private void listen(boolean enable) {
        AccessibilityServiceInfo info = service.getServiceInfo();
        if (info == null) return;
        info.packageNames = null;
        info.eventTypes = enable ? AccessibilityEvent.TYPE_VIEW_SCROLLED
                | AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED | AccessibilityEvent.TYPE_VIEW_CLICKED : 0;
        service.setServiceInfo(info);
    }

    void start(long delay) {
        if (!active) listen(true);
        active = true;
        bar.message(R.string.watching);
        restart(delay);
    }

    void stop() {
        if (active) listen(false);
        active = false;
        restart(0);
    }

    private void restart(long delay) {
        token++;
        main.removeCallbacksAndMessages(null);
        reset();
        if (active) main.postDelayed(this::poll, delay);
    }

    private void reset() {
        tracker.reset();
        window = -1;
        source = duration = 0;
        previous = -1;
    }

    void onEvent(AccessibilityEvent event) {
        if (!active || service.getPackageName().contentEquals(String.valueOf(event.getPackageName()))) return;
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && !String.valueOf(event.getPackageName()).equals(target)) return;
        if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            String name = String.valueOf(event.getClassName());
            if (!name.contains("Pager") && (Build.VERSION.SDK_INT < 28
                    || Math.abs(event.getScrollDeltaY()) < 45)) return;
        }
        restart(400);
    }

    private AccessibilityNodeInfo foreground() {
        AccessibilityNodeInfo node = service.getRootInActiveWindow();
        if (node == null) return null;
        String pkg = String.valueOf(node.getPackageName());
        if (!pkg.equals(service.getPackageName()) && !pkg.equals("android")
                && !pkg.equals("com.android.systemui") && !pkg.equals("com.android.settings")
                && !pkg.equals("com.android.permissioncontroller")) return node;
        node.recycle();
        return null;
    }

    boolean onTarget() {
        AccessibilityNodeInfo root = foreground();
        if (root == null) return false;
        boolean same = root.getWindowId() == window && String.valueOf(root.getPackageName()).equals(target);
        root.recycle();
        return same;
    }

    private void poll() {
        if (!active) return;
        if (!service.unlocked()) { service.stopSwiping(); return; }
        if (bar.held()) { restart(350); return; }
        int epoch = token;
        reader.execute(() -> {
            if (epoch != token) return;
            PlayerControls result = null;
            try {
                if (Build.VERSION.SDK_INT >= 33) service.clearCache();
                AccessibilityNodeInfo root = foreground();
                if (root != null) {
                    try { result = PlayerControls.read(service, root); }
                    finally { root.recycle(); }
                }
            } catch (RuntimeException ignored) { /* Player disappeared during the read. */ }
            PlayerControls snapshot = result;
            main.post(() -> { if (epoch == token) inspect(snapshot); });
        });
    }

    private void inspect(PlayerControls p) {
        if (p == null || !p.video || p.frame.width() >= p.frame.height() || p.editable) {
            bar.message(R.string.open_target);
            target = null;
            restart(720);
            return;
        }
        if (!p.pkg.equals(target) || p.windowId != window ||
                (p.duration != 0 && duration != 0 && duration != p.duration)) reset();
        target = p.pkg;
        window = p.windowId;
        if (p.duration > 0) duration = p.duration;
        long now = SystemClock.uptimeMillis();
        if (p.replay && tracker.ended(now)) { next.run(); return; }
        if (p.paused || p.replay) {
            bar.message(R.string.video_paused);
            restart(650);
            return;
        }
        if (p.value != previous) {
            previous = p.value;
            lastChange = now;
        }
        // Some custom sliders expose no range, or expose a fixed placeholder.
        if (p.value >= 0 && (p.duration > 0 || now - lastChange < 2600)) {
            accept(p.value, 1);
        } else if (Build.VERSION.SDK_INT >= 30 && (!p.track.isEmpty() || p.playing)
                && service.unlocked() && onTarget()) {
            capture(p);
        } else accept(-1, 0);
    }

    private void accept(float fraction, int kind) {
        if (source != kind) tracker.reset();
        source = kind;
        if (fraction < 0 || fraction > 1) {
            bar.message(R.string.no_progress);
        } else {
            bar.message(R.string.progress, Math.round(fraction * 100));
            if (tracker.sample(fraction, SystemClock.uptimeMillis(), kind == 1)) {
                next.run();
                return;
            }
        }
        main.postDelayed(this::poll, fraction < 0 ? 820 : fraction > .8f ? 385 : 525);
    }

    @TargetApi(30)
    private void capture(PlayerControls p) {
        int epoch = token;
        // Never queue multiple screenshots when a player blocks capture.
        Runnable timeout = () -> { if (epoch == token) restart(750); };
        main.postDelayed(timeout, 2000);
        AccessibilityService.TakeScreenshotCallback cb = new AccessibilityService.TakeScreenshotCallback() {
            @Override public void onSuccess(AccessibilityService.ScreenshotResult result) {
                float progress = -1;
                try (HardwareBuffer buffer = result.getHardwareBuffer()) {
                    if (epoch != token) return;
                    Bitmap frame = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                    if (frame != null) {
                        try { progress = readStrip(frame, p); }
                        finally { frame.recycle(); }
                    }
                } catch (RuntimeException ignored) { /* No usable image. */ }
                complete(progress);
            }
            @Override public void onFailure(int error) { complete(-1); }
            private void complete(float result) {
                main.post(() -> {
                    if (epoch != token) return;
                    main.removeCallbacks(timeout);
                    if (!onTarget()) { restart(500); return; }
                    accept(result, 2);
                });
            }
        };
        try {
            if (Build.VERSION.SDK_INT >= 34) service.takeScreenshotOfWindow(p.windowId, reader, cb);
            else service.takeScreenshot(Display.DEFAULT_DISPLAY, reader, cb);
        } catch (RuntimeException denied) {
            cb.onFailure(AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS);
        }
    }

    private static float readStrip(Bitmap frame, PlayerControls p) {
        Rect r = new Rect(p.track);
        if (r.isEmpty()) {
            r.set(p.frame);
            r.top += (int)(r.height() * .68f);
        } else {
            int half = Math.max(r.width() / 35, r.height() / 2);
            int middle = r.centerY();
            r.top = middle - half;
            r.bottom = middle + half;
        }
        if (Build.VERSION.SDK_INT >= 34 && frame.getHeight() == p.frame.height())
            r.offset(-p.frame.left, -p.frame.top);
        if (!r.intersect(0,0,frame.getWidth(),frame.getHeight()) || r.width() < 100) return -1;
        Bitmap strip = Bitmap.createBitmap(frame, r.left, r.top, r.width(), r.height());
        Bitmap copy = null;
        try {
            copy = strip.copy(Bitmap.Config.ARGB_8888, false);
            int[] pixels = new int[r.width()*r.height()];
            copy.getPixels(pixels, 0, r.width(), 0, 0, r.width(), r.height());
            return BarReader.fraction(pixels, r.width(), r.height());
        } finally {
            if (copy != null) copy.recycle();
            if (strip != frame) strip.recycle();
        }
    }
}
