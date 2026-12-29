package app.arabizer;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.widget.*;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** "ترجم بمعرّب" من أي تطبيق: نص محدد أو مشارك، أو صورة (صفحة مانغا، لقطة شاشة). */
public class ShareActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(40, 30, 40, 30);
        TextView result = new TextView(this);
        result.setText("جاري الترجمة…");
        result.setTextSize(18);
        result.setTextIsSelectable(true);
        result.setTextDirection(android.view.View.TEXT_DIRECTION_RTL);
        Button copy = new Button(this);
        copy.setText("انسخ");
        copy.setOnClickListener(v -> getSystemService(ClipboardManager.class)
                .setPrimaryClip(ClipData.newPlainText("translation", result.getText())));
        box.addView(result);
        box.addView(copy);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        setContentView(scroll);

        Intent in = getIntent();
        CharSequence text = in.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
        if (text == null) text = in.getCharSequenceExtra(Intent.EXTRA_TEXT);
        Uri image = in.getParcelableExtra(Intent.EXTRA_STREAM);
        String shared = text == null ? null : text.toString();
        output = result;
        if (in.getBooleanExtra("pick", false)) {
            if (state == null) {
                startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 1);
            }
        } else {
            run(shared, image);
        }
    }

    private TextView output;

    @Override
    protected void onActivityResult(int request, int code, Intent data) {
        if (data == null || data.getData() == null) finish();
        else run(null, data.getData());
    }

    private void run(String text, Uri image) {
        new Thread(() -> {
            String out = translate(text, image);
            runOnUiThread(() -> output.setText(out));
        }).start();
    }

    private String translate(String text, Uri image) {
        Engine engine = null;
        Ocr ocr = null;
        try {
            List<String> parts = new ArrayList<>();
            if (text != null) {
                for (String line : text.split("\n+")) {
                    if (!line.trim().isEmpty()) parts.add(line.trim());
                }
            } else if (image != null) {
                // نصغّر الصور الضخمة حتى ما تخلص الذاكرة
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                try (InputStream s = getContentResolver().openInputStream(image)) {
                    BitmapFactory.decodeStream(s, null, o);
                }
                o.inSampleSize = 1;
                while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > 4000) o.inSampleSize *= 2;
                o.inJustDecodeBounds = false;
                Bitmap page;
                try (InputStream s = getContentResolver().openInputStream(image)) {
                    page = BitmapFactory.decodeStream(s, null, o);
                }
                ocr = Ocr.create(Settings.language(this));
                ocr.setBoost(true);
                if (Settings.of(this).getBoolean("smart", false)) ocr.setFinder(p -> Detector.find(this, p));
                for (Ocr.Block b : ocr.read(page)) parts.add(b.text);
            }
            if (parts.isEmpty()) return "ما لگيت نص";
            engine = Settings.engine(this);
            return String.join("\n\n", engine.translate(parts));
        } catch (Exception e) {
            return "فشلت الترجمة: " + e.getMessage();
        } finally {
            if (engine != null) engine.close();
            if (ocr != null) ocr.close();
        }
    }
}
