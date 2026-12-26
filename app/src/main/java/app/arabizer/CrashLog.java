package app.arabizer;

import android.content.Context;
import android.os.Build;

import java.io.File;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Date;

/** يحفظ سبب أي انغلاق مفاجئ بملف، حتى تنسخه من التطبيق وتعطيني إياه. */
final class CrashLog {
    private static boolean installed;

    private CrashLog() {}

    static synchronized void install(Context context) {
        if (installed) return;
        installed = true;
        File file = file(context);
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                StringWriter trace = new StringWriter();
                error.printStackTrace(new PrintWriter(trace));
                String report = new Date() + "\n" + Build.MANUFACTURER + " " + Build.MODEL
                        + " / Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n"
                        + "thread: " + thread.getName() + "\n\n" + trace;
                Files.write(file.toPath(), report.getBytes(StandardCharsets.UTF_8));
            } catch (Throwable ignored) {
                // ما نكسر الانغلاق الأصلي
            }
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }

    private static File file(Context c) {
        return new File(c.getApplicationContext().getFilesDir(), "crash.txt");
    }

    /** نص آخر انغلاق، أو null. */
    static String last(Context c) {
        try {
            File f = file(c);
            return f.exists() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8) : null;
        } catch (Exception e) {
            return null;
        }
    }

    static void clear(Context c) {
        file(c).delete();
    }
}
