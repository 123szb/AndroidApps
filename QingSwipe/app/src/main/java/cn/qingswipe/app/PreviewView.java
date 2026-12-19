package cn.qingswipe.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;

/** Static direction preview. The live gesture is drawn in TrailView. */
public final class PreviewView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Drawable lake;
    private final Path arrow = new Path();
    private final float dp = getResources().getDisplayMetrics().density;
    private LinearGradient sky;

    public PreviewView(Context context, AttributeSet attrs) {
        super(context, attrs);
        lake = context.getDrawable(R.drawable.lake);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        sky = new LinearGradient(0, 0, 0, h * .58f, 0xffbde8e0, 0xfffff4d7, Shader.TileMode.CLAMP);
        lake.setBounds(0, 0, w, h);
        float y = Math.max(96 * dp, h * .34f);
        arrow.reset();
        arrow.moveTo(w * .5f - 15 * dp, y + 15 * dp);
        arrow.lineTo(w * .5f, y);
        arrow.lineTo(w * .5f + 15 * dp, y + 15 * dp);
        arrow.moveTo(w * .5f, y);
        arrow.lineTo(w * .5f, h * .82f);
    }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(sky);
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
        float radius = Math.min(h * .095f, w * .105f);
        paint.setColor(0x48fff9d8);
        canvas.drawCircle(w * .78f, h * .233f, radius * 1.31f, paint);
        paint.setColor(0xffffde91);
        canvas.drawCircle(w * .78f, h * .233f, radius, paint);
        lake.draw(canvas);

        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0x5000554a);
        paint.setStrokeWidth(10 * dp);
        canvas.drawPath(arrow, paint);
        paint.setStrokeWidth(5 * dp);
        paint.setColor(0xffffffff);
        canvas.drawPath(arrow, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x55ffffff);
        canvas.drawCircle(w * .5f, h * .82f, 23 * dp, paint);
        paint.setColor(0xffffffff);
        canvas.drawCircle(w * .5f, h * .82f, 15 * dp, paint);
        paint.setColor(0xff008972);
        canvas.drawCircle(w * .5f, h * .82f, 9 * dp, paint);
    }
}
