package app.arabizer;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.speech.tts.TextToSpeech;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text.TextBlock;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions;
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** زر عائم: ضغطة تترجم الشاشة، ضغطة مطولة تبدأ الترجمة التلقائية لمنطقة. الإيقاف من الإشعار. */
public class OverlayService extends Service {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private WindowManager windows;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private TextView bubble;
    private FrameLayout results;
    private Ocr recognizer;
    private Engine engine;
    private Point size;
    private boolean busy, destroyed;
    // الوضع التلقائي: منطقة محددة + لوحة ترجمة خارجها
    private Rect region;
    private View selector;
    private TextView panel;
    // تُستعمل من خيط العمل فقط
    private String candidate;
    private Bitmap candidateShot;
    private boolean shown;
    private volatile boolean listening;
    private android.media.AudioRecord recorder;
    private TextView subtitle, ear;
    private final java.util.concurrent.ExecutorService audioNet =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.concurrent.atomic.AtomicBoolean hearing =
            new java.util.concurrent.atomic.AtomicBoolean();

    /** ترجمة صوتية حية: نلتقط صوت اللعبة/الفيديو كل 6 ثواني ونرسله لـGemini. */
    private void toggleListening() {
        if (listening) {
            stopListening();
            return;
        }
        if (!(engine instanceof GeminiEngine)) {
            toast("الترجمة الصوتية تحتاج مفتاح Gemini من الإعدادات");
            return;
        }
        if (Build.VERSION.SDK_INT < 29) {
            toast("التقاط الصوت يحتاج أندرويد 10 أو أعلى");
            return;
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            toast("فعّل مفتاح الترجمة الصوتية من الإعدادات ووافق على صلاحية الصوت");
            return;
        }
        try {
            android.media.AudioPlaybackCaptureConfiguration config =
                    new android.media.AudioPlaybackCaptureConfiguration.Builder(projection)
                            .addMatchingUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .addMatchingUsage(android.media.AudioAttributes.USAGE_GAME)
                            .addMatchingUsage(android.media.AudioAttributes.USAGE_UNKNOWN)
                            .build();
            android.media.AudioFormat format = new android.media.AudioFormat.Builder()
                    .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(16000)
                    .setChannelMask(android.media.AudioFormat.CHANNEL_IN_MONO).build();
            recorder = new android.media.AudioRecord.Builder().setAudioFormat(format)
                    .setBufferSizeInBytes(16000 * 2 * 2)
                    .setAudioPlaybackCaptureConfig(config).build();
            recorder.startRecording();
        } catch (Exception e) {
            toast("ما قدرت ألتقط الصوت: " + e.getMessage());
            return;
        }
        ((GeminiEngine) engine).quick();
        listening = true;
        ear.setText("⏹");
        showSubtitle("🎧 أسمع…");
        android.media.AudioRecord rec = recorder;
        new Thread(() -> {
            short[] chunk = new short[16000 * 6];
            while (listening) {
                int filled = 0;
                while (listening && filled < chunk.length) {
                    int n = rec.read(chunk, filled, chunk.length - filled);
                    if (n <= 0) break;
                    filled += n;
                }
                if (!listening || filled < chunk.length / 2) continue;
                if (Audio.rms(chunk, filled) < 250) continue; // سكوت: ما نصرف طلب
                if (!hearing.compareAndSet(false, true)) continue; // الطلب السابق ما خلص
                byte[] wav = Audio.wav(chunk, filled, 16000);
                audioNet.execute(() -> {
                    try {
                        String text = ((GeminiEngine) engine).hearAudio(wav);
                        if (text != null && !text.isEmpty()) main.post(() -> showSubtitle(text));
                    } catch (Exception ignored) {
                        // نكمل بالمقطع الجاي
                    } finally {
                        hearing.set(false);
                    }
                });
            }
        }, "arabizer-audio").start();
    }

    private void stopListening() {
        listening = false;
        ear.setText("🎧");
        if (recorder != null) {
            try {
                recorder.stop();
            } catch (Exception ignored) {
                // توقف أصلاً
            }
            recorder.release();
            recorder = null;
        }
        if (subtitle != null) {
            windows.removeView(subtitle);
            subtitle = null;
        }
    }

