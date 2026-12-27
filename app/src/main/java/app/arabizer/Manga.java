package app.arabizer;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;

/** منطق قراءة المانغا (جافا خالصة): فورِغانا، ترتيب الفقاعات، وكشف تغيّر الصفحة. */
final class Manga {
    private Manga() {}

    /**
     * الفورِغانا: حروف صغيرة بجانب عمود الكانجي. نعتبر المربع A فورِغانا إذا كان عموداً أنحف بكثير
     * من عمود B المجاور على يمينه ويتداخل معه رأسياً. يرجع true للمربعات اللي تنبقى.
     */
    static boolean[] keepMask(int[][] r) {
        boolean[] keep = new boolean[r.length];
        for (int i = 0; i < r.length; i++) {
            keep[i] = true;
            int aw = r[i][2] - r[i][0], ah = r[i][3] - r[i][1];
            if (aw <= 0 || ah < aw * 1.5) continue; // مو عمود
            for (int j = 0; j < r.length && keep[i]; j++) {
                if (i == j) continue;
                int bw = r[j][2] - r[j][0], bh = r[j][3] - r[j][1];
                if (bw < aw * 2 || bh < bw * 1.2) continue;
                int overlap = Math.min(r[i][3], r[j][3]) - Math.max(r[i][1], r[j][1]);
                boolean rightOf = r[i][0] >= r[j][2] - aw * 0.2 && r[i][0] - r[j][2] <= bw * 1.2;
                if (overlap >= ah * 0.6 && rightOf) keep[i] = false;
            }
        }
        return keep;
    }

    /** ترتيب القراءة: صفوف أفقية من فوق لتحت، وداخل الصف من اليمين لليسار. */
    static List<Integer> readingOrder(int[][] r, int pageHeight) {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < r.length; i++) order.add(i);
        int band = Math.max(1, pageHeight / 5);
        order.sort((a, b) -> {
            int ba = r[a][1] / band, bb = r[b][1] / band;
            return ba != bb ? ba - bb : r[b][2] - r[a][2];
        });
        return order;
    }

    /** بصمة الصفحة: متوسط سطوع خلايا شبكة. */
    static int[] signature(IntBinaryOperator px, int w, int h, int cols, int rows) {
        int[] sig = new int[cols * rows];
        for (int cy = 0; cy < rows; cy++) {
            for (int cx = 0; cx < cols; cx++) {
                int sum = 0;
                for (int k = 0; k < 5; k++) {
                    int x = (int) ((cx + 0.2 + 0.15 * k) * w / cols) % w;
                    int y = (int) ((cy + 0.2 + 0.15 * ((k * 3) % 5)) * h / rows) % h;
                    int c = px.applyAsInt(x, y);
                    sum += (((c >> 16) & 0xff) * 3 + ((c >> 8) & 0xff) * 6 + (c & 0xff)) / 10;
                }
                sig[cy * cols + cx] = sum / 5;
            }
        }
        return sig;
    }

    /** الخلايا اللي تغطيها مربعات (نتجاهلها عند المقارنة لأن فيها ترجمتنا). */
    static boolean[] covered(int w, int h, int cols, int rows, List<int[]> rects) {
        boolean[] mask = new boolean[cols * rows];
        for (int cy = 0; cy < rows; cy++) {
            for (int cx = 0; cx < cols; cx++) {
                int l = cx * w / cols, t = cy * h / rows, rr = (cx + 1) * w / cols, b = (cy + 1) * h / rows;
                for (int[] q : rects) {
                    if (q[0] < rr && q[2] > l && q[1] < b && q[3] > t) mask[cy * cols + cx] = true;
                }
            }
        }
        return mask;
    }

    /** هل تغيرت الصفحة؟ أكثر من fraction من الخلايا غير المتجاهلة تغيّر سطوعها بأكثر من delta. */
    static boolean changed(int[] a, int[] b, boolean[] ignore, int delta, double fraction) {
        int counted = 0, diff = 0;
        for (int i = 0; i < a.length; i++) {
            if (ignore != null && ignore[i]) continue;
            counted++;
            if (Math.abs(a[i] - b[i]) > delta) diff++;
        }
        return counted > 0 && diff > counted * fraction;
    }

    /** مربع Gemini (ymin,xmin,ymax,xmax بمقياس 0-1000) إلى بكسلات {left,top,right,bottom}، أو null إذا غير صالح. */
    static int[] denormalize(int ymin, int xmin, int ymax, int xmax, int w, int h) {
        int y0 = Math.min(ymin, ymax), y1 = Math.max(ymin, ymax);
        int x0 = Math.min(xmin, xmax), x1 = Math.max(xmin, xmax);
        x0 = Math.max(0, x0);
        y0 = Math.max(0, y0);
        x1 = Math.min(1000, x1);
        y1 = Math.min(1000, y1);
        if (x1 - x0 < 8 || y1 - y0 < 8) return null;
        return new int[]{x0 * w / 1000, y0 * h / 1000, x1 * w / 1000, y1 * h / 1000};
    }
}
