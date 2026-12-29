package app.arabizer;

import android.graphics.Bitmap;
import android.graphics.Rect;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text.TextBlock;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions;
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.ArrayList;
import java.util.List;

/**
 * قراءة الشاشة. بالوضع التلقائي تشتغل 4 قارئات (لاتيني وصيني وياباني وكوري) سوا،
 * وكل قارئ يقبل فقط النصوص اللي من لغته، والمتداخل يبقى الأكبر.
 */
final class Ocr {
    static final class Block {
        final String text;
        final Rect box;

        Block(String text, Rect box) {
            this.text = text;
            this.box = box;
        }
    }

    private final List<TextRecognizer> readers = new ArrayList<>();
    private final List<String> accepts = new ArrayList<>(); // "" = يقبل الكل

    private Ocr() {}

    static Ocr create(String language) {
        Ocr o = new Ocr();
        boolean auto = "auto".equals(language);
        if (auto || "en".equals(language) || "tr".equals(language) || "ru".equals(language)) {
            o.add(TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS), auto ? "en,tr,ru" : "");
        }
        if (auto || "zh".equals(language)) {
            o.add(TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build()), auto ? "zh" : "");
        }
        if (auto || "ja".equals(language)) {
            o.add(TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build()), auto ? "ja" : "");
        }
        if (auto || "ko".equals(language)) {
            o.add(TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build()), auto ? "ko" : "");
        }
        return o;
    }

    private void add(TextRecognizer r, String accept) {
        readers.add(r);
        accepts.add(accept);
    }

    private boolean boost;
    private boolean fast;
    private java.util.function.Function<Bitmap, List<int[]>> finder;

    void setFinder(java.util.function.Function<Bitmap, List<int[]>> f) { finder = f; }

    void setFast(boolean on) { fast = on; }
    private final java.util.Set<Integer> useful = new java.util.HashSet<>();
    private int reads;

    /** يقرأ الصورة مرة ثانية مكبّرة حتى تنقرأ الخطوط الصغيرة (مانغا). */
    void setBoost(boolean on) {
        boost = on;
    }

    /** معامل التكبير: 2x لكن بدون ما يتعدى 3200 بكسل. */
    static float boostScale(int w, int h) {
        return Math.max(1f, Math.min(2f, 3200f / Math.max(w, h)));
    }

    /**
     * شرائح للصور الطويلة (ويبتون/صفحات طويلة): ML Kit يصغّر الصورة الكبيرة قبل القراءة فيضيع الخط الصغير.
     * كل شريحة بطول ~1.4 من العرض مع تداخل 12%. يرجع {top,bottom}.
     */
    static List<int[]> tiles(int w, int h) {
        List<int[]> out = new ArrayList<>();
        int tile = Math.max(1, Math.round(w * 1.4f));
        if (h <= tile * 1.25f) {
            out.add(new int[]{0, h});
            return out;
        }
        int step = Math.round(tile * 0.88f);
        for (int top = 0; top < h; top += step) {
            int bottom = Math.min(h, top + tile);
            out.add(new int[]{top, bottom});
            if (bottom >= h) break;
        }
        return out;
    }

    List<Block> read(Bitmap shot) throws Exception {
        // كل خامس مرة (أو إذا ما طلع شي) نرجع نجرب كل اللغات
        if (reads++ % 5 == 0) useful.clear();
        List<Block> found = readOnce(shot);
        if (found.isEmpty() && !useful.isEmpty()) {
            useful.clear();
            found = readOnce(shot);
        }
        return found;
    }

    private java.util.Set<Integer> active = new java.util.HashSet<>();

    private List<Block> readOnce(Bitmap shot) throws Exception {
        java.util.Set<Integer> only = new java.util.HashSet<>(useful);
        active = only;
        List<Block> all = new ArrayList<>();
        for (int[] t : tiles(shot.getWidth(), shot.getHeight())) {
            Bitmap part = t[1] - t[0] == shot.getHeight() ? shot
                    : Bitmap.createBitmap(shot, 0, t[0], shot.getWidth(), t[1] - t[0]);
            for (Block b : pass(part, 1f)) {
                all.add(new Block(b.text, new Rect(b.box.left, b.box.top + t[0], b.box.right, b.box.bottom + t[0])));
            }
            if (boost && !fast) {
                float k = boostScale(part.getWidth(), part.getHeight());
                if (k > 1.2f) {
                    try {
                        Bitmap big = Bitmap.createScaledBitmap(part, Math.round(part.getWidth() * k),
                                Math.round(part.getHeight() * k), true);
                        Bitmap clean = Ink.sharpen(big);
                        big.recycle();
                        for (Block b : pass(clean, k)) {
                            all.add(new Block(b.text, new Rect(b.box.left, b.box.top + t[0],
                                    b.box.right, b.box.bottom + t[0])));
                        }
                        clean.recycle();
                    } catch (OutOfMemoryError | Exception ignored) { // نكتفي بالقراءة العادية
                    }
                }
            }
        }
        List<Block> found = dedupe(all);
        if (boost) {
            if (!fast) reread(shot, found);
            found = byBubble(shot, found);
        }
        return merge(found);
    }

    /** السطور اللي بنفس الفقاعة تصير جملة وحدة (الياباني العمودي من اليمين لليسار). */
    private List<Block> byBubble(Bitmap shot, List<Block> blocks) {
        float k = Math.min(1f, 600f / shot.getWidth());
        int w = Math.round(shot.getWidth() * k), h = Math.round(shot.getHeight() * k);
        int[] px = new int[w * h];
        Bitmap.createScaledBitmap(shot, w, h, true).getPixels(px, 0, w, 0, 0, w, h);
        boolean[] light = new boolean[px.length];
        for (int i = 0; i < px.length; i++) light[i] = ((px[i] >> 8) & 0xff) > 200;
        List<Block> rest = new ArrayList<>(blocks), out = new ArrayList<>();
        List<int[]> bubbles = new ArrayList<>(Bubbles.find(light, w, h));
        boolean[] dark = new boolean[px.length];
        for (int i = 0; i < px.length; i++) dark[i] = ((px[i] >> 8) & 0xff) < 45;
        bubbles.addAll(Bubbles.find(dark, w, h)); // فقاعات سوداء بخط أبيض
        if (finder != null) { // الكاشف الذكي يحل محل البسيط إذا لگى شي
            List<int[]> smart = finder.apply(shot);
            if (!smart.isEmpty()) {
                bubbles.clear();
                for (int[] r : smart) {
                    bubbles.add(new int[]{Math.round(r[0] * k), Math.round(r[1] * k),
                            Math.round(r[2] * k), Math.round(r[3] * k)});
                }
            }
        }
        for (int[] bubble : bubbles) {
            List<Block> in = new ArrayList<>();
            for (Block b : rest) {
                int x = Math.round(b.box.centerX() * k), y = Math.round(b.box.centerY() * k);
                if (x >= bubble[0] && x < bubble[2] && y >= bubble[1] && y < bubble[3]) in.add(b);
            }
            if (in.size() < 2) continue;
            rest.removeAll(in);
            StringBuilder all = new StringBuilder();
            for (Block b : in) all.append(b.text);
            String lang = Detect.language(all.toString());
            boolean ja = "ja".equals(lang) || "zh".equals(lang); // بدون فراغات بين السطور
            boolean vertical = ja && in.get(0).box.height() > in.get(0).box.width();
            in.sort((a, b) -> vertical ? b.box.left - a.box.left : a.box.top - b.box.top);
            Rect u = new Rect(in.get(0).box);
            StringBuilder text = new StringBuilder();
            for (Block b : in) {
                u.union(b.box);
                if (text.length() > 0 && !ja) text.append(' ');
                text.append(b.text);
            }
            out.add(new Block(text.toString(), u));
        }
        out.addAll(rest);
        return out;
    }

    /** الخط الصغير جداً: نقص كل مربع لحاله ونكبّره 3x ونقراه من جديد (أقصى 3 مربعات، للسرعة). */
    private void reread(Bitmap shot, List<Block> blocks) {
        int done = 0;
        for (int i = 0; i < blocks.size() && done < 3; i++) {
            Block b = blocks.get(i);
            if (b.box.height() >= 22 || b.box.width() > 700) continue;
            Rect r = new Rect(b.box);
            r.inset(-10, -8);
            if (!r.intersect(0, 0, shot.getWidth(), shot.getHeight())) continue;
            done++;
            try {
                // ML Kit يرفض الصور الأصغر من 32 بكسل، والتكبير يضمن أكبر
                Bitmap big = Bitmap.createScaledBitmap(Bitmap.createBitmap(shot, r.left, r.top,
                        r.width(), r.height()), r.width() * 3, r.height() * 3, true);
                StringBuilder text = new StringBuilder();
                for (Block n : dedupe(pass(Ink.sharpen(big), 3f))) text.append(n.text).append(' ');
                String t = text.toString().trim();
                if (t.length() >= b.text.length()) blocks.set(i, new Block(t, b.box));
            } catch (OutOfMemoryError | Exception ignored) {
                // نبقى على القراءة الأولى
            }
        }
    }

    private List<Block> pass(Bitmap shot, float k) throws Exception {
        InputImage image = InputImage.fromBitmap(shot, 0);
        List<Task<com.google.mlkit.vision.text.Text>> tasks = new ArrayList<>();
        List<Integer> ran = new ArrayList<>();
        for (int n = 0; n < readers.size(); n++) { // تشتغل بالتوازي
            if (!active.isEmpty() && !active.contains(n)) continue;
            ran.add(n);
            tasks.add(readers.get(n).process(image));
        }
        List<Block> all = new ArrayList<>();
        Exception last = null;
        boolean any = false;
        for (int i = 0; i < tasks.size(); i++) {
            com.google.mlkit.vision.text.Text result;
            try {
                result = Tasks.await(tasks.get(i));
            } catch (Exception e) { // مثلاً نموذج CJK ما نزل بعد
                last = e;
                continue;
            }
            any = true;
            String accept = accepts.get(ran.get(i));
            for (TextBlock b : result.getTextBlocks()) {
                String text = b.getText().replace('\n', ' ');
                if (b.getBoundingBox() == null || text.trim().isEmpty()) continue;
                if (!accept.isEmpty() && !accept.contains(Detect.language(text))) continue;
                Rect r = new Rect(b.getBoundingBox());
                if (k != 1f) r = new Rect(Math.round(r.left / k), Math.round(r.top / k),
                        Math.round(r.right / k), Math.round(r.bottom / k));
                all.add(new Block(Text.fixOcr(text), r));
                useful.add(ran.get(i));
            }
        }
        if (!any && last != null) throw last;
        return all;
    }

    /** كل النص بسطر واحد (للمقارنة بالوضع التلقائي). */
    String readText(Bitmap shot) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (Block b : read(shot)) sb.append(b.text).append(' ');
        return sb.toString().trim();
    }

    /** يدمج سطور الجملة الواحدة اللي قسمها القارئ على أكثر من مربع. */
    private static List<Block> merge(List<Block> blocks) {
        List<Block> sorted = new ArrayList<>(blocks);
        sorted.sort((x, y) -> x.box.top - y.box.top);
        List<Block> out = new ArrayList<>();
        for (Block b : sorted) {
            boolean joined = false;
            for (int i = out.size() - 1; i >= 0 && !joined; i--) {
                Block a = out.get(i);
                if (Merge.shouldJoin(a.box.left, a.box.top, a.box.right, a.box.bottom, a.text,
                        b.box.left, b.box.top, b.box.right, b.box.bottom, b.text)) {
                    Rect u = new Rect(a.box);
                    u.union(b.box);
                    boolean cjk = a.text.length() > 0 && b.text.length() > 0
                            && !"en".equals(Detect.language(a.text + b.text));
                    out.set(i, new Block(a.text + (cjk ? "" : " ") + b.text, u));
                    joined = true;
                }
            }
            if (!joined) out.add(b);
        }
        return out;
    }

    private static List<Block> dedupe(List<Block> blocks) {
        List<Block> out = new ArrayList<>();
        for (Block b : blocks) {
            boolean dropped = false;
            for (int i = 0; i < out.size(); i++) {
                Rect o = out.get(i).box;
                Rect x = new Rect();
                if (!x.setIntersect(o, b.box)) continue;
                long inter = (long) x.width() * x.height();
                long small = Math.min((long) o.width() * o.height(), (long) b.box.width() * b.box.height());
                if (small > 0 && inter * 10 > small * 4) { // تداخل أكثر من 40%
                    if ((long) b.box.width() * b.box.height() > (long) o.width() * o.height()) out.set(i, b);
                    dropped = true;
                    break;
                }
            }
            if (!dropped) out.add(b);
        }
        return out;
    }

    void close() {
        for (TextRecognizer r : readers) r.close();
    }
}
