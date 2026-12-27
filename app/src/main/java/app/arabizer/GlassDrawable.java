package app.arabizer;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;

/**
 * سطح زجاجي: قاعدة داكنة شفافة، تدرج أبيض خفيف، لمعة بالأعلى،
 * وحافة مضيئة من الزاويتين (مثل مادة الزجاج السائل).
 */
final class GlassDrawable extends Drawable {
    /** شيدر الزجاج السائل (AGSL، أندرويد 13+): انكسار عند الحافة + تشتت لوني + حافة مضيئة. */
    static final String AGSL = """
uniform shader uBackdrop;
uniform float2 uSize;
uniform float2 uTopLeft;
uniform float2 uOrigin;
uniform float uScale;
uniform float uRadius;
uniform float uDepth;
uniform float uDisp;
uniform float uRim;
uniform float uSat;
uniform float4 uTint;

float sdBox(float2 p, float2 h, float r) {
    float2 q = abs(p) - (h - float2(r, r));
    return length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - r;
}

float3 backdrop(float2 sp) {
    // زجاج مصنفر: معدل 9 عينات حول النقطة
    float2 c = (uOrigin + sp) * uScale;
    float3 sum = float3(uBackdrop.eval(c).rgb) * 2.0;
    for (int i = 0; i < 8; i++) {
        float a = float(i) * 0.7854;
        sum += float3(uBackdrop.eval(c + float2(cos(a), sin(a)) * 5.0).rgb);
    }
    return sum / 10.0;
}

half4 main(float2 coord) {
    float2 hs = uSize * 0.5;
    float2 p = coord - uTopLeft - hs;
    float r = min(uRadius, min(hs.x, hs.y));
    float sd = sdBox(p, hs, r);
    float alpha = clamp(0.5 - sd, 0.0, 1.0);
    if (alpha <= 0.0) {
        return half4(0.0, 0.0, 0.0, 0.0);
    }
    float depth = -sd;
    float2 g = float2(
        sdBox(p + float2(1.0, 0.0), hs, r) - sdBox(p - float2(1.0, 0.0), hs, r),
        sdBox(p + float2(0.0, 1.0), hs, r) - sdBox(p - float2(0.0, 1.0), hs, r));
    float2 n = normalize(g + float2(0.0001, 0.0001));
    float t = clamp(1.0 - depth / uDepth, 0.0, 1.0);
    float k = 1.0 - sqrt(max(1.0 - t * t, 0.0)); // حافة محدبة مثل العدسة
    float2 local = p + hs;
    float2 pos = local - n * (k * uDepth * 1.8);
    float cr = backdrop(pos - n * (k * uDisp)).r;
    float cg = backdrop(pos).g;
    float cb = backdrop(pos + n * (k * uDisp)).b;
    float3 col = float3(cr, cg, cb);

    float l = dot(col, float3(0.2126, 0.7152, 0.0722));
    col = clamp(mix(float3(l, l, l), col, uSat), 0.0, 1.0);
    float a = uTint.a * mix(1.35, 0.7, clamp(l * 2.0, 0.0, 1.0));
    col = mix(col, uTint.rgb, clamp(a, 0.0, 0.85));

    float edge = clamp(1.0 - depth / uRim, 0.0, 1.0);
    float lit = clamp(0.5 + 0.5 * dot(n, normalize(float2(-0.6, -0.8))), 0.0, 1.0);
    float back = 1.0 - lit;
    col += edge * edge * (0.12 + 0.75 * lit * lit + 0.45 * back * back * back) * 0.7;
    float band = clamp(1.0 - depth / (uRim * 7.0), 0.0, 1.0);
    col += band * band * 0.07 * (0.3 + lit);
    col -= edge * (1.0 - lit) * 0.05;
    float top = clamp(1.0 - local.y / max(uSize.y * 0.55, 1.0), 0.0, 1.0);
    col += top * top * 0.06;
    col += (fract(sin(dot(coord, float2(12.9898, 78.233))) * 43758.5453) - 0.5) / 255.0;
    col = clamp(col, 0.0, 1.0);
    return half4(half3(col * alpha), half(alpha));
}
""";

