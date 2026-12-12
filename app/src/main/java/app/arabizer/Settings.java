package app.arabizer;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.mlkit.nl.translate.TranslateLanguage;

import java.io.File;

final class Settings {
    static final String[] NAMES = {"إنكليزي", "ياباني", "صيني", "كوري", "تركي", "روسي"};
    static final String[] CODES = {TranslateLanguage.ENGLISH, TranslateLanguage.JAPANESE,
            TranslateLanguage.CHINESE, TranslateLanguage.KOREAN, TranslateLanguage.TURKISH,
            TranslateLanguage.RUSSIAN};
    static final String DEFAULT_MODEL = "gemini-3.8-flash";

    static SharedPreferences of(Context c) {
        return c.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    static String language(Context c) {
        return CODES[of(c).getInt("language", 0)];
    }

    /** Gemini إذا أكو مفتاح، وإلا المترجم الأوفلاين. */
    static File dictionary(Context c) {
        return new File(c.getFilesDir(), "dictionary.json");
    }

    static Engine engine(Context c) {
        Glossary.setUser(JobService.load(dictionary(c)));
        String key = of(c).getString("key", "").trim();
        Engine offline = new MlKitEngine(language(c));
        if (key.isEmpty()) return offline;
        return new GeminiEngine(key, of(c).getString("model", DEFAULT_MODEL).trim(), offline);
    }
}
