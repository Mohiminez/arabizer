package app.arabizer;

import android.app.DownloadManager;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import java.io.*;

/** النموذج المحلي داخل التطبيق: ينزل بالخلفية عن طريق أندرويد ويشتغل بـllama.cpp. */
final class Llama {
    private static native boolean load(String path);
    private static native byte[] run(byte[] prompt);

    private static String name(Context c) {
        return Settings.of(c).getBoolean("big", false) ? "gemma-3-4b-it-Q4_K_M.gguf" : "gemma-3-1b-it-Q4_K_M.gguf";
    }

    private static File file(Context c) { return new File(c.getExternalFilesDir(null), name(c)); }

    /** جاهز فقط إذا التنزيل اكتمل. */
    static boolean ready(Context c) {
        if (!file(c).exists()) return false;
        if (Settings.of(c).getBoolean("done_" + name(c), false)) return true;
        boolean done = status(c) == DownloadManager.STATUS_SUCCESSFUL;
        if (done) Settings.of(c).edit().putBoolean("done_" + name(c), true).apply();
        return done;
    }

    private static int status(Context c) {
        long id = Settings.of(c).getLong("dl_" + name(c), -1);
        if (id < 0) return -1;
        try (Cursor q = c.getSystemService(DownloadManager.class)
                .query(new DownloadManager.Query().setFilterById(id))) {
            return q != null && q.moveToFirst()
                    ? q.getInt(q.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) : -1;
        }
    }

    static String download(Context c) {
        if (ready(c)) return "النموذج جاهز ✓";
        int s = status(c);
        if (s == DownloadManager.STATUS_RUNNING || s == DownloadManager.STATUS_PENDING
                || s == DownloadManager.STATUS_PAUSED) return "التنزيل شغال، شوف الإشعارات";
        try {
            file(c).delete();
            String repo = name(c).contains("4b") ? "gemma-3-4b-it-GGUF" : "gemma-3-1b-it-GGUF";
            DownloadManager.Request r = new DownloadManager.Request(
                    Uri.parse("https://huggingface.co/ggml-org/" + repo + "/resolve/main/" + name(c)))
                    .setTitle("نموذج معرّب")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalFilesDir(c, null, name(c));
            Settings.of(c).edit().putLong("dl_" + name(c), c.getSystemService(DownloadManager.class).enqueue(r)).apply();
            return "بدأ التنزيل بالخلفية، تگدر تطلع من التطبيق";
        } catch (Exception e) {
            return "ما بدأ التنزيل: " + e.getMessage();
        }
    }

    /** المعالج لازم يدعم dotprod وإلا المكتبة تكرّش. */
    private static boolean supported() {
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/cpuinfo"))) {
            for (String line; (line = r.readLine()) != null; )
                if (line.contains("asimddp")) return true;
        } catch (IOException ignored) {
            return false;
        }
        return false;
    }

    static synchronized String ask(Context c, String prompt) {
        try {
            if (!ready(c) || !supported()) return null;
            System.loadLibrary("arllama");
            if (!load(file(c).getAbsolutePath())) return null;
            byte[] out = run(prompt.getBytes("UTF-8"));
            return out == null ? null : new String(out, "UTF-8").trim();
        } catch (Throwable e) {
            return null;
        }
    }
}
