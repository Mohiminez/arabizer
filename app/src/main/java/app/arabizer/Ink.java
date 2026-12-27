package app.arabizer;

import android.graphics.Bitmap;

/** معالجة صورة قبل OCR. */
final class Ink {
    private Ink() {}

    static Bitmap sharpen(Bitmap src) {
        // تباين أعلى ورمادي: الحبر الأسود يبرز عن الورق، يساعد الخط الصغير
        Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(out);
        android.graphics.ColorMatrix gray = new android.graphics.ColorMatrix();
        gray.setSaturation(0f);
        float contrast = 1.5f, shift = (1f - contrast) * 128f;
        android.graphics.ColorMatrix boost = new android.graphics.ColorMatrix(new float[]{
                contrast, 0, 0, 0, shift, 0, contrast, 0, 0, shift, 0, 0, contrast, 0, shift, 0, 0, 0, 1, 0});
        gray.postConcat(boost);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
        p.setColorFilter(new android.graphics.ColorMatrixColorFilter(gray));
        c.drawBitmap(src, 0, 0, p);
        return out;
    }
}
