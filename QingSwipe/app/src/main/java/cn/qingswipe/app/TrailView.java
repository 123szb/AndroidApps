package cn.qingswipe.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.View;

final class TrailView extends View {
    private static final int FADE_MS = 270;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp = getResources().getDisplayMetrics().density;
    private final int[] origin = new int[2];
    private float x, bottom, top;
    private long started = -1;

    TrailView(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    Path screenPath(FloatingBar bar) {
        // Use this window's actual bounds, including its offset from the status bar.
        getLocationOnScreen(origin);
        x = getWidth() * 0.50f;
        // If the draggable controls cover the swipe lane, use the wider free side.
        int left = bar.left() - origin[0], right = left + bar.width();
        if (x >= left - 8 * dp && x <= right + 8 * dp) {
            x = left > getWidth() - right ? left * .65f : right + (getWidth() - right) * .35f;
        }
        bottom = getHeight() * 0.76f;
        top = getHeight() * 0.29f;
        Path path = new Path();
        path.moveTo(origin[0] + x, origin[1] + bottom);
        path.lineTo(origin[0] + x, origin[1] + top);
        return path;
    }

    void animateTrail() {
        started = SystemClock.uptimeMillis();
        invalidate();
    }

    void clearTrail() {
        started = -1;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (started < 0) return;
        long elapsed = SystemClock.uptimeMillis() - started;
        int duration = SwipeService.DURATION_MS;
        if (elapsed >= duration + FADE_MS) return;
        float fade = Math.min(1f, (duration + FADE_MS - elapsed) / (float) FADE_MS);
        float y = bottom + (top - bottom) * Math.min(1f, elapsed / (float) duration);
        paint.setColor(0xff00594f);
        paint.setAlpha((int) (130 * fade));
        paint.setStrokeWidth(7 * dp);
        canvas.drawLine(x, bottom, x, y, paint);
        canvas.drawCircle(x, y, 17 * dp, paint);
        paint.setColor(0xff64ffda);
        paint.setAlpha((int) (245 * fade));
        paint.setStrokeWidth(3 * dp);
        canvas.drawLine(x, bottom, x, y, paint);
        canvas.drawCircle(x, bottom, 4 * dp, paint);
        canvas.drawCircle(x, y, 11 * dp, paint);
        paint.setColor(0xffffffff);
        paint.setAlpha((int) (255 * fade));
        canvas.drawCircle(x, y, 7 * dp, paint);
        postInvalidateOnAnimation();
    }
}
