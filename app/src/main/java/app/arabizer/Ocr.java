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

    /** يقرأ الصورة مرة ثانية مكبّرة حتى تنقرأ الخطوط الصغيرة (مانغا). */
    void setBoost(boolean on) {
        boost = on;
    }

    /** معامل التكبير: 2x لكن بدون ما يتعدى 3200 بكسل. */
    static float boostScale(int w, int h) {
        return Math.max(1f, Math.min(2f, 3200f / Math.max(w, h)));
    }

    List<Block> read(Bitmap shot) throws Exception {
        List<Block> all = new ArrayList<>(pass(shot, 1f));
        float k = boostScale(shot.getWidth(), shot.getHeight());
        if (boost && k > 1.2f) {
            try {
                Bitmap big = Bitmap.createScaledBitmap(shot, Math.round(shot.getWidth() * k),
                        Math.round(shot.getHeight() * k), true);
                all.addAll(pass(big, k));
                big.recycle();
            } catch (OutOfMemoryError | Exception ignored) { // نكتفي بالقراءة العادية
            }
        }
        return merge(dedupe(all));
    }

    private List<Block> pass(Bitmap shot, float k) throws Exception {
        InputImage image = InputImage.fromBitmap(shot, 0);
        List<Task<com.google.mlkit.vision.text.Text>> tasks = new ArrayList<>();
        for (TextRecognizer r : readers) tasks.add(r.process(image)); // كلها تشتغل بالتوازي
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
            String accept = accepts.get(i);
            for (TextBlock b : result.getTextBlocks()) {
                String text = b.getText().replace('\n', ' ');
                if (b.getBoundingBox() == null || text.trim().isEmpty()) continue;
                if (!accept.isEmpty() && !accept.contains(Detect.language(text))) continue;
                Rect r = new Rect(b.getBoundingBox());
                if (k != 1f) r = new Rect(Math.round(r.left / k), Math.round(r.top / k),
                        Math.round(r.right / k), Math.round(r.bottom / k));
                all.add(new Block(text, r));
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
