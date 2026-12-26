package app.arabizer;

/** قرار دمج مربعات OCR المتجاورة (جملة مقسومة على سطرين) بدون ما نخلط عناصر القوائم. */
final class Merge {
    private Merge() {}

    static boolean endsSentence(String s) {
        String t = s.trim();
        if (t.isEmpty()) return true;
        char c = t.charAt(t.length() - 1);
        return ".!?:؟。！？…".indexOf(c) >= 0;
    }

    /** true إذا B تكملة لنص A (A فوق B). */
    static boolean shouldJoin(int al, int at, int ar, int ab, String a,
                              int bl, int bt, int br, int bb, String b) {
        int aw = ar - al, bw = br - bl, ah = ab - at, bh = bb - bt;
        if (aw <= 0 || bw <= 0 || ah <= 0 || bh <= 0) return false;
        int gap = bt - ab;
        int line = Math.min(ah, bh);
        if (gap < -line / 2 || gap > line / 2) return false;          // متلاصقان رأسياً
        if (Math.abs(al - bl) > Math.max(aw, bw) * 0.15 + 8
                && Math.abs(ar - br) > Math.max(aw, bw) * 0.15 + 8) return false; // محاذاة واحدة
        if (endsSentence(a)) return false;
        String tb = b.trim();
        boolean continuation = !tb.isEmpty() && Character.isLowerCase(tb.charAt(0));
        return a.trim().length() >= 20 || continuation;
    }
}
