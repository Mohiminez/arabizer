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
    private TextRecognizer recognizer;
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
    private final Map<String, String> memory = new LinkedHashMap<String, String>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > 200;
        }
    };
    private int session;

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
        recognizer = newRecognizer(Settings.language(this));
        engine = Settings.engine(this);
        addBubble();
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

    private static TextRecognizer newRecognizer(String language) {
        switch (language) {
            case "ja":
                return TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build());
            case "zh":
                return TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
            case "ko":
                return TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());
            default:
                return TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        }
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
        bubble.setBackground(Ui.glassGradient(this, 28));
        bubble.setElevation(Ui.dp(this, 8));
        bubble.setGravity(Gravity.CENTER);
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

    private void translate(Bitmap shot) {
        try {
            List<Rect> boxes = new ArrayList<>();
            List<String> texts = new ArrayList<>();
            for (TextBlock block : Tasks.await(recognizer.process(InputImage.fromBitmap(shot, 0)))
                    .getTextBlocks()) {
                String text = block.getText().replace('\n', ' ');
                if (block.getBoundingBox() != null && Text.worthTranslating(text)) {
                    boxes.add(block.getBoundingBox());
                    texts.add(text);
                }
            }
            if (texts.isEmpty()) {
                main.post(() -> {
                    finishCapture();
                    toast("ما لكيت نص على الشاشة");
                });
                return;
            }
            int step = engine instanceof GeminiEngine ? texts.size() : 4;
            int current = session;
            for (int from = 0; from < texts.size(); from += step) {
                int to = Math.min(from + step, texts.size());
                List<String> part = new ArrayList<>(texts.subList(from, to));
                List<String> arabic = engine.translate(part);
                List<Rect> places = new ArrayList<>(boxes.subList(from, to));
                main.post(() -> {
                    if (current == session) show(places, arabic);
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
        if (bubble != null) bubble.setText("ع");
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
                    String text = Tasks.await(recognizer.process(InputImage.fromBitmap(big, 0)))
                            .getText().replace('\n', ' ').trim();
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
            if (current == session && panel != null) panel.setText(value);
        });
    }

    private void finishCapture() {
        busy = false;
        if (bubble != null) bubble.setText("ع");
    }

    private void show(List<Rect> boxes, List<String> arabic) {
        if (destroyed) return;
        if (results == null) {
            results = new FrameLayout(this);
            results.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            results.setOnClickListener(v -> {
                session++;
                hideResults();
            });
            windows.addView(results, params(size.x, size.y));
        }
        for (int i = 0; i < boxes.size(); i++) {
            if (arabic.get(i) == null) continue;
            Rect box = boxes.get(i);
            TextView label = new TextView(this);
            label.setText(arabic.get(i));
            label.setTextColor(Color.WHITE);
            label.setBackground(Ui.round(this, 0xF2141A30, 6));
            label.setGravity(Gravity.CENTER);
            label.setTextDirection(View.TEXT_DIRECTION_RTL);
            label.setAutoSizeTextTypeUniformWithConfiguration(8,
                    Settings.of(this).getInt("textSize", 18) + 4, 1, TypedValue.COMPLEX_UNIT_SP);
            label.setAlpha(Settings.of(this).getInt("opacity", 90) / 100f);
            label.setOnClickListener(v -> {
                session++;
                hideResults();
            });
            label.setOnLongClickListener(v -> {
                getSystemService(ClipboardManager.class).setPrimaryClip(
                        ClipData.newPlainText("translation", label.getText()));
                toast("انتسخ");
                return true;
            });
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(
                    box.width() + 12, Math.max(box.height() + 8, 44), Gravity.TOP | Gravity.LEFT);
            p.leftMargin = box.left - 6;
            p.topMargin = box.top - 4;
            results.addView(label, p);
        }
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
        main.removeCallbacksAndMessages(null);
        hideResults();
        stopAuto();
        if (bubble != null) windows.removeView(bubble);
        if (display != null) display.release();
        if (reader != null) reader.close();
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
