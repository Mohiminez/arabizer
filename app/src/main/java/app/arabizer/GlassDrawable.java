package app.arabizer;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * سطح زجاجي: قاعدة داكنة شفافة، تدرج أبيض خفيف، لمعة بالأعلى،
 * وحافة مضيئة من الزاويتين (مثل مادة الزجاج السائل).
 */
final class GlassDrawable extends Drawable {
    private final Paint base = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF outer = new RectF(), inner = new RectF();
    private final float radius, stroke;
    private final boolean dark;

    /** dark=false تُستعمل فوق خلفية ملونة (أزرار التدرج)، فتضيف اللمعة والحافة فقط. */
    GlassDrawable(float radiusPx, float strokePx, boolean dark) {
        this.radius = radiusPx;
        this.stroke = strokePx;
        this.dark = dark;
        base.setColor(0x8C101528);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(strokePx);
    }

    @Override
    protected void onBoundsChange(Rect b) {
        float h = Math.max(1, b.height());
        outer.set(b);
        inner.set(b.left + stroke / 2, b.top + stroke / 2, b.right - stroke / 2, b.bottom - stroke / 2);
        fill.setShader(new LinearGradient(0, b.top, 0, b.bottom, 0x30FFFFFF, 0x0AFFFFFF,
                Shader.TileMode.CLAMP));
        shine.setShader(new LinearGradient(0, b.top, 0, b.top + h * 0.5f, 0x44FFFFFF, 0x00FFFFFF,
                Shader.TileMode.CLAMP));
        rim.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                new int[]{0xBBFFFFFF, 0x1CFFFFFF, 0x12FFFFFF, 0x77FFFFFF},
                new float[]{0f, 0.4f, 0.6f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override
    public void draw(Canvas canvas) {
        if (outer.isEmpty()) return;
        if (dark) canvas.drawRoundRect(outer, radius, radius, base);
        if (dark) canvas.drawRoundRect(outer, radius, radius, fill);
        canvas.drawRoundRect(outer, radius, radius, shine);
        canvas.drawRoundRect(inner, Math.max(0, radius - stroke / 2), Math.max(0, radius - stroke / 2), rim);
    }

    @Override
    public void setAlpha(int alpha) {
        base.setAlpha(alpha);
        fill.setAlpha(alpha);
        shine.setAlpha(alpha);
        rim.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter filter) {}

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
