package app.arabizer;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Bundle;
import android.widget.*;
import java.util.Map;

/** تصحيح ترجمة فقاعة: ينحفظ بقاموسي وله الأولوية بعدها. */
public class EditActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String source = getIntent().getStringExtra("source");
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(40, 30, 40, 30);
        TextView original = new TextView(this);
        original.setText(source);
        original.setTextIsSelectable(true);
        EditText arabic = new EditText(this);
        arabic.setText(getIntent().getStringExtra("arabic"));
        box.addView(original);
        box.addView(arabic);
        Button save = new Button(this);
        save.setText("احفظ الترجمة");
        save.setEnabled(source != null);
        save.setOnClickListener(v -> {
            try {
                Map<String, String> words = JobService.load(Settings.dictionary(this));
                words.put(source, arabic.getText().toString().trim());
                JobService.save(Settings.dictionary(this), words);
                Glossary.setUser(JobService.load(Settings.dictionary(this)));
                Toast.makeText(this, "انحفظت، ترجم الشاشة مرة ثانية", Toast.LENGTH_SHORT).show();
                finish();
            } catch (Exception e) {
                Toast.makeText(this, "ما انحفظت", Toast.LENGTH_SHORT).show();
            }
        });
        box.addView(save);
        Button copy = new Button(this);
        copy.setText("انسخ");
        copy.setOnClickListener(v -> getSystemService(ClipboardManager.class)
                .setPrimaryClip(ClipData.newPlainText("translation", arabic.getText())));
        box.addView(copy);
        setContentView(box);
    }
}