    private void showSubtitle(String text) {
        if (destroyed) return;
        if (subtitle == null) {
            subtitle = new TextView(this);
            subtitle.setTextColor(Color.WHITE);
            subtitle.setBackground(Ui.glass(this, 16));
            subtitle.setTextSize(Settings.of(this).getInt("textSize", 18));
            subtitle.setPadding(28, 18, 28, 18);
            subtitle.setGravity(Gravity.CENTER);
            subtitle.setTextDirection(View.TEXT_DIRECTION_RTL);
            WindowManager.LayoutParams p = params(size.x, WindowManager.LayoutParams.WRAP_CONTENT);
            p.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            p.gravity = Gravity.BOTTOM | Gravity.LEFT;
            p.y = size.y / 12;
            windows.addView(subtitle, p);
        }
        subtitle.setText(text);
        if (Settings.of(this).getBoolean("tts", false) && !text.startsWith("🎧")) speak(text);
    }

    private void addEar() {
        int side = Ui.dp(this, 44);
        ear = new TextView(this);
        ear.setText("🎧");
        ear.setTextSize(20);
        ear.setTextColor(Color.WHITE);
        ear.setGravity(Gravity.CENTER);
        ear.setBackground(Ui.glassGradient(this, 22));
        ear.setElevation(Ui.dp(this, 6));
        ear.setOnClickListener(v -> toggleListening());
        WindowManager.LayoutParams p = params(side, side);
        p.y = size.y / 3 + Ui.dp(this, 70);
        windows.addView(ear, p);
    }

    // ===== قراءة المانغا التلقائية: تقلّب الصفحة وهو يترجم لحاله =====
    private boolean autopage;
    private int[] pageSig, lastSig;
    private int stable;
    private final List<int[]> shownRects = new ArrayList<>();
    private final Runnable pageRun = new Runnable() {
        @Override
        public void run() {
            if (!autopage || destroyed) return;
            pageStep();
            main.postDelayed(this, 900);
        }
    };

    private void startPage() {
        autopage = true;
        pageSig = null;
        lastSig = null;
        stable = 0;
        shownRects.clear();
        bubble.setText("■");
        toast("قراءة تلقائية: قلّب الصفحة وأنا أترجم");
        main.post(pageRun);
    }

    private void stopPage() {
        autopage = false;
        main.removeCallbacks(pageRun);
        session++;
        hideResults();
        shownRects.clear();
        bubble.setText("ع");
    }

    private void pageStep() {
        if (busy) return;
        Bitmap shot = grabAny();
        if (shot == null) return;
        int w = shot.getWidth(), h = shot.getHeight();
        int[] sig = Manga.signature((x, y) -> shot.getPixel(x, y), w, h, 24, 40);
        if (pageSig != null) {
            boolean[] ignore = Manga.covered(w, h, 24, 40, shownRects); // فيها ترجمتنا
            if (Manga.changed(sig, pageSig, ignore, 28, 0.25)) { // انقلبت الصفحة
                hideResults();
                shownRects.clear();
                pageSig = null;
                lastSig = sig;
                stable = 0;
            }
            return;
        }
        if (lastSig != null && !Manga.changed(sig, lastSig, null, 10, 0.03)) stable++;
        else stable = 0;
        lastSig = sig;
        if (stable >= 1) { // الصفحة استقرت: نترجمها
            busy = true;
            pageSig = sig;
            bubble.setText("…");
            worker.execute(() -> translate(shot));
        }
    }

    private TextToSpeech tts;
    private boolean ttsReady;

