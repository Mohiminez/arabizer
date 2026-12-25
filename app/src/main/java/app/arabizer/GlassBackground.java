package app.arabizer;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** خلفية الزجاج: كرات ضوء ملونة تتحرك ببطء خلف البطاقات. */
final class GlassBackground extends View {
    private static final float[] X = {0.15f, 0.88f, 0.5f};
    private static final float[] Y = {0.12f, 0.45f, 0.95f};
    private static final float[] R = {0.75f, 0.65f, 0.8f};

    private final Paint[] paints = {new Paint(Paint.ANTI_ALIAS_FLAG), new Paint(Paint.ANTI_ALIAS_FLAG),
            new Paint(Paint.ANTI_ALIAS_FLAG)};
    private final float[] radius = new float[3];
    private ValueAnimator animator;
    private float t;
    private int frame;
    private boolean running;

    GlassBackground(Context context) {
        super(context);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        int[] colors = {Ui.ACCENT, Ui.ACCENT2, 0xFF22D3EE};
        for (int i = 0; i < 3; i++) {
            radius[i] = Math.max(w, h) * R[i] * 0.6f;
            // الكرة مرسومة حول (0,0) ونحرّكها بالـcanvas، فما نبني shader كل إطار
            paints[i].setShader(new RadialGradient(0, 0, Math.max(radius[i], 1),
                    (colors[i] & 0x00FFFFFF) | 0x88000000, colors[i] & 0x00FFFFFF,
                    Shader.TileMode.CLAMP));
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawColor(0xFF090C18);
        int w = getWidth(), h = getHeight();
        for (int i = 0; i < 3; i++) {
            double a = t * (i + 1) + i * 2.1;
            float cx = w * (X[i] + 0.16f * (float) Math.sin(a));
            float cy = h * (Y[i] + 0.10f * (float) Math.cos(a * 0.8 + i));
            canvas.save();
            canvas.translate(cx, cy);
            canvas.drawCircle(0, 0, radius[i], paints[i]);
            canvas.restore();
        }
    }

    /** يوقف الحركة بالخلفية لتوفير البطارية. */
    void setRunning(boolean on) {
        running = on;
        if (!on || !isAttachedToWindow()) {
            stop();
            invalidate();
            return;
        }
        if (animator != null) return;
        animator = ValueAnimator.ofFloat(0f, (float) (2 * Math.PI));
        animator.setDuration(32000);
        animator.setInterpolator(new LinearInterpolator());
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.addUpdateListener(a -> {
            t = (float) a.getAnimatedValue();
            if ((++frame & 1) == 0) invalidate(); // نصف الإطارات تكفي
        });
        animator.start();
    }

    private void stop() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (running) setRunning(true);
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }
}
