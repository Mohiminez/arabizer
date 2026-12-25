package app.arabizer;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.view.View;
import android.view.animation.LinearInterpolator;

import java.util.Locale;

/** حلقة تقدم متدرجة اللون بنسبة بالوسط، وتدور إذا ما عرفنا النسبة. */
final class RingView extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private int percent;
    private boolean spinning;
    private float angle;
    private ValueAnimator spin;

    RingView(Context context) {
        super(context);
        track.setStyle(Paint.Style.STROKE);
        track.setColor(0x26FFFFFF);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
        text.setColor(0xFFFFFFFF);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.DEFAULT_BOLD);
    }

    void set(int percent, boolean spinning) {
        this.percent = Math.max(0, Math.min(100, percent));
        if (this.spinning != spinning) {
            this.spinning = spinning;
            updateSpin();
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        float size = Math.min(w, h), width = size * 0.085f;
        track.setStrokeWidth(width);
        arc.setStrokeWidth(width);
        box.set(width, width, w - width, h - width);
        arc.setShader(new SweepGradient(w / 2f, h / 2f,
                new int[]{Ui.ACCENT2, Ui.ACCENT, Ui.ACCENT2}, null));
        text.setTextSize(size * 0.25f);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawOval(box, track);
        canvas.save();
        canvas.rotate(spinning ? angle : -90, getWidth() / 2f, getHeight() / 2f);
        canvas.drawArc(box, 0, spinning ? 100 : Math.max(percent * 3.6f, 2), false, arc);
        canvas.restore();
        String label = spinning ? "…" : String.format(Locale.US, "%d%%", percent);
        canvas.drawText(label, getWidth() / 2f, getHeight() / 2f - (text.ascent() + text.descent()) / 2,
                text);
    }

    private void updateSpin() {
        if (spinning && isAttachedToWindow()) {
            if (spin != null) return;
            spin = ValueAnimator.ofFloat(0, 360);
            spin.setDuration(1100);
            spin.setInterpolator(new LinearInterpolator());
            spin.setRepeatCount(ValueAnimator.INFINITE);
            spin.addUpdateListener(a -> {
                angle = (float) a.getAnimatedValue();
                invalidate();
            });
            spin.start();
        } else if (spin != null) {
            spin.cancel();
            spin = null;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateSpin();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (spin != null) {
            spin.cancel();
            spin = null;
        }
        super.onDetachedFromWindow();
    }
}
