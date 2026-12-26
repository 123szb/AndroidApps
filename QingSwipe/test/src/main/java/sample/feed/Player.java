package sample.feed;

import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.Locale;

// Independent offline fixture. The production APK does not include it.
public final class Player extends Activity {
    private String type;
    private int flips;
    private boolean frozen;
    private long since;
    private float down;
    private SeekBar slider;
    private TextView label;
    private DisplayPanel panel;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable frame = new Runnable() {
        public void run() {
            long elapsed = (SystemClock.uptimeMillis()-since) % 7200;
            if (!frozen) {
                panel.progress = elapsed / 7200f;
                panel.invalidate();
                slider.setProgress((int)elapsed);
                if (type.equals("time")) label.setText(String.format(Locale.ROOT, "00:0%d / 00:07", elapsed/1000));
            }
            main.postDelayed(this, 75);
        }
    };
    public void onCreate(Bundle state) {
        super.onCreate(state);
        type = getIntent().getStringExtra("type");
        if (type == null) type = "range";
        FrameLayout page = new FrameLayout(this);
        panel = new DisplayPanel(this);
        page.addView(panel);
        panel.setOnClickListener(v -> { frozen = !frozen; name(); });
        name();
        slider = new SeekBar(this);
        slider.setMax(7200);
        label = new TextView(this);
        label.setTextColor(Color.WHITE);
        label.setTextSize(24);
        FrameLayout.LayoutParams where = new FrameLayout.LayoutParams(-1,160,Gravity.BOTTOM);
        where.bottomMargin = 300;
        if (type.equals("range") || type.equals("plain")) page.addView(slider,where);
        if (type.equals("time")) page.addView(label,where);
        setContentView(page);
        since = SystemClock.uptimeMillis();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private void name() {
        panel.setContentDescription(type.equals("plain") ? "文件传输" : frozen ? "Play video" : "Pause video");
    }
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked()==MotionEvent.ACTION_DOWN) down = event.getY();
        if (event.getActionMasked()==MotionEvent.ACTION_UP && down-event.getY()>350) {
            android.util.Log.i("FeedFixture",type+" up="+(++flips)+" elapsed="+(SystemClock.uptimeMillis()-since));
            since = SystemClock.uptimeMillis();
            return true;
        }
        return super.dispatchTouchEvent(event);
    }
    protected void onResume() { super.onResume(); main.post(frame); }
    protected void onPause() { main.removeCallbacks(frame); super.onPause(); }
    private class DisplayPanel extends View {
        float progress;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        DisplayPanel(Context c) { super(c); }
        protected void onDraw(Canvas c) {
            c.drawColor(0xff174144);
            paint.setColor(Color.WHITE);
            paint.setTextSize(54);
            c.drawText(type+"   "+flips, 82,320, paint);
            if (!type.equals("custom")) return;
            float w = getWidth(), y = getHeight()*.87f, x = w*(.03f+.94f*progress);
            paint.setColor(0xff555555); c.drawRect(w*.03f,y-3,w*.97f,y+3,paint);
            paint.setColor(0xffbcbcbc); c.drawRect(w*.03f,y-3,x,y+3,paint);
            paint.setColor(Color.WHITE); c.drawCircle(x,y,w*.0065f,paint);
        }
    }
}
