package app.arabizer;

import java.util.Arrays;

/** ألوان تغطية النص الأصلي: خلفية من لون محيط المربع، ونص يبان عليها. */
final class Cover {
    private Cover() {}

    /** الوسيط لكل قناة (ما يتأثر ببكسلات حروف النص الأصلي). */
    static int background(int[] argb) {
        if (argb.length == 0) return 0xFF141A30;
        int[] r = new int[argb.length], g = new int[argb.length], b = new int[argb.length];
        for (int i = 0; i < argb.length; i++) {
            r[i] = (argb[i] >> 16) & 0xff;
            g[i] = (argb[i] >> 8) & 0xff;
            b[i] = argb[i] & 0xff;
        }
        Arrays.sort(r);
        Arrays.sort(g);
        Arrays.sort(b);
        int m = argb.length / 2;
        return 0xFF000000 | (r[m] << 16) | (g[m] << 8) | b[m];
    }

    /** أسود على الخلفيات الفاتحة، أبيض على الغامقة. */
    static int textOn(int bg) {
        double y = 0.299 * ((bg >> 16) & 0xff) + 0.587 * ((bg >> 8) & 0xff) + 0.114 * (bg & 0xff);
        return y > 150 ? 0xFF111111 : 0xFFFFFFFF;
    }
}
