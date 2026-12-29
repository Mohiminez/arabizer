package app.arabizer;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import android.app.DownloadManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import java.io.File;
import java.nio.FloatBuffer;
import java.util.*;

/** كاشف نص المانغا (comic-text-detector، رخصة GPL-3.0). ينزل مرة وحدة ويشتغل على الجهاز. */
final class Detector {
    private Detector() {}

    private static final int SIZE = 1024;
    private static final long BYTES = 94669756L;
    private static final String SOURCE = "https://github.com/zyddnys/manga-image-translator/releases/download/beta-0.3/comictextdetector.pt.onnx";
    private static OrtSession session;

    private static File file(Context c) { return new File(c.getExternalFilesDir(null), "ctd.onnx"); }

    static boolean ready(Context c) { return file(c).length() == BYTES; }

    static String download(Context c) {
        if (ready(c)) return "الكاشف جاهز ✓";
        long old = Settings.of(c).getLong("dl_ctd", -1);
        DownloadManager manager = c.getSystemService(DownloadManager.class);
        if (old >= 0) manager.remove(old); // يشيل أي تنزيل ناقص سابق
        file(c).delete();
        long id = manager.enqueue(new DownloadManager.Request(Uri.parse(SOURCE))
                .setTitle("كاشف المانغا")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(c, null, "ctd.onnx"));
        Settings.of(c).edit().putLong("dl_ctd", id).apply();
        return "بدأ التنزيل (95MB)، شوف الإشعارات";
    }

    /** مستطيلات النص {left,top,right,bottom} بإحداثيات الصورة، أو قائمة فارغة إذا ما گدر. */
    static synchronized List<int[]> find(Context c, Bitmap page) {
        List<int[]> out = new ArrayList<>();
        if (!ready(c)) return out;
        try {
            float k = (float) SIZE / Math.max(page.getWidth(), page.getHeight());
            Bitmap input = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
            input.eraseColor(0xFF000000);
            new Canvas(input).drawBitmap(Bitmap.createScaledBitmap(page,
                    Math.round(page.getWidth() * k), Math.round(page.getHeight() * k), true), 0, 0, null);
            int[] px = new int[SIZE * SIZE];
            input.getPixels(px, 0, SIZE, 0, 0, SIZE, SIZE);
            float[] data = new float[3 * SIZE * SIZE];
            for (int i = 0; i < px.length; i++) {
                data[i] = ((px[i] >> 16) & 255) / 255f;
                data[px.length + i] = ((px[i] >> 8) & 255) / 255f;
                data[2 * px.length + i] = (px[i] & 255) / 255f;
            }
            OrtEnvironment env = OrtEnvironment.getEnvironment();
            if (session == null) session = env.createSession(file(c).getAbsolutePath(), new OrtSession.SessionOptions());
            float[][] rows;
            try (OnnxTensor tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(data), new long[]{1, 3, SIZE, SIZE});
                 OrtSession.Result result = session.run(Collections.singletonMap("images", tensor),
                         Collections.singleton("blk"))) {
                rows = ((float[][][]) result.get(0).getValue())[0];
            }
            for (float[] r : boxes(rows)) {
                out.add(new int[]{(int) (r[0] / k), (int) (r[1] / k), (int) (r[2] / k), (int) (r[3] / k)});
            }
        } catch (Exception | OutOfMemoryError | UnsatisfiedLinkError e) {
            out.clear(); // نرجع للكاشف البسيط
        }
        return out;
    }

    /** ترشيح نتائج YOLO: عتبة 0.4 وحذف المتداخل. */
    private static List<float[]> boxes(float[][] rows) {
        List<float[]> found = new ArrayList<>(), keep = new ArrayList<>();
        for (float[] r : rows) {
            float score = r[4] * Math.max(r[5], r[6]);
            if (score > 0.4f) {
                found.add(new float[]{r[0] - r[2] / 2, r[1] - r[3] / 2, r[0] + r[2] / 2, r[1] + r[3] / 2, score});
            }
        }
        found.sort((a, b) -> Float.compare(b[4], a[4]));
        for (float[] a : found) {
            boolean repeated = false;
            for (float[] b : keep) {
                float w = Math.max(0, Math.min(a[2], b[2]) - Math.max(a[0], b[0]));
                float h = Math.max(0, Math.min(a[3], b[3]) - Math.max(a[1], b[1]));
                float union = (a[2] - a[0]) * (a[3] - a[1]) + (b[2] - b[0]) * (b[3] - b[1]) - w * h;
                repeated |= w * h / union > 0.35f;
            }
            if (!repeated) keep.add(a);
        }
        return keep;
    }
}
