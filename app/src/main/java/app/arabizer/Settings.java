package app.arabizer;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.mlkit.nl.translate.TranslateLanguage;

import java.io.File;

final class Settings {
    static final String[] NAMES = {"تلقائي", "إنكليزي", "ياباني", "صيني", "كوري", "تركي", "روسي"};
    static final String[] CODES = {"auto", TranslateLanguage.ENGLISH, TranslateLanguage.JAPANESE,
            TranslateLanguage.CHINESE, TranslateLanguage.KOREAN, TranslateLanguage.TURKISH,
            TranslateLanguage.RUSSIAN};
    static final String DEFAULT_MODEL = "gemini-3.8-flash";

    static SharedPreferences of(Context c) {
        return c.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    static String language(Context c) {
        return CODES[Math.min(CODES.length - 1, of(c).getInt("language2", 0))];
    }

    static File dictionary(Context c) {
        return new File(c.getFilesDir(), "dictionary.json");
    }

    /** Gemini إذا أكو مفتاح، وإلا Google أونلاين (إذا مفعّل)، وإلا المترجم الأوفلاين. */
    static Engine engine(Context c) {
        try (java.io.InputStream list = c.getAssets().open("sms.csv")) {
            Sms.load(list);
        } catch (java.io.IOException ignored) {
            // القائمة ما انضافت وقت البناء: نكمل بدونها
        }
        Glossary.setUser(JobService.load(dictionary(c)));
        String key = of(c).getString("key", "").trim();
        Engine offline = new MlKitEngine(language(c));
        if (key.isEmpty()) {
            if (of(c).getBoolean("local", false)) return new LocalEngine(c, offline);
            return of(c).getBoolean("online", true) ? new GoogleEngine(language(c), offline) : offline;
        }
        return new GeminiEngine(key, of(c).getString("model", DEFAULT_MODEL).trim(), offline);
    }
}
