package cn.qingswipe.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.annotation.SuppressLint;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.ref.WeakReference;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
import static android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
import static android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;

public final class SwipeService extends AccessibilityService {
    static final int INTERVAL_SECONDS = 3;
    static final int COUNTDOWN_SECONDS = 3;
    static final int DURATION_MS = 520;

    // Only the system can bind this service. All session changes run on the main thread.
    private static WeakReference<SwipeService> connection = new WeakReference<>(null);
    static Runnable stateListener;
    private final Handler timer = new Handler(Looper.getMainLooper());
    private WindowManager windows;
    private TrailView trail;
    private TextView stopButton;

    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            stopSwiping();
        }
    };

    static SwipeService connected() {
        return connection.get();
    }

    private static void notifyState() {
        if (stateListener != null) stateListener.run();
    }

    @Override protected void onServiceConnected() {
        windows = getSystemService(WindowManager.class);
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        connection = new WeakReference<>(this);
        notifyState();
    }

    boolean isRunning() {
        return trail != null;
    }

    // WindowManager has no ViewGroup parent. Touch and accessibility both use performClick.
    @SuppressLint({"InflateParams", "ClickableViewAccessibility"})
    boolean startSwiping() {
        if (isRunning()) return true;
        trail = new TrailView(this);
        stopButton = (TextView) LayoutInflater.from(this).inflate(R.layout.floating_stop, null);
        stopButton.setOnClickListener(v -> stopSwiping());
        // Stop on touch-down so another swipe cannot start during the tap.
        stopButton.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) view.performClick();
            return true;
        });
        WindowManager.LayoutParams canvas = new WindowManager.LayoutParams(
                MATCH_PARENT, MATCH_PARENT, TYPE_ACCESSIBILITY_OVERLAY,
                FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
        WindowManager.LayoutParams control = new WindowManager.LayoutParams(
                WRAP_CONTENT, WRAP_CONTENT, TYPE_ACCESSIBILITY_OVERLAY,
                FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        control.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        control.x = Math.round(10 * getResources().getDisplayMetrics().density);
        try {
            windows.addView(trail, canvas);
            windows.addView(stopButton, control);
        } catch (WindowManager.BadTokenException | SecurityException e) {
            fail();
            return false;
        }
        countdown(COUNTDOWN_SECONDS);
        notifyState();
        return true;
    }

    private void countdown(int seconds) {
        if (seconds == 0) {
            stopButton.setText(R.string.floating_stop);
            swipe();
        } else {
            stopButton.setText(getString(R.string.countdown, seconds));
            timer.postDelayed(() -> countdown(seconds - 1), 1000);
        }
    }

    private void swipe() {
        if (!isRunning()) return;
        if (!getSystemService(PowerManager.class).isInteractive()
                || getSystemService(KeyguardManager.class).isKeyguardLocked()) {
            stopSwiping();
            return;
        }
        if (!stopButton.isShown() || !trail.isShown() || trail.getHeight() == 0) {
            fail();
            return;
        }
        TrailView current = trail;
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(current.screenPath(), 0, DURATION_MS))
                .build();
        long next = SystemClock.uptimeMillis() + INTERVAL_SECONDS * 1000L;
        boolean accepted = dispatchGesture(gesture, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription description) {
                // A late callback from a stopped session must not restart the loop.
                if (trail == current) timer.postAtTime(SwipeService.this::swipe, next);
            }

            @Override public void onCancelled(GestureDescription description) {
                if (trail == current) {
                    current.clearTrail();
                    timer.postAtTime(SwipeService.this::swipe, next);
                }
            }
        }, null);
        if (accepted) current.animateTrail();
        else fail();
    }

    void stopSwiping() {
        if (!isRunning()) return;
        timer.removeCallbacksAndMessages(null);
        if (trail.getParent() != null) windows.removeView(trail);
        if (stopButton.getParent() != null) windows.removeView(stopButton);
        trail = null;
        stopButton = null;
        notifyState();
    }

    private void fail() {
        stopSwiping();
        Toast.makeText(this, R.string.failed, Toast.LENGTH_SHORT).show();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        // No accessibility events or window content are requested.
    }

    @Override public void onInterrupt() {
        stopSwiping();
    }

    private void disconnect() {
        if (connected() != this) return;
        connection.clear();
        unregisterReceiver(screenOff);
        stopSwiping();
        notifyState();
    }

    @Override public boolean onUnbind(Intent intent) {
        disconnect();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        disconnect();
        super.onDestroy();
    }
}
