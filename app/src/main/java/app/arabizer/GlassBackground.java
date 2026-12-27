package app.arabizer;

import android.graphics.LinearGradient;
import android.animation.ValueAnimator;
import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * خلفية الزجاج: كرات ضوء ملونة ترسم على صورة صغيرة (ربع الدقة).
 * نفس الصورة تُرسم كخلفية، وتُعطى لشيدر الزجاج حتى تنكسر وتنعكس فيها البطاقات فعلاً.
 */
final class GlassBackground extends View {
    static final int SCALE = 4;
    private static final float[] X = {0.12f, 0.92f, 0.45f, 0.85f};
    private static final float[] Y = {0.10f, 0.32f, 0.62f, 0.95f};
    private static final float[] SIZE = {1.25f, 1.05f, 1.2f, 1.0f};

    /** الخلفية الحالية، يقرأها شيدر الزجاج. */
    static GlassBackground current;

    private Bitmap scene;
    private Canvas sceneCanvas;
    private final Paint[] paints = new Paint[4];
    private final float[] radius = new float[4];
    private final Paint blit = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect dst = new Rect();
    private ValueAnimator animator;
    private float t;
    private int frame;
    private boolean running;

    GlassBackground(Context context) {
        super(context);
        current = this;
    }

    Bitmap scene() {
        return scene;
    }

    /** الجوالات الضعيفة تبدأ بدون حركة الخلفية. */
    static boolean lowEnd(Context c) {
        ActivityManager am = c.getSystemService(ActivityManager.class);
        return (am != null && am.isLowRamDevice()) || Runtime.getRuntime().availableProcessors() < 8;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        int sw = Math.max(8, w / SCALE), sh = Math.max(8, h / SCALE);
        if (scene != null) scene.recycle();
        scene = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
        sceneCanvas = new Canvas(scene);
        int[] colors = {Ui.ACCENT, Ui.ACCENT2, 0xFF22D3EE, 0xFFE879F9};
        for (int i = 0; i < 4; i++) {
            radius[i] = Math.min(sw, sh) * SIZE[i] / 2f;
            int rgb = colors[i] & 0x00FFFFFF;
            paints[i] = new Paint(Paint.ANTI_ALIAS_FLAG);
            paints[i].setShader(new RadialGradient(0, 0, radius[i],
                    new int[]{rgb | 0xA0000000, rgb | 0x50000000, rgb},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        }
        renderScene();
        Ui.invalidateGlass();
    }

    private static final float[][] ORBS = {
            {0.90f, 0.20f, 0.17f}, {0.06f, 0.46f, 0.21f}, {0.82f, 0.68f, 0.14f}, {0.20f, 0.90f, 0.16f}};
    private final Paint orb = new Paint(Paint.ANTI_ALIAS_FLAG);

    private void renderScene() {
        if (sceneCanvas == null) return;
        int sw = scene.getWidth(), sh = scene.getHeight();
        sceneCanvas.drawColor(0xFF070A14);
        for (int i = 0; i < 4; i++) {
            double a = t * (i % 2 == 0 ? 1 : 2) + i * 1.7;
            float cx = sw * (X[i] + 0.14f * (float) Math.sin(a));
            float cy = sh * (Y[i] + 0.09f * (float) Math.cos(a * 0.8 + i));
            sceneCanvas.save();
            sceneCanvas.translate(cx, cy);
            sceneCanvas.drawCircle(0, 0, radius[i], paints[i]);
            sceneCanvas.restore();
        }
        // كرات بحواف واضحة حتى يبين انكسار الزجاج
        for (int i = 0; i < ORBS.length; i++) {
            float[] o = ORBS[i];
            float x = sw * o[0], y = sh * (o[1] + 0.025f * (float) Math.sin(t * 2 + i));
            float r = sw * o[2];
            orb.setShader(new LinearGradient(x - r, y - r, x + r, y + r,
                    i % 2 == 0 ? Ui.ACCENT : 0xFF22D3EE, i % 2 == 0 ? 0xFFE879F9 : Ui.ACCENT2, Shader.TileMode.CLAMP));
            sceneCanvas.drawCircle(x, y, r, orb);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (scene == null) return;
        dst.set(0, 0, getWidth(), getHeight());
        canvas.drawBitmap(scene, null, dst, blit);
    }

    /** يوقف الحركة بالخلفية لتوفير البطارية. */
    void setRunning(boolean on) {
        running = on;
        if (!on || !isAttachedToWindow()) {
            stop();
            return;
        }
        if (animator != null) return;
        animator = ValueAnimator.ofFloat(0f, (float) (2 * Math.PI));
        animator.setDuration(40000);
        animator.setInterpolator(new LinearInterpolator());
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.addUpdateListener(a -> {
            t = (float) a.getAnimatedValue();
            if (++frame % 3 != 0) return; // نحو 20 إطار بالثانية تكفي
            renderScene();
            invalidate();
            Ui.invalidateGlass();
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
        current = this;
        if (running) setRunning(true);
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        if (current == this) current = null;
        super.onDetachedFromWindow();
    }
}
