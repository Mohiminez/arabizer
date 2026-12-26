package app.arabizer;

import java.util.function.IntBinaryOperator;

/** كشف فقاعة المانغا حول النص: نتمدد بكل اتجاه طالما اللون مثل خلفية الفقاعة. */
final class Bubble {
    private Bubble() {}

    static boolean differs(int a, int b) {
        int d = Math.abs(((a >> 16) & 0xff) - ((b >> 16) & 0xff))
                + Math.abs(((a >> 8) & 0xff) - ((b >> 8) & 0xff))
                + Math.abs((a & 0xff) - (b & 0xff));
        return d > 120;
    }

    /** يرجع {يسار، فوق، يمين، تحت} داخل حدود الفقاعة (بعد هامش صغير). */
    static int[] expand(IntBinaryOperator px, int w, int h, int[] box, int bg, int maxGrow) {
        int l = box[0], t = box[1], r = box[2], b = box[3];
        int step = 4;
        for (int grown = 0; grown < maxGrow && l - step >= 0 && !hit(px, l - step, t, l - step, b, bg); grown += step) l -= step;
        for (int grown = 0; grown < maxGrow && r + step < w && !hit(px, r + step, t, r + step, b, bg); grown += step) r += step;
        for (int grown = 0; grown < maxGrow && t - step >= 0 && !hit(px, l, t - step, r, t - step, bg); grown += step) t -= step;
        for (int grown = 0; grown < maxGrow && b + step < h && !hit(px, l, b + step, r, b + step, bg); grown += step) b += step;
        int inset = 6;
        return new int[]{Math.min(l + inset, box[0]), Math.min(t + inset, box[1]),
                Math.max(r - inset, box[2]), Math.max(b - inset, box[3])};
    }

    /** هل فيه نقطتين مختلفتين عن الخلفية على هذا الخط؟ */
    private static boolean hit(IntBinaryOperator px, int x0, int y0, int x1, int y1, int bg) {
        int bad = 0;
        for (int i = 1; i <= 5; i++) {
            int x = x0 + (x1 - x0) * i / 6, y = y0 + (y1 - y0) * i / 6;
            if (differs(px.applyAsInt(x, y), bg) && ++bad >= 2) return true;
        }
        return false;
    }

    /** مربعات متداخلة (أكثر من نصف الأصغر) تنتمي لنفس الفقاعة. يرجع رقم المجموعة لكل مربع. */
    static int[] groups(int[][] rects) {
        int n = rects.length;
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i;
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                int iw = Math.min(rects[i][2], rects[j][2]) - Math.max(rects[i][0], rects[j][0]);
                int ih = Math.min(rects[i][3], rects[j][3]) - Math.max(rects[i][1], rects[j][1]);
                if (iw <= 0 || ih <= 0) continue;
                long inter = (long) iw * ih;
                long small = Math.min(area(rects[i]), area(rects[j]));
                if (small > 0 && inter * 2 >= small) parent[find(parent, j)] = find(parent, i);
            }
        }
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = find(parent, i);
        return out;
    }

    private static long area(int[] r) {
        return (long) (r[2] - r[0]) * (r[3] - r[1]);
    }

    private static int find(int[] p, int x) {
        while (p[x] != x) x = p[x] = p[p[x]];
        return x;
    }
}
