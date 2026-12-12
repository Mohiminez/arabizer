package app.arabizer;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.File;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Scanner;
import java.util.TreeMap;

public class MainActivity extends Activity {
    private static final int PICK = 1, SAVE = 2, CAPTURE = 3, EXPORT = 4, IMPORT = 5;

    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout column;
    private EditText key, model;
    private Button pick, installed, cancel, install, save, uninstall, overlay;
    private ProgressBar bar;
    private TextView status;
    private String message = "";

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            boolean running = JobService.running;
            boolean ready = !running && JobService.output(MainActivity.this).exists();
            status.setText(message.isEmpty() ? JobService.status : message);
            bar.setMax(Math.max(JobService.total, 1));
            bar.setProgress(JobService.done);
            pick.setEnabled(!running);
            installed.setEnabled(!running);
            cancel.setVisibility(running ? View.VISIBLE : View.GONE);
            install.setEnabled(ready);
            save.setEnabled(ready);
            uninstall.setEnabled(ready && JobService.packageName != null);
            main.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        column.setPadding(pad, pad, pad, pad);
        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        scroll.setFitsSystemWindows(true);
        scroll.addView(column);

        text("لغة التطبيق أو اللعبة الأصلية:");
        Spinner language = new Spinner(this);
        language.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, Settings.NAMES));
        language.setSelection(Settings.of(this).getInt("language", 0));
        language.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Settings.of(MainActivity.this).edit().putInt("language", position).apply();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        column.addView(language);

        text("مفتاح Gemini (اختياري، ترجمة أقوى بكثير). بدونه تشتغل الترجمة على جهازك.");
        key = field("الصق المفتاح من aistudio.google.com", Settings.of(this).getString("key", ""));
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        model = field("اسم النموذج", Settings.of(this).getString("model", Settings.DEFAULT_MODEL));

        button("اختبر المفتاح", this::testKey);

        text("تعريب ملف");
        pick = button("اختر ملف APK / XAPK / APKS", () -> startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK));
        installed = button("اختر تطبيق مثبت على الجهاز", this::chooseInstalled);
        cancel = button("إلغاء", JobService::cancel);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        column.addView(bar);
        status = text("");
        uninstall = button("١. امسح النسخة الأصلية (تروح بياناتها)", () -> startActivity(
                new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + JobService.packageName))));
        install = button("٢. ثبّت المعرّبة", this::installResult);
        save = button("أو احفظ الملف", () -> startActivityForResult(
                new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/vnd.android.package-archive")
                        .putExtra(Intent.EXTRA_TITLE, "arabized.apk"), SAVE));

        text("صحّح الترجمة: صدّرها، عدّل العربي، استوردها، ثم عرّب مرة ثانية");
        button("صدّر ترجمة آخر تطبيق", () -> startActivityForResult(
                new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/json")
                        .putExtra(Intent.EXTRA_TITLE, "translation.json"), EXPORT));
        button("استورد ترجمة معدّلة", () -> startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), IMPORT));

        text("ترجمة فوق الشاشة (أي لعبة، بدون تعديلها)\nضغطة: ترجم الشاشة. ضغطة مطولة: حدد منطقة الحوار وتترجم تلقائياً.");
        CheckBox vision = new CheckBox(this);
        vision.setText("للخطوط المزخرفة: Gemini يقرأ صورة المربع (يحتاج مفتاح)");
        vision.setChecked(Settings.of(this).getBoolean("vision", false));
        vision.setOnCheckedChangeListener((view, on) ->
                Settings.of(this).edit().putBoolean("vision", on).apply());
        column.addView(vision);
        overlay = button("شغّل الزر العائم", this::startOverlay);
        button("أوقف الزر العائم", () -> stopService(new Intent(this, OverlayService.class)));

        setContentView(scroll);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 0);
        }
        onNewIntent(getIntent());
    }

    @Override
    protected void onResume() {
        super.onResume();
        main.post(refresh);
    }

    @Override
    protected void onPause() {
        super.onPause();
        main.removeCallbacks(refresh);
        saveSettings();
    }

    private void saveSettings() {
        Settings.of(this).edit()
                .putString("key", key.getText().toString().trim())
                .putString("model", model.getText().toString().trim())
                .apply();
    }

    private TextView text(String value) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setPadding(0, 24, 0, 8);
        column.addView(view);
        return view;
    }

    private EditText field(String hint, String value) {
        EditText view = new EditText(this);
        view.setHint(hint);
        view.setText(value);
        view.setSingleLine(true);
        column.addView(view);
        return view;
    }

    private Button button(String label, Runnable action) {
        Button view = new Button(this);
        view.setText(label);
        view.setOnClickListener(v -> action.run());
        column.addView(view);
        return view;
    }

    private void chooseInstalled() {
        PackageManager manager = getPackageManager();
        Map<String, String> apps = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (ResolveInfo info : manager.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            String name = info.activityInfo.packageName;
            if (!name.equals(getPackageName())) {
                apps.put(info.loadLabel(manager) + "\n" + name, name);
            }
        }
        List<String> labels = new ArrayList<>(apps.keySet());
        new AlertDialog.Builder(this)
                .setTitle("اختر التطبيق")
                .setItems(labels.toArray(new String[0]),
                        (dialog, i) -> startJob(null, apps.get(labels.get(i))))
                .show();
    }

    private void testKey() {
        saveSettings();
        String k = key.getText().toString().trim(), m = model.getText().toString().trim();
        message = "جاري الفحص…";
        new Thread(() -> {
            String outcome;
            try {
                int code = GeminiEngine.check(k, m);
                outcome = code == 200 ? "المفتاح والنموذج يشتغلون."
                        : "ما اشتغل (" + code + "). تأكد من المفتاح واسم النموذج.";
            } catch (Exception e) {
                outcome = "ماكو اتصال: " + e.getMessage();
            }
            String result = outcome;
            main.post(() -> message = result);
        }).start();
    }

    private void exportTo(Uri uri) {
        try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
            Map<String, String> pairs = JobService.load(JobService.lastPairs(this));
            out.write(new JSONObject(pairs).toString(2).getBytes(StandardCharsets.UTF_8));
            message = pairs.isEmpty() ? "ماكو ترجمة سابقة." : "تصدّر " + pairs.size() + " نص.";
        } catch (Exception e) {
            message = "فشل التصدير: " + e.getMessage();
        }
    }

    private void importFrom(Uri uri) {
        if (JobService.running) {
            message = "انتظر حتى يخلص التعريب.";
            return;
        }
        try (Scanner in = new Scanner(getContentResolver().openInputStream(uri), "UTF-8")
                .useDelimiter("\\A")) {
            JSONObject json = new JSONObject(in.next());
            Map<String, String> good = new HashMap<>();
            int bad = 0;
            for (Iterator<String> keys = json.keys(); keys.hasNext(); ) {
                String source = keys.next(), arabic = json.getString(source);
                if (Text.sameTokens(source, arabic)) good.put(source, arabic);
                else bad++;
            }
            for (boolean ai : new boolean[]{false, true}) {
                File file = JobService.cacheFile(this, ai);
                Map<String, String> cache = JobService.load(file);
                cache.putAll(good);
                JobService.save(file, cache);
            }
            message = "انستوردت " + good.size() + " ترجمة."
                    + (bad > 0 ? " انرفضت " + bad + " لأن رموزها تغيرت." : "")
                    + " عرّب التطبيق مرة ثانية.";
        } catch (Exception e) {
            message = "ملف غير صالح: " + e.getMessage();
        }
    }

    private void startJob(Uri uri, String packageName) {
        saveSettings();
        message = "";
        Intent intent = new Intent(this, JobService.class).putExtra("package", packageName);
        if (uri != null) intent.setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startForegroundService(intent);
    }

    private void installResult() {
        if (!getPackageManager().canRequestPackageInstalls()) {
            startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        try {
            Installer.install(this, JobService.output(this));
        } catch (Exception e) {
            message = "فشل التثبيت: " + e.getMessage();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (!Installer.ACTION.equals(intent.getAction())) return;
        int result = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999);
        if (result == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) startActivity(confirm);
        } else if (result == PackageInstaller.STATUS_SUCCESS) {
            message = "تثبّت بنجاح.";
        } else {
            message = "ما تثبّت: " + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    + " (امسح النسخة الأصلية أولاً)";
        }
    }

    private void startOverlay() {
        saveSettings();
        if (!android.provider.Settings.canDrawOverlays(this)) {
            startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        if (Settings.language(this).equals("ru")) {
            message = "قراءة الشاشة ما تدعم الروسي.";
            return;
        }
        MediaProjectionManager manager = getSystemService(MediaProjectionManager.class);
        Intent consent = Build.VERSION.SDK_INT >= 34
                ? manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
                : manager.createScreenCaptureIntent();
        startActivityForResult(consent, CAPTURE);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (result != RESULT_OK || data == null) return;
        if (request == CAPTURE) {
            startForegroundService(new Intent(this, OverlayService.class)
                    .putExtra("code", result).putExtra("data", data));
            moveTaskToBack(true);
        } else if (request == EXPORT && data.getData() != null) {
            exportTo(data.getData());
        } else if (request == IMPORT && data.getData() != null) {
            importFrom(data.getData());
        } else if (request == PICK && data.getData() != null) {
            startJob(data.getData(), null);
        } else if (request == SAVE && data.getData() != null) {
            Uri uri = data.getData();
            new Thread(() -> {
                String outcome;
                try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    Files.copy(JobService.output(this).toPath(), out);
                    outcome = "انحفظ الملف.";
                } catch (Exception e) {
                    outcome = "فشل الحفظ: " + e.getMessage();
                }
                String done = outcome;
                main.post(() -> message = done);
            }).start();
        }
    }
}
