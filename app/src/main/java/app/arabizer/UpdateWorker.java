package app.arabizer;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

/** يفحص التحديثات بالخلفية كل 12 ساعة وينبّهك إذا نزل إصدار جديد. */
public final class UpdateWorker extends android.app.job.JobService {
    private static final int JOB_ID = 77;
    private static final String CHANNEL = "updates";

    static void schedule(Context c) {
        if (BuildConfig.UPDATE_REPO == null || BuildConfig.UPDATE_REPO.isEmpty()) return;
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null || js.getPendingJob(JOB_ID) != null) return;
        js.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(c, UpdateWorker.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(12L * 60 * 60 * 1000)
                .setPersisted(true).build());
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            try {
                UpdateCheck.Info info = UpdateCheck.available(this, true);
                String notified = Settings.of(this).getString("update_notified", "");
                if (info != null && !info.tag.equals(notified)) {
                    notifyUpdate(info);
                    Settings.of(this).edit().putString("update_notified", info.tag).apply();
                }
            } finally {
                jobFinished(params, false);
            }
        }, "arabizer-update").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }

    private void notifyUpdate(UpdateCheck.Info info) {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return;
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "تحديثات معرّب",
                NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String first = info.notes.trim().split("\\r?\\n")[0];
        nm.notify(9, new android.app.Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("🎉 تحديث جديد لمعرّب " + info.tag)
                .setContentText(first.isEmpty() ? "افتح التطبيق لتنزيله" : first)
                .setStyle(new android.app.Notification.BigTextStyle().bigText(info.notes))
                .setContentIntent(open).setAutoCancel(true).build());
    }
}
