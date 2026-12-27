package app.arabizer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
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
    /** 1 قراءة، 2 ترجمة، 3 توقيع، 4 خلص */
    static volatile int stage;
    static volatile String sample = "";
    static volatile String error;
    static volatile long startedAt, translateStart;
    static volatile int translateBase = -1;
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

    /** نسخة من الأصل: لإعادة البناء بعد التعديل، وللاحتياط قبل المسح. */
    static File savedSource(Context c) {
        File dir = new File(c.getFilesDir(), "source");
        File parts = new File(dir, "parts"), apk = new File(dir, "app.apk");
        return parts.isDirectory() ? parts : apk.isFile() ? apk : null;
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
        manager().createNotificationChannel(
                new NotificationChannel("job", "التعريب", NotificationManager.IMPORTANCE_LOW));
        Notification notification = notification(0, 0);
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(1, notification);
        }
        if (!running) {
            running = true;
            done = total = 0;
            stage = 1;
            sample = "";
            error = null;
            translateBase = -1;
            startedAt = System.currentTimeMillis();
            packageName = null;
            Uri uri = intent.getData();
            String app = intent.getStringExtra("package");
            boolean rebuild = intent.getBooleanExtra("rebuild", false);
            worker = new Thread(() -> run(uri, app, rebuild));
            worker.start();
        }
        return START_NOT_STICKY;
    }

    private NotificationManager manager() {
        return getSystemService(NotificationManager.class);
    }

    private void notifyFinished() {
        manager().createNotificationChannel(
                new NotificationChannel("done", "انتهاء التعريب", NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(this, 3,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE);
        manager().notify(3, new Notification.Builder(this, "done")
                .setSmallIcon(R.drawable.ic_fg)
                .setContentTitle(error == null ? "خلص التعريب ✓" : "فشل التعريب")
                .setContentText(status)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build());
    }

    private Notification notification(int d, int t) {
        return new Notification.Builder(this, "job")
                .setSmallIcon(R.drawable.ic_fg)
                .setContentTitle("معرّب يشتغل…")
                .setContentText(t > 0 ? "ترجمة " + d + " من " + t : "تجهيز")
                .setProgress(t, d, t == 0)
                .setOnlyAlertOnce(true)
                .build();
    }

    private void run(Uri uri, String app, boolean rebuild) {
        PowerManager.WakeLock lock = getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "arabizer:job");
        File work = new File(getCacheDir(), "work");
        try {
            lock.acquire(60 * 60 * 1000L);
            Source.delete(work);
            work.mkdirs();
            output(this).delete();
            status = "قراءة الملف…";
            File source = rebuild ? savedSource(this) : keepSource(app != null
                    ? Source.fromInstalled(this, app, work) : Source.fromUri(this, uri, work));
            if (source == null) throw new IllegalStateException("اختر التطبيق من جديد.");
            boolean gemini = !Settings.of(this).getString("key", "").trim().isEmpty();
            File cacheFile = cacheFile(this, gemini);
            Map<String, String> cache = load(cacheFile);
            File unsigned = new File(work, "unsigned.apk");
            ApkArabizer.Result result;
            ApkArabizer.Options options = new ApkArabizer.Options();
            options.language = Settings.language(this);
            options.gameFiles = Settings.of(this).getBoolean("gameFiles", true);
            options.shape = Settings.of(this).getBoolean("shape", false);
            options.rtl = Settings.of(this).getBoolean("rtl", false);
            try (Engine engine = Settings.engine(this)) {
                status = "استخراج النصوص وتجهيز المترجم (أول مرة تنزل اللغة)…";
                result = ApkArabizer.arabize(source, unsigned, engine, cache,
                        () -> {
                            Map<String, String> keep = new HashMap<>(cache);
                            keep.keySet().removeIf(source_ -> !engine.keep(source_)
                                    || Glossary.user(source_) != null);
                            save(cacheFile, keep);
                        }, (d, t, from, to) -> {
                            if (translateBase < 0) {
                                translateBase = d;
                                translateStart = System.currentTimeMillis();
                            }
                            stage = 2;
                            done = d;
                            total = t;
                            sample = from + "\n⬅ " + (to == null ? "—" : to);
                            status = "ترجمة " + d + " من " + t;
                            manager().notify(1, notification(d, t));
                        }, options);
            }
            stage = 3;
            status = "بناء الملف وتوقيعه…";
            Signer.sign(unsigned, output(this));
            packageName = result.packageName;
            save(lastPairs(this), result.pairs);
            History.add(this, result.packageName, result.translated, result.total, result.languages);
            stage = 4;
            status = "تم ✓ ترجمنا " + result.translated + " من " + result.total
                    + " نص، وأخذنا " + result.reused + " ترجمة عربية جاهزة من التطبيق."
                    + (result.languages.isEmpty() ? "" : " اللغات المكتشفة: " + result.languages + ".")
                    + (result.gameStrings > 0 ? " وبيها " + result.gameStrings + " نص من ملفات اللعبة." : "")
                    + (result.note == null ? "" : "\n⚠️ " + result.note);
        } catch (InterruptedException e) {
            status = "انلغت العملية.";
        } catch (Throwable e) {
            output(this).delete();
            status = "صار خطأ: " + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
            error = "Android " + Build.VERSION.RELEASE + " / " + Build.MODEL + " / stage " + stage
                    + "\n" + android.util.Log.getStackTraceString(e);
        } finally {
            Source.delete(work);
            if (lock.isHeld()) lock.release();
            running = false;
            stopForeground(STOP_FOREGROUND_REMOVE);
            if (stage == 4 || error != null) notifyFinished();
            stopSelf();
        }
    }

    private File keepSource(File source) throws java.io.IOException {
        File dir = new File(getFilesDir(), "source");
        Source.delete(dir);
        dir.mkdirs();
        File target = new File(dir, source.isDirectory() ? "parts" : "app.apk");
        if (source.getPath().startsWith(getCacheDir().getPath())) Files.move(source.toPath(), target.toPath());
        else Files.copy(source.toPath(), target.toPath());
        return target;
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
