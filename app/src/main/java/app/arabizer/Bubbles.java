package app.arabizer;

import java.util.*;

/** كاشف فقاعات بسيط: مساحات فاتحة متصلة ومسكّرة (ما تلمس حافة الصفحة). */
final class Bubbles {
    private Bubbles() {}

    /** light = بكسل فاتح. يرجع {left,top,right,bottom}. */
    static List<int[]> find(boolean[] light, int w, int h) {
        List<int[]> out = new ArrayList<>();
        boolean[] seen = new boolean[light.length];
        int[] stack = new int[light.length];
        for (int start = 0; start < light.length; start++) {
            if (!light[start] || seen[start]) continue;
            int n = 0, area = 0, l = w, t = h, r = 0, b = 0;
            seen[start] = true;
            stack[n++] = start;
            while (n > 0) {
                int p = stack[--n], x = p % w, y = p / w;
                area++;
                l = Math.min(l, x);
                t = Math.min(t, y);
                r = Math.max(r, x + 1);
                b = Math.max(b, y + 1);
                int[] near = {x > 0 ? p - 1 : -1, x < w - 1 ? p + 1 : -1, p - w, p + w};
                for (int q : near) {
                    if (q >= 0 && q < light.length && light[q] && !seen[q]) {
                        seen[q] = true;
                        stack[n++] = q;
                    }
                }
            }
            boolean border = l == 0 || t == 0 || r == w || b == h;
            long size = (long) w * h;
            // الفقاعة: مو صغيرة ولا ضخمة، وتملي أغلب مستطيلها
            if (!border && area * 500L >= size && area * 4L <= size
                    && area * 100L >= 45L * (r - l) * (b - t)) out.add(new int[]{l, t, r, b});
        }
        // الإطار الأبيض اللي بداخله فقاعة مو فقاعة، حتى ما يندمج حوارين
        List<int[]> inner = new ArrayList<>();
        for (int[] o : out) {
            boolean holds = false;
            for (int[] i : out) {
                holds |= i != o && i[0] >= o[0] && i[1] >= o[1] && i[2] <= o[2] && i[3] <= o[3];
            }
            if (!holds) inner.add(o);
        }
        return inner;
    }
}
