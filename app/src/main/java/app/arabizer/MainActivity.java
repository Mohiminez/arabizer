package app.arabizer;

import android.view.ViewGroup;
import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.Switch;
import android.widget.Toast;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.File;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;


public class MainActivity extends Activity {
    private static final int PICK = 1, SAVE = 2, CAPTURE = 3, EXPORT = 4, IMPORT = 5, BACKUP = 6;
    static final String ACTION_OVERLAY = "app.arabizer.OVERLAY";

    private final Handler main = new Handler(Looper.getMainLooper());
    private EditText key, model;
    private Button pick, installed, cancel, install, save, uninstall;
    private RingView ring;
    private GlassBackground background;
    private TextView engine, glassInfo, crashBanner, diagInfo;
    private LinearLayout updateCard, historyCard;
    private TextView historyText;
    private Button copyError;
    private TextView status, sample, detail, steps;
    private LinearLayout progressCard, resultCard;
    private String message = "";

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            boolean running = JobService.running;
            boolean ready = !running && JobService.output(MainActivity.this).exists();
            int stage = JobService.stage, done = JobService.done, total = JobService.total;
            status.setText(message.isEmpty() ? JobService.status : message);
            ((View) status.getParent()).setVisibility(
                    status.getText().length() > 0 ? View.VISIBLE : View.GONE);
            copyError.setVisibility(JobService.error != null ? View.VISIBLE : View.GONE);
            progressCard.setVisibility(running ? View.VISIBLE : View.GONE);
            resultCard.setVisibility(ready ? View.VISIBLE : View.GONE);
            if (running) {
                steps.setText(step(1, stage, "قراءة") + "     " + step(2, stage, "ترجمة")
                        + "     " + step(3, stage, "توقيع"));
                ring.set(total > 0 ? done * 100 / total : 0, stage != 2 || total <= 0);
                sample.setText(JobService.sample);
                detail.setText(timing(stage, done, total));
            }
            if (glassInfo != null) glassInfo.setText(Ui.glassStatus());
            pick.setEnabled(!running);
            installed.setEnabled(!running);
            uninstall.setVisibility(JobService.packageName != null ? View.VISIBLE : View.GONE);
            main.postDelayed(this, 500);
        }
    };

    private static String step(int n, int current, String name) {
        return (current > n ? "✓ " : current == n ? "● " : "○ ") + name;
    }

    private static String clock(long seconds) {
        return String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60);
    }

    private static String timing(int stage, int done, int total) {
        long now = System.currentTimeMillis();
        String text = "مضى " + clock((now - JobService.startedAt) / 1000);
        int fresh = done - JobService.translateBase;
        if (stage == 2 && JobService.translateBase >= 0 && fresh > 0) {
            long left = (now - JobService.translateStart) * (total - done) / fresh / 1000;
            text += "  •  باقي تقريباً " + clock(left);
        }
        return text;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Ui.load(this);
        CrashLog.install(this);
        LinearLayout root = Ui.column(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setFitsSystemWindows(true);
        int pad = Ui.dp(this, 16);
        root.setPadding(pad, pad, pad, 0);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        int hp = Ui.dp(this, 10);
        header.setPadding(hp, hp, hp, hp);
                ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_fg);
        header.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 60), Ui.dp(this, 60)));
        LinearLayout names = Ui.column(this);
        names.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        TextView appName = Ui.title(names, "معرّب");
        appName.setTextSize(28);
        engine = new TextView(this);
        engine.setTextColor(Color.WHITE);
        engine.setTextSize(12);
        engine.setGravity(Gravity.CENTER);
        engine.setPadding(Ui.dp(this, 12), Ui.dp(this, 5), Ui.dp(this, 12), Ui.dp(this, 5));
        engine.setBackground(Ui.round(this, 0x40000000, 14));
        LinearLayout.LayoutParams chip = new LinearLayout.LayoutParams(-2, -2);
        chip.topMargin = Ui.dp(this, 2);
        chip.gravity = Gravity.START;
        names.addView(engine, chip);
        header.addView(names, new LinearLayout.LayoutParams(0, -2, 1f));
        Ui.add(root, header, 0);
        crashBanner = new TextView(this);
        crashBanner.setText("التطبيق انغلق آخر مرة. اضغط هنا لنسخ السبب وابعثه لي");
        crashBanner.setTextColor(Color.WHITE);
        crashBanner.setTextSize(14);
        crashBanner.setPadding(pad, pad / 2, pad, pad / 2);
        crashBanner.setBackground(Ui.round(this, 0xCCB4232A, 16));
        crashBanner.setVisibility(View.GONE);
        crashBanner.setOnClickListener(v -> {
            String report = CrashLog.last(this);
            if (report == null) return;
            ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                    .setPrimaryClip(android.content.ClipData.newPlainText("crash", report));
            CrashLog.clear(this);
            crashBanner.setVisibility(View.GONE);
            Toast.makeText(this, "تم النسخ. الصقه بالمحادثة", Toast.LENGTH_LONG).show();
        });
        Ui.add(root, crashBanner, 10);

        updateCard = Ui.column(this);
        updateCard.setBackground(Ui.glassGradient(this, 22));
        updateCard.setPadding(pad, pad, pad, pad);
        updateCard.setVisibility(View.GONE);
        Ui.add(root, updateCard, 10);
        UpdateWorker.schedule(this);

        LinearLayout tabs = new LinearLayout(this);
        tabs.setBackground(Ui.glass(this, 40)); // شريط كبسولة
        tabs.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        FrameLayout pages = new FrameLayout(this);
        root.addView(pages, new LinearLayout.LayoutParams(-1, 0, 1));
        String[] titles = {"الرئيسية", "قاموسي", "الإعدادات"};
        LinearLayout[] columns = new LinearLayout[3];
        ScrollView[] scrolls = new ScrollView[3];
        TextView[] chips = new TextView[3];
        for (int i = 0; i < 3; i++) {
            columns[i] = Ui.column(this);
            columns[i].setPadding(0, 0, 0, pad);
            scrolls[i] = new ScrollView(this);
            scrolls[i].setVerticalFadingEdgeEnabled(true);
            scrolls[i].setFadingEdgeLength(Ui.dp(this, 28));
            scrolls[i].setVerticalScrollBarEnabled(false);
            scrolls[i].setOnScrollChangeListener((v, x, y, ox, oy) -> Ui.invalidateGlass());
            scrolls[i].addView(columns[i]);
            pages.addView(scrolls[i]);
            chips[i] = new TextView(this);
            chips[i].setText(titles[i]);
            chips[i].setTextColor(Color.WHITE);
            chips[i].setCompoundDrawablesWithIntrinsicBounds(0,
                    new int[]{R.drawable.tab_file, R.drawable.tab_screen, R.drawable.tab_settings}[i], 0, 0);
            chips[i].setGravity(Gravity.CENTER);
            chips[i].setPadding(0, pad / 2, 0, pad / 2);
            Ui.feel(chips[i]);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            tabs.addView(chips[i], p);
            int index = i;
            chips[i].setOnClickListener(v -> {
                Ui.tick(v);
                select(index, scrolls, chips, columns, true);
            });
        }
        buildFilePage(columns[0]);
        buildScreenPage(columns[1]);
        buildSettingsPage(columns[2]);
        select(0, scrolls, chips, columns, false);

        background = new GlassBackground(this);
        FrameLayout shell = new FrameLayout(this);
        shell.addView(background, new FrameLayout.LayoutParams(-1, -1));
        shell.addView(root, new FrameLayout.LayoutParams(-1, -1));
        // شريط التنقل بالأسفل، قريب من الإبهام
        Ui.add(root, tabs, 8);
        ((LinearLayout.LayoutParams) tabs.getLayoutParams()).bottomMargin = Ui.dp(this, 8);
        Home.arrange((ViewGroup) scrolls[0].getChildAt(0), (ViewGroup) scrolls[1].getChildAt(0),
                (ViewGroup) scrolls[2].getChildAt(0));
        setContentView(shell);
        if (!Settings.of(this).getBoolean("welcomed", false)) {
            new android.app.AlertDialog.Builder(this)
                    .setTitle("أهلاً بمعرّب")
                    .setMessage("ترجم الشاشة: يطلع زر عائم، اضغطه فوق أي لعبة أو مانغا.\n"
                            + "عرّب تطبيق: يبني نسخة معرّبة، وقد يحتاج مسح الأصلي.\n\n"
                            + "إذا شغّلت Google أو Gemini تنرسل النصوص إلهم.")
                    .setPositiveButton("تمام", (d, w) ->
                            Settings.of(this).edit().putBoolean("welcomed", true).apply())
                    .show();
        }
        Ui.applyFont(shell);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 0);
        }
        if (state == null) onNewIntent(getIntent());
    }

    private void select(int index, ScrollView[] scrolls, TextView[] chips, LinearLayout[] columns,
                        boolean animate) {
        for (int i = 0; i < 3; i++) {
            scrolls[i].setVisibility(i == index ? View.VISIBLE : View.GONE);
            chips[i].setBackground(i == index ? Ui.glassGradient(this, 34) : null);
            if (i == index) { // عدسة "سائلة" تتمدد وترجع
                chips[i].setScaleX(0.7f);
                chips[i].setScaleY(0.85f);
                chips[i].animate().scaleX(1f).scaleY(1f).setDuration(420)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(2.2f));
            }
            chips[i].setTypeface(null, i == index ? android.graphics.Typeface.BOLD
                    : android.graphics.Typeface.NORMAL);
        }
        if (animate) Ui.reveal(columns[index]);
    }

    private void buildFilePage(LinearLayout page) {
        LinearLayout choose = Ui.card(this, page);
        Ui.title(choose, "شنو تريد تعرّب؟");
        installed = Ui.button(choose, "تطبيق أو لعبة مثبتة", true,
                () -> AppPicker.show(this, id -> startJob(null, id)));
        pick = Ui.button(choose, "ملف APK / XAPK / APKS", false, () -> startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK));

        toggle(choose, "ترجم ملفات اللغة داخل اللعبة (JSON)", "gameFiles", true);
        toggle(choose, "اعكس اتجاه واجهة التطبيق (يمين لليسار)", "rtl", false);
        toggle(choose, "أصلح العربي المقطّع باللعبة", "shape", false);

        LinearLayout statusCard = Ui.card(this, page);
        status = Ui.text(statusCard, "", 15, Color.WHITE);
        copyError = Ui.button(statusCard, "انسخ تفاصيل الخطأ", false, () -> {
            getSystemService(ClipboardManager.class)
                    .setPrimaryClip(ClipData.newPlainText("error", JobService.error));
            message = "انتسخ. الصقه بالمحادثة.";
        });

        progressCard = Ui.card(this, page);
        steps = Ui.text(progressCard, "", 14, Ui.GOOD);
        ring = new RingView(this);
        LinearLayout.LayoutParams ringParams = new LinearLayout.LayoutParams(
                Ui.dp(this, 150), Ui.dp(this, 150));
        ringParams.gravity = Gravity.CENTER_HORIZONTAL;
        ringParams.topMargin = Ui.dp(this, 8);
        progressCard.addView(ring, ringParams);
        detail = Ui.text(progressCard, "", 13, Ui.MUTED);
        sample = Ui.text(progressCard, "", 14, Color.WHITE);
        sample.setMaxLines(4);
        sample.setBackground(Ui.glass(this, 12));
        sample.setPadding(24, 18, 24, 18);
        cancel = Ui.button(progressCard, "إلغاء", false, JobService::cancel);

        resultCard = Ui.card(this, page);
        Ui.title(resultCard, "الملف المعرّب جاهز ");
        uninstall = Ui.button(resultCard, "١. امسح النسخة الأصلية (تروح بياناتها)", false,
                () -> startActivity(new Intent(Intent.ACTION_DELETE,
                        Uri.parse("package:" + JobService.packageName))));
        install = Ui.button(resultCard, "٢. ثبّت المعرّبة", true, this::installResult);
        save = Ui.button(resultCard, "احفظ الملف", false, () -> startActivityForResult(
                new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/vnd.android.package-archive")
                        .putExtra(Intent.EXTRA_TITLE, "arabized.apk"), SAVE));

        LinearLayout fix = Ui.card(this, page);
        Ui.title(fix, "صحّح الترجمة");
        Ui.text(fix, "عدّل أي نص من المحرر ثم أعد بناء الملف، أو صدّر واستورد.", 13, Ui.MUTED);
        Ui.button(fix, "محرر الترجمة", true, () -> Editor.show(this, this::rebuild));
        Ui.button(fix, "احفظ نسخة من الأصلي (قبل المسح)", false, this::backup);
        Ui.button(fix, "صدّر ترجمة آخر تطبيق", false, () -> startActivityForResult(
                new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/json")
                        .putExtra(Intent.EXTRA_TITLE, "translation.json"), EXPORT));
        Ui.button(fix, "استورد ترجمة معدّلة", false, () -> startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), IMPORT));

        historyCard = Ui.card(this, page);
        Ui.title(historyCard, "سجل التعريب");
        historyText = Ui.text(historyCard, "", 13, Ui.MUTED);
    }

    private void showHistory() {
        String h = History.summary(this, 6);
        historyCard.setVisibility(h.isEmpty() ? View.GONE : View.VISIBLE);
        historyText.setText(h);
    }

    private void toggle(LinearLayout parent, String label, String pref, boolean fallback) {
        toggle(parent, label, pref, fallback, null);
    }

    private void toggle(LinearLayout parent, String label, String pref, boolean fallback,
                        Runnable changed) {
        Switch box = new Switch(this);
        box.setText(label);
        box.setTextColor(Color.WHITE);
        box.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        int tw = Ui.dp(this, 50), th = Ui.dp(this, 28);
        android.graphics.drawable.StateListDrawable track = new android.graphics.drawable.StateListDrawable();
        android.graphics.drawable.GradientDrawable trackOn = Ui.gradient(this, 14);
        trackOn.setSize(tw, th);
        android.graphics.drawable.GradientDrawable off = Ui.round(this, 0x55FFFFFF, 14);
        off.setSize(tw, th);
        off.setStroke(Ui.dp(this, 1), 0x66FFFFFF);
        track.addState(new int[]{android.R.attr.state_checked}, trackOn);
        track.addState(new int[]{}, off);
        android.graphics.drawable.GradientDrawable dot = new android.graphics.drawable.GradientDrawable();
        dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        dot.setColor(Color.WHITE);
        dot.setSize(Ui.dp(this, 22), Ui.dp(this, 22));
        box.setTrackDrawable(track);
        box.setThumbDrawable(new android.graphics.drawable.InsetDrawable(dot, Ui.dp(this, 3)));
        box.setChecked(Settings.of(this).getBoolean(pref, fallback));
        box.setOnCheckedChangeListener((view, on) -> {
            Ui.tick(view);
            Settings.of(this).edit().putBoolean(pref, on).apply();
            if (changed != null) changed.run();
        });
        Ui.add(parent, box, 8);
    }

    private void buildScreenPage(LinearLayout page) {
        LinearLayout how = Ui.card(this, page);
        Ui.title(how, "شلون تشتغل؟");
        Ui.text(how, "ضغطة على زر ع: تترجم كل الشاشة\n✋ ضغطة مطولة: ارسم مربع على الحوار ويتترجم تلقائياً\n"
                + "الإيقاف من هنا أو من الإشعار", 15, Color.WHITE);
        toggle(how, "كاشف المانغا الذكي (أدق وأبطأ)", "smart", false);
        Ui.button(how, "نزّل الكاشف (95MB)", false, () -> android.widget.Toast.makeText(
                this, Detector.download(getApplicationContext()), android.widget.Toast.LENGTH_LONG).show());
        toggle(how, "وضع السرعة (يتجاهل الخط الصغير جداً)", "fast", false);
        toggle(how, "وضع المانغا والكوميك", "manga", false);
        toggle(how, "رؤية Gemini للمانغا (يحتاج مفتاح)", "pagevision", true);
        toggle(how, "ترجمة تلقائية عند قلب الصفحة", "autopage", false);
        toggle(how, "ترجمة الصوت الحي (Gemini)", "audio", false, () -> {
            if (Settings.of(this).getBoolean("audio", false)
                    && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 77);
            }
        });
        toggle(how, "نطق الترجمة عند الضغط", "tts", false);
        toggle(how, "خطوط مزخرفة (Gemini)", "vision", false);
        Ui.button(how, "شغّل الزر العائم", true, this::startOverlay);
        Ui.button(how, "أوقف الزر العائم", false,
                () -> stopService(new Intent(this, OverlayService.class)));
    }

    private void slider(LinearLayout parent, String label, String pref, int min, int max, int fallback) {
        int value = Settings.of(this).getInt(pref, fallback);
        TextView title = Ui.text(parent, label + ": " + value, 14, Color.WHITE);
        SeekBar bar = new SeekBar(this);
        bar.setMax(max - min);
        bar.setProgress(value - min);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                title.setText(label + ": " + (progress + min));
                Settings.of(MainActivity.this).edit().putInt(pref, progress + min).apply();
            }

            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        Ui.add(parent, bar, 4);
    }

    private void buildDictionaryCard(LinearLayout page) {
        LinearLayout card = Ui.card(this, page);
        Ui.title(card, "قاموسي");
        Ui.text(card, "ثبّت ترجمة أي كلمة أو جملة، أو أبقِ اسم اللعبة كما هو. لها الأولوية على المترجم.",
                13, Ui.MUTED);
        EditText source = field(card, "النص الأصلي", "");
        EditText arabic = field(card, "ترجمتك", "");
        TextView note = Ui.text(card, "", 13, Ui.GOOD);
        Ui.button(card, "أضف للقاموس", true, () -> {
            String from = source.getText().toString().trim(), to = arabic.getText().toString().trim();
            if (from.isEmpty() || to.isEmpty()) {
                note.setText("املأ الحقلين.");
                return;
            }
            if (!Text.sameTokens(from, to)) {
                note.setText("لازم نفس الرموز مثل %s بالطرفين.");
                return;
            }
            Map<String, String> words = JobService.load(Settings.dictionary(this));
            words.put(from, to);
            JobService.save(Settings.dictionary(this), words);
            source.setText("");
            arabic.setText("");
            note.setText("انضافت ✓ (عدد الكلمات " + words.size() + ")");
        });
        Ui.button(card, "اعرض وامسح", false, this::showDictionary);
        Ui.button(card, "سجل ترجمات الشاشة", false, this::showLog);
    }

    private void showLog() {
        StringBuilder all = new StringBuilder();
        for (java.util.Map.Entry<String, String> e
                : JobService.load(new java.io.File(getFilesDir(), "overlay-memory.json")).entrySet()) {
            all.append(e.getKey()).append("\n← ").append(e.getValue()).append("\n\n");
        }
        TextView view = new TextView(this);
        view.setText(all.length() == 0 ? "السجل ينحفظ بعد ما توقف الزر العائم" : all.toString());
        view.setTextIsSelectable(true);
        view.setPadding(40, 30, 40, 30);
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(view);
        new android.app.AlertDialog.Builder(this).setTitle("سجل الترجمات").setView(scroll)
                .setPositiveButton("سدّ", null).show();
    }

    private void showDictionary() {
        Map<String, String> words = JobService.load(Settings.dictionary(this));
        String[] keys = words.keySet().toArray(new String[0]);
        String[] rows = new String[keys.length];
        for (int i = 0; i < keys.length; i++) rows[i] = keys[i] + "  ←  " + words.get(keys[i]);
        android.app.AlertDialog.Builder dialog = new android.app.AlertDialog.Builder(this)
                .setTitle(keys.length == 0 ? "القاموس فارغ" : "اضغط على كلمة لمسحها")
                .setNegativeButton("إغلاق", null);
        dialog.setItems(rows, (d, i) -> {
            words.remove(keys[i]);
            JobService.save(Settings.dictionary(this), words);
            showDictionary();
        });
        dialog.show();
    }

    private void clearMemory() {
        if (JobService.running) return;
        new android.app.AlertDialog.Builder(this)
                .setMessage("تمسح الترجمات المحفوظة والملف المعرّب ونسخة الأصلي؟ قاموسك يبقى.")
                .setPositiveButton("امسح", (d, w) -> {
                    File[] files = getFilesDir().listFiles();
                    if (files != null) {
                        for (File f : files) {
                            String n = f.getName();
                            if (n.startsWith("cache") || n.equals("last.json")
                                    || n.equals("arabized.apk") || n.equals("source")) {
                                Source.delete(f);
                            }
                        }
                    }
                    JobService.packageName = null;
                    message = "انمسحت الذاكرة.";
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void buildSettingsPage(LinearLayout page) {
        LinearLayout lang = Ui.card(this, page);
        Ui.title(lang, "لغة التطبيق أو اللعبة الأصلية");
        Ui.text(lang, "اتركها تلقائي: يعرف اللغة بنفسه، وإذا فيه لغتين (مثل صيني وإنكليزي) يترجم الاثنين.", 13, Ui.MUTED);
        Spinner language = new Spinner(this);
        language.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, Settings.NAMES));
        language.setSelection(Settings.of(this).getInt("language2", 0));
        language.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Settings.of(MainActivity.this).edit().putInt("language2", position).apply();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        Ui.add(lang, language, 8);

        LinearLayout ai = Ui.card(this, page);
        Ui.title(ai, "ترجمة أقوى (اختياري)");
        Ui.text(ai, "ترجمة الجهاز محدودة الجودة. مفتاح Gemini من aistudio.google.com يخليها أحسن بكثير.",
                13, Ui.MUTED);
        key = field(ai, "الصق المفتاح هنا", Settings.of(this).getString("key", ""));
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        model = field(ai, "اسم النموذج", Settings.of(this).getString("model", Settings.DEFAULT_MODEL));
        TextView check = Ui.text(ai, "", 14, Ui.GOOD);
        Ui.button(ai, "اختبر المفتاح", false, () -> testKey(check));

        buildDictionaryCard(page);

        LinearLayout look = Ui.card(this, page);
        Ui.title(look, "شكل الترجمة فوق الشاشة");
        slider(look, "حجم الخط", "textSize", 12, 30, 18);
        slider(look, "وضوح الخلفية %", "opacity", 40, 100, 90);

        LinearLayout onlineCard = Ui.card(this, page);
        Ui.title(onlineCard, "محرك الترجمة");
        toggle(onlineCard, "ترجمة Google أونلاين",
                "online", true);
        toggle(onlineCard, "نموذج ذكاء اصطناعي داخل التطبيق (أوفلاين)", "local", false);
        toggle(onlineCard, "نموذج أكبر وأدق (2.5GB، يحتاج رام عالي)", "big", false);
        TextView state = Ui.text(onlineCard, Llama.ready(this) ? "النموذج جاهز ✓" : "النموذج ينزل مرة وحدة", 13, Ui.GOOD);
        Ui.button(onlineCard, "نزّل النموذج", false, () -> {
            saveSettings();
            state.setText(Llama.download(getApplicationContext()));
        });
        Ui.text(onlineCard, "إذا ما أكو نت أو فشل نص، يكمل تلقائياً بترجمة الجهاز. مفتاح Gemini (إن وجد) له الأولوية.",
                13, Ui.MUTED);

        LinearLayout lookCard = Ui.card(this, page);
        Ui.title(lookCard, "المظهر");
        LinearLayout dots = new LinearLayout(this);
        dots.setGravity(Gravity.CENTER);
        dots.setBaselineAligned(false);
        dots.setPadding(0, 0, 0, Ui.dp(this, 8));
        int current = Settings.of(this).getInt("theme", 0);
        for (int i = 0; i < Ui.THEMES.length; i++) {
            int index = i;
            TextView dot = new TextView(this);
            dot.setText(i == current ? "✓" : "");
            dot.setTextColor(Color.WHITE);
            dot.setGravity(Gravity.CENTER);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TL_BR, Ui.THEMES[i]);
            g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            g.setStroke(Ui.dp(this, i == current ? 3 : 1), i == current ? Color.WHITE : 0x66FFFFFF);
            dot.setBackground(g);
            Ui.feel(dot);
            dot.setOnClickListener(v -> {
                Ui.tick(v);
                saveSettings();
                Settings.of(this).edit().putInt("theme", index).apply();
                recreate();
            });
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48));
            dp.setMargins(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8), 0);
            dots.addView(dot, dp);
        }
        Ui.add(lookCard, dots, 4);
        toggle(lookCard, "زجاج بالانكسار", "glassfx", true, () -> {
            Ui.load(this);
            Ui.invalidateGlass();
        });
        toggle(lookCard, "اهتزاز خفيف عند الضغط", "haptics", true, () -> Ui.load(this));

        LinearLayout about = Ui.card(this, page);
        Ui.title(about, "عن معرّب");
        String version = "?";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        Ui.text(about, "الإصدار " + version, 15, Color.WHITE);
        glassInfo = Ui.text(about, Ui.glassStatus(), 13, Ui.MUTED);
        diagInfo = Ui.text(about, "", 12, Ui.MUTED);
        diagInfo.setOnLongClickListener(v -> {
            ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(
                    android.content.ClipData.newPlainText("diag", diagInfo.getText()));
            Toast.makeText(this, "تم النسخ", Toast.LENGTH_SHORT).show();
            return true;
        });
        Ui.text(about, "كل إصدار جديد ينزل تلقائياً بقسم Releases على GitHub.", 13, Ui.MUTED);

        LinearLayout space = Ui.card(this, page);
        Ui.title(space, "المساحة");
        Ui.button(space, "امسح ذاكرة الترجمة والملفات", false, () -> {
            new java.io.File(getFilesDir(), "overlay-memory.json").delete();
            clearMemory();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        engine.setText(!Settings.of(this).getString("key", "").isEmpty() ? "✨ Gemini متصل"
                : Settings.of(this).getBoolean("local", false) ? "نموذج محلي"
                : Settings.of(this).getBoolean("online", true) ? "Google أونلاين" : "ترجمة الجهاز");
        background.setRunning(Ui.motion);
        crashBanner.setVisibility(CrashLog.last(this) == null ? View.GONE : View.VISIBLE);
        main.post(refresh);
        showHistory();
        String d = Settings.of(this).getString("diag", "");
        diagInfo.setText(d.isEmpty() ? "" : d + "\n(اضغط مطولاً للنسخ)");
        new Thread(() -> {
            UpdateCheck.Info info = UpdateCheck.available(this, false);
            runOnUiThread(() -> showUpdate(info));
        }).start();
    }

    private void showUpdate(UpdateCheck.Info info) {
        updateCard.removeAllViews();
        if (info == null || isFinishing()) {
            updateCard.setVisibility(View.GONE);
            return;
        }
        updateCard.setVisibility(View.VISIBLE);
        Ui.title(updateCard, "نزل تحديث جديد: " + info.tag);
        String notes = info.notes.trim();
        if (notes.length() > 600) notes = notes.substring(0, 600) + "…";
        if (!notes.isEmpty()) Ui.text(updateCard, "الجديد:\n" + notes, 13, 0xFFE6EEFF);
        final Button[] get = new Button[1];
        if (!info.apk.isEmpty()) {
            get[0] = Ui.button(updateCard, "⬇️ تحميل وتثبيت", true, () -> {
                get[0].setEnabled(false);
                new Thread(() -> {
                    try {
                        java.io.File f = UpdateCheck.download(this, info.apk,
                                pct -> runOnUiThread(() -> get[0].setText("⬇️ " + pct + "%")));
                        runOnUiThread(() -> {
                            try {
                                Installer.install(this, f);
                            } catch (Exception e) {
                                Toast.makeText(this, "فشل التثبيت: " + e.getMessage(), Toast.LENGTH_LONG).show();
                            }
                            get[0].setEnabled(true);
                            get[0].setText("⬇️ تحميل وتثبيت");
                        });
                    } catch (Exception e) {
                        runOnUiThread(() -> {
                            Toast.makeText(this, "فشل التحميل: " + e.getMessage(), Toast.LENGTH_LONG).show();
                            get[0].setEnabled(true);
                            get[0].setText("⬇️ تحميل وتثبيت");
                        });
                    }
                }).start();
            });
        }
        Ui.button(updateCard, "صفحة الإصدار", false, () -> startActivity(
                new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(info.page))));
        Ui.button(updateCard, "لاحقاً", false, () -> {
            Settings.of(this).edit().putString("update_skip", info.tag).apply();
            updateCard.setVisibility(View.GONE);
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        background.setRunning(false);
        main.removeCallbacks(refresh);
        saveSettings();
    }

    private void saveSettings() {
        Settings.of(this).edit()
                .putString("key", key.getText().toString().trim())
                .putString("model", model.getText().toString().trim())
                .apply();
    }

    private EditText field(LinearLayout parent, String hint, String value) {
        EditText view = new EditText(this);
        view.setHint(hint);
        view.setText(value);
        view.setSingleLine(true);
        Ui.add(parent, view, 6);
        return view;
    }

    private void rebuild() {
        if (JobService.savedSource(this) == null) {
            message = "اختر التطبيق من جديد.";
            return;
        }
        message = "";
        startForegroundService(new Intent(this, JobService.class).putExtra("rebuild", true));
    }

    private void backup() {
        File source = JobService.savedSource(this);
        if (source == null || JobService.running) {
            message = "ماكو أصل محفوظ بعد.";
            return;
        }
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/octet-stream")
                .putExtra(Intent.EXTRA_TITLE, source.isDirectory() ? "original.apks" : "original.apk"), BACKUP);
    }

    /** ملف APK وصل من مدير الملفات أو المشاركة، أو طلب من الإعدادات السريعة. */
    private void handleExternal(Intent intent) {
        if (ACTION_OVERLAY.equals(intent.getAction())) {
            startOverlay();
            return;
        }
        Uri uri = Intent.ACTION_VIEW.equals(intent.getAction()) ? intent.getData()
                : Intent.ACTION_SEND.equals(intent.getAction())
                ? intent.getParcelableExtra(Intent.EXTRA_STREAM) : null;
        if (uri == null || JobService.running) return;
        new android.app.AlertDialog.Builder(this)
                .setMessage("تعرّب هذا الملف؟")
                .setPositiveButton("عرّب", (d, w) -> startJob(uri, null))
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void testKey(TextView check) {
        saveSettings();
        String k = key.getText().toString().trim(), m = model.getText().toString().trim();
        check.setText("جاري الفحص…");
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
            main.post(() -> check.setText(result));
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
        if (!Installer.ACTION.equals(intent.getAction())) {
            handleExternal(intent);
            return;
        }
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
        } else if (request == BACKUP && data.getData() != null) {
            Uri uri = data.getData();
            new Thread(() -> {
                String outcome;
                try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    Source.export(JobService.savedSource(this), out);
                    outcome = "انحفظت نسخة الأصلي.";
                } catch (Exception e) {
                    outcome = "فشل الحفظ: " + e.getMessage();
                }
                String done = outcome;
                main.post(() -> message = done);
            }).start();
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
