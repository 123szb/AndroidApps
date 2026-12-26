package cn.qingswipe.app;

import android.annotation.SuppressLint;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.view.*;
import android.widget.TextView;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

final class FloatingBar implements View.OnTouchListener {
    private final SwipeService owner;
    private final WindowManager wm;
    private final View canvas, bar;
    private final TextView pause, hint;
    private final SharedPreferences prefs;
    private final int slop;
    private final WindowManager.LayoutParams params = new WindowManager.LayoutParams(
            WRAP_CONTENT, WRAP_CONTENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
    private float fx, fy, downX, downY;
    private int startX, startY;
    private boolean dragging, held;

    @SuppressLint({"InflateParams","ClickableViewAccessibility","RtlHardcoded"})
    FloatingBar(SwipeService service, View canvas) {
        owner = service;
        wm = service.getSystemService(WindowManager.class);
        this.canvas = canvas;
        prefs = service.getSharedPreferences("controls", 0);
        fx = prefs.getFloat("x", .95f);
        fy = prefs.getFloat("y", .25f);
        slop = ViewConfiguration.get(service).getScaledTouchSlop();
        bar = LayoutInflater.from(service).inflate(R.layout.floating_stop, null);
        pause = bar.findViewById(R.id.pause);
        hint = bar.findViewById(R.id.hint);
        View exit = bar.findViewById(R.id.exit);
        pause.setOnClickListener(v -> owner.togglePause());
        exit.setOnClickListener(v -> owner.stopSwiping());
        pause.setOnTouchListener(this);
        exit.setOnTouchListener(this);
        bar.setOnTouchListener(this);
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.setTitle("QingSwipeControls");
        View.OnLayoutChangeListener place = (v,l,t,r,b,ol,ot,or,ob) -> {
            if (!held && bar.isAttachedToWindow() && canvas.getWidth() > 0 && bar.getWidth() > 0)
                move(Math.round(fx * roomX()), Math.round(fy * roomY()));
        };
        canvas.addOnLayoutChangeListener(place);
        bar.addOnLayoutChangeListener(place);
    }

    void attach() { wm.addView(bar, params); }
    void remove() { if (bar.getParent() != null) wm.removeView(bar); }
    boolean shown() { return bar.isShown(); }
    boolean held() { return held; }
    void message(int id, Object... args) {
        String text = owner.getString(id, args);
        if (!text.contentEquals(hint.getText())) hint.setText(text);
    }
    void paused(boolean paused) {
        pause.setText(paused ? R.string.resume : R.string.pause);
        pause.setCompoundDrawablesRelativeWithIntrinsicBounds(paused ? R.drawable.ic_play : R.drawable.ic_pause,0,0,0);
        if (paused) message(R.string.paused);
    }
    int left() { int[] p = new int[2]; bar.getLocationOnScreen(p); return p[0]; }
    int width() { return bar.getWidth(); }
    private int roomX() { return Math.max(0, canvas.getWidth() - bar.getWidth()); }
    private int roomY() {
        WindowInsets insets = canvas.getRootWindowInsets();
        int bottom = insets == null ? 0 : insets.getStableInsetBottom();
        return Math.max(0, canvas.getHeight() - bar.getHeight() - bottom);
    }
    private void move(int x, int y) {
        x = Math.max(0, Math.min(roomX(), x));
        y = Math.max(0, Math.min(roomY(), y));
        if (params.x == x && params.y == y) return;
        params.x = x;
        params.y = y;
        wm.updateViewLayout(bar, params);
    }

    @Override public boolean onTouch(View v, MotionEvent e) {
        int dx = Math.round(e.getRawX() - downX), dy = Math.round(e.getRawY() - downY);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getRawX(); downY = e.getRawY();
                startX = params.x; startY = params.y;
                held = true; dragging = false;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                dragging = true;
                break;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && Math.hypot(dx, dy) > slop) dragging = true;
                if (dragging) move(startX + dx, startY + dy);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                held = false;
                if (dragging) {
                    fx = params.x / (float) Math.max(1, roomX());
                    fy = params.y / (float) Math.max(1, roomY());
                    prefs.edit().putFloat("x", fx).putFloat("y", fy).apply();
                } else if (e.getActionMasked() == MotionEvent.ACTION_UP && v != bar) {
                    v.performClick();
                }
                break;
        }
        return true;
    }
}
