package app.arabizer;

import android.content.Context;
import java.io.*;
import java.net.*;

/** النموذج المحلي داخل التطبيق: تنزيله مرة وحدة وتشغيله بـllama.cpp. */
final class Llama {
    private static final String URL_ =
            "https://huggingface.co/ggml-org/gemma-3-1b-it-GGUF/resolve/main/gemma-3-1b-it-Q4_K_M.gguf";

    private static native boolean load(String path);
    private static native byte[] run(byte[] prompt);

    static File file(Context c) { return new File(c.getFilesDir(), "model.gguf"); }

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
            if (!file(c).exists() || !supported()) return null;
            System.loadLibrary("arllama");
            if (!load(file(c).getAbsolutePath())) return null;
            byte[] out = run(prompt.getBytes("UTF-8"));
            return out == null ? null : new String(out, "UTF-8").trim();
        } catch (Throwable e) {
            return null;
        }
    }

    interface Progress { void show(String text); }

    private static boolean downloading;

    /** يكمل من مكان ما وقف. يشتغل بخيط خلفي. */
    static void download(Context c, Progress progress) {
        synchronized (Llama.class) {
            if (downloading) return;
            downloading = true;
        }
        new Thread(() -> {
            File part = new File(c.getFilesDir(), "model.part");
            try {
                if (!supported()) { progress.show("معالج تلفونك ما يدعم النموذج المحلي"); return; }
                if (file(c).exists()) { progress.show("النموذج جاهز ✓"); return; }
                HttpURLConnection h = (HttpURLConnection) new URL(URL_).openConnection();
                long have = part.length();
                if (have > 0) h.setRequestProperty("Range", "bytes=" + have + "-");
                h.setReadTimeout(30000);
                int code = h.getResponseCode();
                if (code != 200 && code != 206) throw new IOException("HTTP " + code);
                if (code == 200) have = 0;
                long total = have + h.getContentLengthLong();
                try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(part, have > 0)) {
                    byte[] b = new byte[1 << 16];
                    int last = -1;
                    for (int n; (n = in.read(b)) > 0; ) {
                        out.write(b, 0, n);
                        have += n;
                        int pct = (int) (have * 100 / Math.max(1, total));
                        if (pct != last) progress.show("تنزيل النموذج " + (last = pct) + "%");
                    }
                }
                if (have < total || !part.renameTo(file(c))) throw new IOException("ناقص");
                progress.show("النموذج جاهز ✓ يشتغل أوفلاين");
            } catch (Exception e) {
                progress.show("فشل التنزيل، اضغط مرة ثانية للإكمال (" + e.getMessage() + ")");
            } finally {
                synchronized (Llama.class) { downloading = false; }
            }
        }).start();
    }
}