    private void speak(String text) {
        if (tts == null) {
            tts = new TextToSpeech(this, status -> {
                ttsReady = status == TextToSpeech.SUCCESS
                        && tts.setLanguage(new java.util.Locale("ar")) >= TextToSpeech.LANG_AVAILABLE;
                if (!ttsReady) main.post(() -> toast("صوت العربي غير متوفر بالجهاز"));
                else tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "arabizer");
            });
        } else if (ttsReady) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "arabizer");
        }
    }

    /**
     * وضع المانغا: لكل نص نكتشف فقاعته البيضاء، وكل نصوص الفقاعة الواحدة تنضم (الأعمدة العمودية
     * من اليمين لليسار) وتنترجم جملة وحدة، والترجمة تملأ الفقاعة كلها.
     */
    private void mangaPass(Bitmap shot, List<Rect> boxes, List<String> texts, List<Integer> colors) {
        // نشيل الفورِغانا (حروف صغيرة بجانب الكانجي) قبل أي شي
        int[][] raw = new int[boxes.size()][];
        for (int i = 0; i < raw.length; i++) {
            Rect b = boxes.get(i);
            raw[i] = new int[]{b.left, b.top, b.right, b.bottom};
        }
        boolean[] keep = Manga.keepMask(raw);
        for (int i = keep.length - 1; i >= 0; i--) {
            if (keep[i]) continue;
            boxes.remove(i);
            texts.remove(i);
            colors.remove(i);
        }
        int n = boxes.size();
        if (n == 0) return;
        int[][] bubbles = new int[n][];
        for (int i = 0; i < n; i++) {
            Rect b = boxes.get(i);
            int bg = colors.get(i);
            boolean light = Cover.textOn(bg) == 0xFF111111;
            bubbles[i] = light ? Bubble.expand((x, y) -> shot.getPixel(x, y), shot.getWidth(),
                    shot.getHeight(), new int[]{b.left, b.top, b.right, b.bottom}, bg, 160)
                    : new int[]{b.left, b.top, b.right, b.bottom};
        }
        int[] group = Bubble.groups(bubbles);
        List<Rect> newBoxes = new ArrayList<>();
        List<String> newTexts = new ArrayList<>();
        List<Integer> newColors = new ArrayList<>();
        boolean[] done = new boolean[n];
        for (int i = 0; i < n; i++) {
            if (done[i]) continue;
            List<Integer> members = new ArrayList<>();
            for (int j = i; j < n; j++) if (!done[j] && group[j] == group[i]) members.add(j);
            for (int j : members) done[j] = true;
            members.sort((p, q) -> {
                Rect a = boxes.get(p), c = boxes.get(q);
                boolean vertical = a.height() > a.width() * 1.3 && c.height() > c.width() * 1.3;
                return vertical ? c.right - a.right : (a.top != c.top ? a.top - c.top : a.left - c.left);
            });
            StringBuilder text = new StringBuilder();
            Rect union = null;
            for (int j : members) {
                String piece = texts.get(j);
                if (text.length() > 0 && "en".equals(Detect.language(piece))) text.append(' ');
                text.append(piece);
                int[] bb = bubbles[j];
                Rect r = new Rect(bb[0], bb[1], bb[2], bb[3]);
                if (union == null) union = r;
                else union.union(r);
            }
            newBoxes.add(union);
            newTexts.add(text.toString());
            newColors.add(colors.get(members.get(0)));
        }
        // ترتيب القراءة (يمين لليسار) حتى يترجم Gemini الفقاعات كحوار متصل
        int[][] merged = new int[newBoxes.size()][];
        for (int i = 0; i < merged.length; i++) {
            Rect b = newBoxes.get(i);
            merged[i] = new int[]{b.left, b.top, b.right, b.bottom};
        }
        boxes.clear();
        texts.clear();
        colors.clear();
        for (int i : Manga.readingOrder(merged, shot.getHeight())) {
            boxes.add(newBoxes.get(i));
            texts.add(newTexts.get(i));
            colors.add(newColors.get(i));
        }
    }

    /** لون الخلفية حول المربع (حلقة خارجه بـ3 بكسل). */
    private static int sampleBackground(Bitmap shot, Rect box) {
        int w = shot.getWidth(), h = shot.getHeight();
        int l = Math.max(0, box.left - 3), t = Math.max(0, box.top - 3);
        int r = Math.min(w - 1, box.right + 3), b = Math.min(h - 1, box.bottom + 3);
        List<Integer> px = new ArrayList<>();
        for (int x = l; x <= r; x += 4) {
            px.add(shot.getPixel(x, t));
            px.add(shot.getPixel(x, b));
        }
        for (int y = t; y <= b; y += 4) {
            px.add(shot.getPixel(l, y));
            px.add(shot.getPixel(r, y));
        }
        int[] a = new int[px.size()];
        for (int i = 0; i < a.length; i++) a[i] = px.get(i);
        return Cover.background(a);
    }

    private final Map<String, String> memory = new LinkedHashMap<String, String>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > 2000;
        }
    };
    private int session;
    private boolean memoryLoaded;

    private java.io.File overlayCache() {
        return new java.io.File(getFilesDir(), "overlay-memory.json");
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (region == null || destroyed) return;
            if (!busy) readRegion();
            main.postDelayed(this, 900);
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Ui.load(this);
        CrashLog.install(this);
        if (intent == null || "stop".equals(intent.getAction()) || projection != null) {
            if (intent == null || "stop".equals(intent.getAction())) stopSelf();
            return START_NOT_STICKY;
        }
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(
                new NotificationChannel("overlay", "فوق الشاشة", NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, OverlayService.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, "overlay")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle("الترجمة فوق الشاشة شغّالة")
                .setContentText("اضغط هنا للإيقاف")
                .setContentIntent(stop)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(2, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(2, notification);
        }

        windows = getSystemService(WindowManager.class);
        projection = getSystemService(MediaProjectionManager.class).getMediaProjection(
                intent.getIntExtra("code", Activity.RESULT_CANCELED), intent.getParcelableExtra("data"));
        projection.registerCallback(new MediaProjection.Callback() {
            @Override
            public void onStop() {
                stopSelf();
            }
        }, main);
        size = screenSize();
        reader = newReader();
        display = projection.createVirtualDisplay("arabizer", size.x, size.y,
                getResources().getConfiguration().densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, main);
        recognizer = Ocr.create(Settings.language(this));
        engine = Settings.engine(this);
        addBubble();
        if (Settings.of(this).getBoolean("audio", false)) addEar();
        // تنزيل اللغة وتسخين المترجم قبل أول ضغطة
        if (!(engine instanceof GeminiEngine)) {
            toast("دا أجهز المترجم…");
            worker.execute(() -> {
                try {
                    engine.translate(Collections.singletonList("Ready"));
                    main.post(() -> toast("المترجم جاهز"));
                } catch (Exception e) {
                    main.post(() -> toast("ما تنزلت اللغة، تأكد من النت"));
                    return;
                }
            });
        }
        return START_NOT_STICKY;
    }

    private Point screenSize() {
        if (Build.VERSION.SDK_INT >= 30) {
            Rect bounds = windows.getMaximumWindowMetrics().getBounds();
            return new Point(bounds.width(), bounds.height());
        }
        DisplayMetrics metrics = new DisplayMetrics();
        windows.getDefaultDisplay().getRealMetrics(metrics);
        return new Point(metrics.widthPixels, metrics.heightPixels);
    }

    private ImageReader newReader() {
        return ImageReader.newInstance(size.x, size.y, PixelFormat.RGBA_8888, 2);
    }

    @Override
    public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (display == null) return;
        Point now = screenSize();
        if (now.equals(size)) return;
        size = now;
        hideResults();
        stopAuto();
        ImageReader old = reader;
        reader = newReader();
        display.resize(size.x, size.y, configuration.densityDpi);
        display.setSurface(reader.getSurface());
        old.close();
    }

    private WindowManager.LayoutParams params(int width, int height) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(width, height,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        if (Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        return p;
    }

    private void addBubble() {
        int side = (int) (56 * getResources().getDisplayMetrics().density);
        bubble = new TextView(this);
        bubble.setText("ع");
        bubble.setTextSize(24);
        bubble.setTextColor(Color.WHITE);
        android.graphics.drawable.GradientDrawable round = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{0xF26D5DF6, 0xF21E1B4B});
        round.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        round.setStroke(Ui.dp(this, 2), 0xCCFFFFFF);
        bubble.setBackground(round);
        bubble.setTypeface(getResources().getFont(R.font.lalezar));
        bubble.setIncludeFontPadding(false);
        bubble.setElevation(Ui.dp(this, 8));
        bubble.setGravity(Gravity.CENTER);
        Fx.attach(bubble);
        WindowManager.LayoutParams p = params(side, side);
        p.y = size.y / 3;
        int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        bubble.setOnTouchListener(new View.OnTouchListener() {
            float x, y;
            int startX, startY;
            boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        x = e.getRawX();
                        y = e.getRawY();
                        startX = p.x;
                        startY = p.y;
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = (int) (e.getRawX() - x), dy = (int) (e.getRawY() - y);
                        if (Math.abs(dx) > slop || Math.abs(dy) > slop) moved = true;
                        if (moved) {
                            p.x = startX + dx;
                            p.y = startY + dy;
                            windows.updateViewLayout(bubble, p);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) {
                            if (region != null || selector != null) stopAuto();
                            else if (autopage) stopPage();
                            else if (e.getEventTime() - e.getDownTime() <= 600
                                    && Settings.of(OverlayService.this).getBoolean("autopage", false)) startPage();
                            else if (e.getEventTime() - e.getDownTime() > 600) selectRegion();
                            else capture();
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
        windows.addView(bubble, p);
    }

    private void capture() {
        if (busy) return;
        busy = true;
        hideResults();
        Image stale = reader.acquireLatestImage();
        if (stale != null) stale.close();
        // إخفاء الزر يولّد إطار جديد للشاشة
        bubble.setVisibility(View.INVISIBLE);
        main.postDelayed(() -> {
            if (destroyed) return;
            Bitmap shot = grab();
            bubble.setVisibility(View.VISIBLE);
            if (shot == null) {
                busy = false;
                toast("ما التقطت الشاشة، جرّب مرة ثانية");
                return;
            }
            bubble.setText("…");
            worker.execute(() -> translate(shot));
        }, 350);
    }

    private Bitmap lastFrame;

    /** آخر إطار معروف (الشاشة الثابتة ما تولّد إطار جديد، فنرجع القديم بدل null). */
    private Bitmap grabAny() {
        Bitmap fresh = grab();
        if (fresh != null) lastFrame = fresh;
        return lastFrame;
    }

    private Bitmap grab() {
        try (Image image = reader.acquireLatestImage()) {
            if (image == null) return null;
            Image.Plane plane = image.getPlanes()[0];
            ByteBuffer buffer = plane.getBuffer();
            int rowWidth = plane.getRowStride() / plane.getPixelStride();
            Bitmap padded = Bitmap.createBitmap(rowWidth, image.getHeight(), Bitmap.Config.ARGB_8888);
            padded.copyPixelsFromBuffer(buffer);
            return Bitmap.createBitmap(padded, 0, 0, image.getWidth(), image.getHeight());
        }
    }

    private String pageContext = "";

    /** صفحة مانغا كاملة عبر رؤية Gemini. true إذا نجحت وعرضت النتيجة. */
    private boolean visionPage(Bitmap shot, int current) {
        try {
            GeminiEngine gemini = (GeminiEngine) engine;
            float k = Math.min(1f, 1600f / Math.max(shot.getWidth(), shot.getHeight()));
            Bitmap small = k < 1f ? Bitmap.createScaledBitmap(shot, Math.round(shot.getWidth() * k),
                    Math.round(shot.getHeight() * k), true) : shot;
            java.io.ByteArrayOutputStream jpeg = new java.io.ByteArrayOutputStream();
            small.compress(Bitmap.CompressFormat.JPEG, 88, jpeg);
            List<int[]> raw = new ArrayList<>();
            long t0 = System.currentTimeMillis();
            List<String> ar = gemini.mangaPage(jpeg.toByteArray(), pageContext, raw);
            if (ar == null || ar.isEmpty()) return false;
            List<Rect> boxes = new ArrayList<>();
            List<String> texts = new ArrayList<>();
            List<Integer> colors = new ArrayList<>();
            for (int i = 0; i < ar.size(); i++) {
                int[] b = raw.get(i);
                int[] px = Manga.denormalize(b[0], b[1], b[2], b[3], shot.getWidth(), shot.getHeight());
                if (px == null) continue;
                Rect r = new Rect(px[0], px[1], px[2], px[3]);
                int bg = sampleBackground(shot, r);
                if (Cover.textOn(bg) == 0xFF111111) { // فقاعة فاتحة: نغطي كلها
                    int[] e = Bubble.expand((x, y) -> shot.getPixel(x, y), shot.getWidth(), shot.getHeight(),
                            px, bg, 160);
                    r = new Rect(e[0], e[1], e[2], e[3]);
                }
                boxes.add(r);
                texts.add(ar.get(i));
                colors.add(bg);
            }
            if (boxes.isEmpty()) return false;
            StringBuilder ctx = new StringBuilder();
            for (String t : texts) ctx.append(t).append(" | ");
            pageContext = ctx.length() > 700 ? ctx.substring(0, 700) : ctx.toString();
            Settings.of(this).edit().putString("diag", "آخر قراءة (رؤية Gemini): " + shot.getWidth() + "×"
                    + shot.getHeight() + " | " + boxes.size() + " فقاعة بـ" + (System.currentTimeMillis() - t0)
                    + "ms").apply();
            main.post(() -> {
                if (current == session) show(boxes, texts, colors);
                finishCapture();
            });
            return true;
        } catch (Exception e) {
            return false; // نرجع للقراءة العادية
        }
    }

    private void translate(Bitmap shot) {
        try {
            if (engine instanceof GeminiEngine && Settings.of(this).getBoolean("manga", false)
                    && Settings.of(this).getBoolean("pagevision", true) && visionPage(shot, session)) return;
            List<Rect> boxes = new ArrayList<>();
            List<String> texts = new ArrayList<>();
            List<Integer> colors = new ArrayList<>();
            recognizer.setFast(Settings.of(this).getBoolean("fast", false));
            recognizer.setFinder(Settings.of(this).getBoolean("smart", false)
                    ? page -> Detector.find(this, page) : null);
            recognizer.setBoost(Settings.of(this).getBoolean("manga", false)
                    || Settings.of(this).getBoolean("autopage", false));
            long t0 = System.currentTimeMillis();
            List<Ocr.Block> found = recognizer.read(shot);
            long ocrMs = System.currentTimeMillis() - t0;
            int kept0 = 0;
            for (Ocr.Block block : found) {
                if (Text.worthTranslating(block.text)) kept0++;
            }
            final int foundN = found.size(), keptN = kept0;
            for (Ocr.Block block : found) {
                if (Text.worthTranslating(block.text)) {
                    boxes.add(block.box);
                    texts.add(block.text);
                    colors.add(sampleBackground(shot, block.box));
                }
            }
            boolean manga = Settings.of(this).getBoolean("manga", false);
            if (engine instanceof GeminiEngine) ((GeminiEngine) engine).manga(manga);
            if (manga) mangaPass(shot, boxes, texts, colors);
            Settings.of(this).edit().putString("diag", "آخر قراءة: " + shot.getWidth() + "×" + shot.getHeight()
                    + " | OCR " + foundN + " مربع بـ" + ocrMs + "ms | للترجمة " + keptN
                    + " | بعد دمج الفقاعات " + texts.size()).apply();
            if (texts.isEmpty()) {
                main.post(() -> {
                    finishCapture();
                    toast("ما لكيت نص على الشاشة");
                });
                return;
            }
            if (!memoryLoaded) { // ترجمات الجلسات السابقة تطلع فوراً
                memoryLoaded = true;
                memory.putAll(JobService.load(overlayCache()));
            }
            int step = engine instanceof GeminiEngine ? texts.size() : 8; // 8 = عدد خيوط Google
            int current = session;
            for (int from = 0; from < texts.size(); from += step) {
                int to = Math.min(from + step, texts.size());
                List<String> part = new ArrayList<>(texts.subList(from, to));
                // اللي ترجمناه قبل ما نترجمه مرة ثانية
                List<String> arabic = new ArrayList<>(Collections.nCopies(part.size(), (String) null));
                List<String> missing = new ArrayList<>();
                for (int i = 0; i < part.size(); i++) {
                    String known = Glossary.user(part.get(i));
                    if (known == null) known = memory.get(part.get(i));
                    if (known != null) arabic.set(i, known);
                    else missing.add(part.get(i));
                }
                if (!missing.isEmpty()) {
                    List<String> done = engine.translate(missing);
                    int k = 0;
                    for (int i = 0; i < part.size(); i++) {
                        if (arabic.get(i) != null) continue;
                        String value = done.get(k++);
                        arabic.set(i, value);
                        if (value != null) memory.put(part.get(i), value);
                    }
                }
                List<Rect> places = new ArrayList<>(boxes.subList(from, to));
                List<Integer> tints = new ArrayList<>(colors.subList(from, to));
                main.post(() -> {
                    if (current == session) show(places, arabic, tints);
                });
            }
            main.post(this::finishCapture);
        } catch (Exception e) {
            main.post(() -> {
                toast(friendly(e));
                finishCapture();
            });
        }
    }

    private static String friendly(Exception e) {
        String message = String.valueOf(e.getMessage());
        return message.contains("optional module")
                ? "قارئ هذه اللغة دا ينزل من Google Play، جرّب بعد دقيقة" : "خطأ: " + message;
    }

    private void selectRegion() {
        if (busy) return;
        hideResults();
        Paint paint = new Paint();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(6);
        paint.setColor(Color.YELLOW);
        selector = new View(this) {
            float x0, y0, x1, y1;

            @Override
            protected void onDraw(Canvas canvas) {
                canvas.drawRect(Math.min(x0, x1), Math.min(y0, y1),
                        Math.max(x0, x1), Math.max(y0, y1), paint);
            }

            @Override
            public boolean onTouchEvent(MotionEvent e) {
                x1 = e.getX();
                y1 = e.getY();
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    x0 = x1;
                    y0 = y1;
                }
                invalidate();
                if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                    Rect chosen = new Rect((int) Math.min(x0, x1), (int) Math.min(y0, y1),
                            (int) Math.max(x0, x1), (int) Math.max(y0, y1));
                    if (chosen.width() > 80 && chosen.height() > 40) startAuto(chosen);
                    else stopAuto();
                }
                return true;
            }
        };
        selector.setBackgroundColor(0x55000000);
        windows.addView(selector, params(size.x, size.y));
        toast("ارسم مربع حول منطقة الحوار");
    }

    private void startAuto(Rect chosen) {
        removeSelector();
        region = chosen;
        worker.execute(() -> {
            candidate = null;
            candidateShot = null;
            shown = false;
        });
        if (engine instanceof GeminiEngine) ((GeminiEngine) engine).quick();
        panel = new TextView(this);
        panel.setTextColor(Color.WHITE);
        panel.setBackground(Ui.glass(this, 16));
        panel.setTextSize(Settings.of(this).getInt("textSize", 18));
        panel.setPadding(24, 16, 24, 16);
        panel.setTextDirection(View.TEXT_DIRECTION_RTL);
        panel.setText("بانتظار النص…");
        // اللوحة بالجهة المقابلة للمنطقة، واللمس يمر خلالها للعبة
        WindowManager.LayoutParams p = params(size.x, WindowManager.LayoutParams.WRAP_CONTENT);
        p.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        p.alpha = Math.min(0.8f, Settings.of(this).getInt("opacity", 90) / 100f);
        p.gravity = (chosen.centerY() > size.y / 2 ? Gravity.TOP : Gravity.BOTTOM) | Gravity.LEFT;
        windows.addView(panel, p);
        bubble.setText("■");
        main.post(tick);
    }

    private void removeSelector() {
        if (selector != null) {
            windows.removeView(selector);
            selector = null;
        }
    }

    private void stopAuto() {
        session++;
        main.removeCallbacks(tick);
        removeSelector();
        if (panel != null) {
            windows.removeView(panel);
            panel = null;
        }
        region = null;
        if (bubble != null) bubble.setText(autopage ? "■" : "ع");
    }

    /**
     * الألعاب تكتب الحوار حرف حرف، فنترجم فقط لما يثبت النص
     * (نفس القراءة مرتين، أو الشاشة ما تغيرت).
     */
    private void readRegion() {
        Bitmap shot = grab(); // null يعني الشاشة ما تغيرت
        Bitmap crop = null;
        if (shot != null) {
            Rect r = new Rect(region);
            if (!r.intersect(0, 0, shot.getWidth(), shot.getHeight())) return;
            crop = Bitmap.createBitmap(shot, r.left, r.top, r.width(), r.height());
        }
        boolean vision = engine instanceof GeminiEngine
                && Settings.of(this).getBoolean("vision", false);
        Bitmap frame = crop;
        int current = session;
        busy = true;
        worker.execute(() -> {
            try {
                if (frame != null) {
                    // تكبير الخطوط الصغيرة يحسّن القراءة
                    Bitmap big = frame.getHeight() < 400 ? Bitmap.createScaledBitmap(
                            frame, frame.getWidth() * 2, frame.getHeight() * 2, true) : frame;
                    String text = recognizer.readText(big);
                    boolean same = candidate != null && (text.isEmpty()
                            ? frame.sameAs(candidateShot) : text.equals(candidate));
                    if (!same) {
                        candidate = text;
                        candidateShot = frame;
                        shown = false;
                        return;
                    }
                }
                if (shown || candidate == null) return;
                shown = true;
                String arabic = translateStable(vision);
                if (arabic != null && !arabic.isEmpty()) post(current, arabic);
            } catch (Exception e) {
                post(current, friendly(e));
            } finally {
                main.post(() -> busy = false);
            }
        });
    }

    private String translateStable(boolean vision) throws Exception {
        String known = candidate.isEmpty() ? null : memory.get(candidate);
        if (known != null) return known;
        String arabic = null;
        if (vision) {
            ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
            candidateShot.compress(Bitmap.CompressFormat.JPEG, 90, jpeg);
            arabic = ((GeminiEngine) engine).readImage(jpeg.toByteArray());
        }
        if (arabic == null && Text.worthTranslating(candidate)) {
            arabic = engine.translate(Collections.singletonList(candidate)).get(0);
        }
        if (arabic != null && !candidate.isEmpty()) memory.put(candidate, arabic);
        return arabic;
    }

    private void post(int current, String value) {
        main.post(() -> {
            if (current == session && panel != null) {
                panel.setText(value);
                if (Settings.of(this).getBoolean("tts", false)) speak(value);
            }
        });
    }

    private void finishCapture() {
        busy = false;
        if (bubble != null) bubble.setText("ع");
    }

    private void show(List<Rect> boxes, List<String> arabic, List<Integer> tints) {
        if (destroyed) return;
        if (results == null) {
            results = new FrameLayout(this);
            results.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            results.setOnClickListener(v -> {
                session++;
                hideResults();
            });
            WindowManager.LayoutParams rp = params(size.x, size.y);
            if (autopage) rp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE; // اللمس يمر لقارئ المانغا
            windows.addView(results, rp);
        }
        for (int i = 0; i < boxes.size(); i++) {
            if (arabic.get(i) == null) continue;
            Rect box = boxes.get(i);
            TextView label = new TextView(this);
            label.setText(arabic.get(i));
            int tint = tints.get(i);
            label.setTextColor(Cover.textOn(tint));
            label.setBackground(Ui.round(this, tint, 6));
            label.setGravity(Gravity.CENTER);
            label.setTextDirection(View.TEXT_DIRECTION_RTL);
            label.setAutoSizeTextTypeUniformWithConfiguration(8,
                    Settings.of(this).getInt("textSize", 18) + (Settings.of(this).getBoolean("manga", false) ? 10 : 4), 1, TypedValue.COMPLEX_UNIT_SP);
            label.setAlpha(Settings.of(this).getInt("opacity", 90) / 100f);
            if (Settings.of(this).getBoolean("manga", false)) {
                try {
                    label.setTypeface(getResources().getFont(R.font.lalezar));
                } catch (Exception ignored) {
                    // نبقى على الخط الافتراضي
                }
            }
            label.setOnClickListener(v -> {
                if (Settings.of(this).getBoolean("tts", false)) {
                    speak(label.getText().toString()); // الضغط يقرأ، والضغط على الخلفية يخفي
                    return;
                }
                session++;
                hideResults();
            });
            label.setOnLongClickListener(v -> {
                editBubble(label.getText().toString());
                return true;
            });
            // المربع الصغير نكبّره حول مركزه حتى يبقى العربي مقروء
            int w = Math.max(box.width() + 12, Ui.dp(this, 64));
            int h = Math.max(box.height() + 8, Ui.dp(this, 30));
            label.setPadding(6, 2, 6, 2);
            label.setIncludeFontPadding(false);
            if (Settings.of(this).getBoolean("manga", false)) {
                // شكل فقاعة مدور ومعتم يغطي النص الأصلي نظيف
                android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
                shape.setColor(tint | 0xFF000000);
                shape.setCornerRadius(Math.min(w, h) * 0.4f);
                label.setBackground(shape);
                label.setAlpha(1f);
                label.setPadding(w / 14, h / 16, w / 14, h / 16);
                label.setLineSpacing(0, 0.92f);
            } else {
                label.setBackground(Ui.round(this, tint, 10));
                label.setElevation(Ui.dp(this, 3));
            }
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(
                    w, h, Gravity.TOP | Gravity.LEFT);
            p.leftMargin = Math.max(0, box.centerX() - w / 2);
            p.topMargin = Math.max(0, box.centerY() - h / 2);
            results.addView(label, p);
            if (autopage) shownRects.add(new int[]{box.left, box.top, box.right, box.bottom});
        }
    }

    private void editBubble(String arabic) {
        String source = null;
        try {
            for (Map.Entry<String, String> e : memory.entrySet()) {
                if (arabic.equals(e.getValue())) source = e.getKey();
            }
        } catch (java.util.ConcurrentModificationException ignored) {
            // الترجمة بعدها شغالة
        }
        session++;
        hideResults();
        startActivity(new android.content.Intent(this, EditActivity.class)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("source", source).putExtra("arabic", arabic));
    }

    private void hideResults() {
        if (results != null) {
            windows.removeView(results);
            results = null;
        }
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onDestroy() {
        destroyed = true;
        if (memoryLoaded) {
            try {
                JobService.save(overlayCache(), new LinkedHashMap<>(memory));
            } catch (Exception ignored) {
                // الذاكرة إضافة، ضياعها ما يضر
            }
        }
        main.removeCallbacksAndMessages(null);
        hideResults();
        stopAuto();
        if (bubble != null) windows.removeView(bubble);
        if (display != null) display.release();
        if (reader != null) reader.close();
        autopage = false;
        listening = false;
        if (recorder != null) recorder.release();
        if (ear != null) windows.removeView(ear);
        if (subtitle != null) windows.removeView(subtitle);
        audioNet.shutdownNow();
        if (tts != null) tts.shutdown();
        if (projection != null) projection.stop();
        // نسكّر المحركات بعد ما تخلص أي ترجمة جارية
        worker.execute(() -> {
            if (recognizer != null) recognizer.close();
            if (engine != null) engine.close();
        });
        worker.shutdown();
        super.onDestroy();
    }
}
