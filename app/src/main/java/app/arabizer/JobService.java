package app.arabizer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** يعرّب بالخلفية حتى لو طلعت من التطبيق. */
public class JobService extends Service {
    static volatile boolean running;
    static volatile String status = "";
    static volatile int done, total;
    static volatile String packageName;
    private static Thread worker;

    static File output(Context c) {
        return new File(c.getFilesDir(), "arabized.apk");
    }

    static File cacheFile(Context c, boolean ai) {
        return new File(c.getFilesDir(), "cache2-" + Settings.language(c) + (ai ? "-ai" : "") + ".json");
    }

    /** ترجمات آخر تطبيق، للتصدير. */
    static File lastPairs(Context c) {
        return new File(c.getFilesDir(), "last.json");
    }

    static void cancel() {
        Thread t = worker;
        if (t != null) t.interrupt();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(
                new NotificationChannel("job", "التعريب", NotificationManager.IMPORTANCE_LOW));
        Notification notification = new Notification.Builder(this, "job")
                .setSmallIcon(android.R.drawable.ic_menu_edit)
                .setContentTitle("معرّب يشتغل…")
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(1, notification);
        }
        if (!running) {
            running = true;
            done = total = 0;
            packageName = null;
            Uri uri = intent.getData();
            String app = intent.getStringExtra("package");
            worker = new Thread(() -> run(uri, app));
            worker.start();
        }
        return START_NOT_STICKY;
    }

    private void run(Uri uri, String app) {
        PowerManager.WakeLock lock = getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "arabizer:job");
        File work = new File(getCacheDir(), "work");
        try {
            lock.acquire(60 * 60 * 1000L);
            Source.delete(work);
            work.mkdirs();
            output(this).delete();
            status = "قراءة الملف…";
            File source = app != null ? Source.fromInstalled(this, app, work)
                    : Source.fromUri(this, uri, work);
            boolean gemini = !Settings.of(this).getString("key", "").trim().isEmpty();
            File cacheFile = cacheFile(this, gemini);
            Map<String, String> cache = load(cacheFile);
            File unsigned = new File(work, "unsigned.apk");
            ApkArabizer.Result result;
            try (Engine engine = Settings.engine(this)) {
                status = "ترجمة… (أول مرة تنزل اللغة)";
                result = ApkArabizer.arabize(source, unsigned, engine, cache,
                        () -> {
                            Map<String, String> keep = new HashMap<>(cache);
                            keep.keySet().removeIf(source_ -> !engine.keep(source_));
                            save(cacheFile, keep);
                        }, (d, t) -> {
                            done = d;
                            total = t;
                            status = "ترجمة " + d + " من " + t;
                        });
            }
            status = "توقيع الملف…";
            Signer.sign(unsigned, output(this));
            packageName = result.packageName;
            save(lastPairs(this), result.pairs);
            status = "تم تعريب " + result.translated + " من " + result.total + " نص.";
        } catch (InterruptedException e) {
            status = "انلغت العملية.";
        } catch (Throwable e) {
            output(this).delete();
            status = "صار خطأ: " + e.getMessage();
        } finally {
            Source.delete(work);
            if (lock.isHeld()) lock.release();
            running = false;
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        }
    }

    static Map<String, String> load(File file) {
        Map<String, String> map = new HashMap<>();
        try {
            JSONObject json = new JSONObject(
                    new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
            for (Iterator<String> keys = json.keys(); keys.hasNext(); ) {
                String key = keys.next();
                map.put(key, json.getString(key));
            }
        } catch (Exception ignored) {
            // ماكو ذاكرة سابقة
        }
        return map;
    }

    static void save(File file, Map<String, String> map) {
        try {
            Files.write(file.toPath(), new JSONObject(map).toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
            // الذاكرة اختيارية
        }
    }
}