    private RuntimeShader rs;
    private BitmapShader bs;
    private Bitmap bound;
    private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] hostPos = new int[2], bgPos = new int[2];

    private final Paint base = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint inner2 = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint depth = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF deep = new RectF();
    private final RectF outer = new RectF(), inner = new RectF();
    private final float radius, stroke;
    private final boolean dark;

    /** dark=false تُستعمل فوق خلفية ملونة (أزرار التدرج)، فتضيف اللمعة والحافة فقط. */
    GlassDrawable(float radiusPx, float strokePx, boolean dark) {
        this.radius = radiusPx;
        this.stroke = strokePx;
        this.dark = dark;
        base.setColor(0x660A0F20);
        inner2.setStyle(Paint.Style.STROKE);
        inner2.setStrokeWidth(strokePx * 1.6f);
        inner2.setColor(0x1CFFFFFF);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(strokePx);
    }

    @Override
    protected void onBoundsChange(Rect b) {
        float h = Math.max(1, b.height());
        outer.set(b);
        inner.set(b.left + stroke / 2, b.top + stroke / 2, b.right - stroke / 2, b.bottom - stroke / 2);
        fill.setShader(new LinearGradient(0, b.top, 0, b.bottom, 0x3CFFFFFF, 0x0CFFFFFF,
                Shader.TileMode.CLAMP));
        shine.setShader(new LinearGradient(0, b.top, 0, b.top + h * 0.5f, 0x66FFFFFF, 0x00FFFFFF,
                Shader.TileMode.CLAMP));
        depth.setShader(new LinearGradient(0, b.top + h * 0.6f, 0, b.bottom, 0x00000000, 0x40000000,
                Shader.TileMode.CLAMP));
        deep.set(b.left + stroke * 2.2f, b.top + stroke * 2.2f, b.right - stroke * 2.2f, b.bottom - stroke * 2.2f);
        rim.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                new int[]{0xFFFFFFFF, 0x26FFFFFF, 0x1AFFFFFF, 0xAAFFFFFF},
                new float[]{0f, 0.4f, 0.6f, 1f}, Shader.TileMode.CLAMP));
    }

    /** يرسم بالشيدر الحقيقي إذا أمكن. false = نرجع للرسم الاحتياطي. */
    private boolean drawShader(Canvas canvas) {
        if (!dark || Build.VERSION.SDK_INT < 33 || Ui.shaderBroken || !Ui.glassFx) return false;
        Callback cb = getCallback();
        while (cb instanceof Drawable) cb = ((Drawable) cb).getCallback();
        if (!(cb instanceof View)) return false;
        View host = (View) cb;
        GlassBackground bg = GlassBackground.current;
        if (bg == null || bg.scene() == null || bg.getWidth() == 0 || !bg.isAttachedToWindow()
                || !host.isAttachedToWindow()) return false;
        try {
            if (rs == null) {
                rs = new RuntimeShader(AGSL);
                Ui.registerGlass(this);
            }
            Bitmap scene = bg.scene();
            if (bs == null || scene != bound) {
                bs = new BitmapShader(scene, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                bs.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                rs.setInputShader("uBackdrop", bs);
                bound = scene;
            }
            host.getLocationInWindow(hostPos);
            bg.getLocationInWindow(bgPos);
            Rect b = getBounds();
            float density = host.getResources().getDisplayMetrics().density;
            float depth = Math.max(4f, Math.min(26f * density, Math.min(b.width(), b.height()) * 0.45f));
            rs.setFloatUniform("uSize", b.width(), b.height());
            rs.setFloatUniform("uTopLeft", b.left, b.top);
            rs.setFloatUniform("uOrigin", hostPos[0] - bgPos[0] + b.left, hostPos[1] - bgPos[1] + b.top);
            rs.setFloatUniform("uScale", (float) scene.getWidth() / bg.getWidth());
            rs.setFloatUniform("uRadius", radius);
            rs.setFloatUniform("uDepth", depth);
            rs.setFloatUniform("uDisp", 3f * density);
            rs.setFloatUniform("uRim", Math.max(2f, 1.6f * density));
            rs.setFloatUniform("uSat", 1.5f);
            rs.setFloatUniform("uTint", 0.05f, 0.07f, 0.16f, 0.26f);
            shaderPaint.setShader(rs);
            canvas.drawRect(b.left, b.top, b.right, b.bottom, shaderPaint);
            Ui.shaderState = 1;
            return true;
        } catch (Throwable e) {
            Ui.shaderBroken = true;
            Ui.shaderState = 2;
            Ui.shaderError = String.valueOf(e).replace('\n', ' ');
            return false;
        }
    }

    @Override
    public void draw(Canvas canvas) {
        if (outer.isEmpty()) return;
        if (drawShader(canvas)) return;
        if (dark) canvas.drawRoundRect(outer, radius, radius, base);
        if (dark) canvas.drawRoundRect(outer, radius, radius, fill);
        if (dark) canvas.drawRoundRect(outer, radius, radius, depth);
        canvas.drawRoundRect(outer, radius, radius, shine);
        float ir = Math.max(0, radius - stroke * 2.2f);
        canvas.drawRoundRect(deep, ir, ir, inner2);
        canvas.drawRoundRect(inner, Math.max(0, radius - stroke / 2), Math.max(0, radius - stroke / 2), rim);
    }

    @Override
    public void setAlpha(int alpha) {
        base.setAlpha(alpha);
        fill.setAlpha(alpha);
        shine.setAlpha(alpha);
        rim.setAlpha(alpha);
        depth.setAlpha(alpha);
        inner2.setAlpha(alpha * 0x1C / 255);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter filter) {}

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
