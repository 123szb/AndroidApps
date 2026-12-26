package cn.qingswipe.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.KeyguardManager;
import android.content.*;
import android.graphics.PixelFormat;
import android.os.*;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Toast;
import java.lang.ref.WeakReference;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.WindowManager.LayoutParams.*;

public final class SwipeService extends AccessibilityService {
    static final int INTERVAL_SECONDS = 3;
    static final int COUNTDOWN_SECONDS = 3;
    static final int DURATION_MS = 520;

    private static WeakReference<SwipeService> connection = new WeakReference<>(null);
    static Runnable stateListener;
    private final Handler timer = new Handler(Looper.getMainLooper());
    private WindowManager windows;
    private TrailView trail;
    private FloatingBar bar;
    private VideoMonitor monitor;
    private boolean paused;
    private int generation;

    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { stopSwiping(); }
    };

    static SwipeService connected() { return connection.get(); }
    private static void notifyState() { if (stateListener != null) stateListener.run(); }

    @Override protected void onServiceConnected() {
        windows = getSystemService(WindowManager.class);
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        connection = new WeakReference<>(this);
        notifyState();
    }

    boolean isRunning() { return trail != null; }
    boolean paused() { return paused; }

    boolean startSwiping(boolean video) {
        if (isRunning()) return true;
        trail = new TrailView(this);
        bar = new FloatingBar(this, trail);
        WindowManager.LayoutParams canvas = new WindowManager.LayoutParams(
                MATCH_PARENT, MATCH_PARENT, TYPE_ACCESSIBILITY_OVERLAY,
                FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
        try {
            windows.addView(trail, canvas);
            bar.attach();
            if (video) monitor = new VideoMonitor(this, bar, this::swipe);
            resumeLoop();
        } catch (WindowManager.BadTokenException | SecurityException e) {
            fail();
            return false;
        }
        return true;
    }

    private void cancelLoop() {
        generation++;
        timer.removeCallbacksAndMessages(null);
        if (monitor != null) monitor.stop();
        trail.clearTrail();
    }

    private void resumeLoop() {
        paused = false;
        bar.paused(false);
        if (monitor != null) monitor.start(350);
        else countdown(COUNTDOWN_SECONDS);
        notifyState();
    }

    void togglePause() {
        if (!isRunning()) return;
        if (paused) resumeLoop();
        else {
            paused = true;
            cancelLoop();
            bar.paused(true);
            notifyState();
        }
    }

    private void countdown(int seconds) {
        if (seconds == 0) { swipe(); return; }
        bar.message(R.string.countdown, seconds);
        timer.postDelayed(() -> countdown(seconds - 1), 1000);
    }

    boolean unlocked() {
        return getSystemService(PowerManager.class).isInteractive()
                && !getSystemService(KeyguardManager.class).isKeyguardLocked();
    }

    private void swipe() {
        if (!isRunning() || paused) return;
        if (!unlocked()) { stopSwiping(); return; }
        if (!bar.shown() || !trail.isShown() || trail.getHeight() == 0) { fail(); return; }
        if (bar.held()) {
            if (monitor == null) timer.postDelayed(this::swipe, 300);
            else monitor.start(500);
            return;
        }
        if (monitor != null) {
            if (!monitor.onTarget()) { monitor.start(500); return; }
            monitor.stop();
        }
        bar.message(R.string.next_video);
        int session = generation;
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(trail.screenPath(bar), 0, DURATION_MS))
                .build();
        long next = SystemClock.uptimeMillis() + INTERVAL_SECONDS * 1000L;
        boolean accepted = dispatchGesture(gesture, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription description) { after(false); }
            @Override public void onCancelled(GestureDescription description) { after(true); }
            private void after(boolean cancelled) {
                if (generation != session || !isRunning() || paused) return;
                if (cancelled) trail.clearTrail();
                if (monitor != null) monitor.start(650);
                else {
                    bar.message(R.string.running);
                    timer.postAtTime(SwipeService.this::swipe, next);
                }
            }
        }, null);
        if (accepted) trail.animateTrail();
        else fail();
    }

    void stopSwiping() {
        if (!isRunning()) return;
        cancelLoop();
        if (trail.getParent() != null) windows.removeView(trail);
        bar.remove();
        trail = null;
        bar = null;
        monitor = null;
        paused = false;
        notifyState();
    }

    private void fail() {
        stopSwiping();
        Toast.makeText(this, R.string.failed, Toast.LENGTH_SHORT).show();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (monitor != null) monitor.onEvent(event);
    }
    @Override public void onInterrupt() { stopSwiping(); }

    private void disconnect() {
        if (connected() != this) return;
        connection.clear();
        unregisterReceiver(screenOff);
        stopSwiping();
        notifyState();
    }
    @Override public boolean onUnbind(Intent intent) { disconnect(); return super.onUnbind(intent); }
    @Override public void onDestroy() { disconnect(); super.onDestroy(); }
}
