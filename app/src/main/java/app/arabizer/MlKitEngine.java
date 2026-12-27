package app.arabizer;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * ترجمة على الجهاز، تشتغل أوفلاين بعد تنزيل اللغة.
 * source = "auto": يحدد لغة كل نص بنفسه ويحمّل نموذج اللغة عند أول حاجة.
 */
final class MlKitEngine implements Engine {
    private final String fixed;
    private final Map<String, Translator> translators = new HashMap<>();
    private final Set<String> ready = new HashSet<>();
    private final ExecutorService pool = Executors.newFixedThreadPool(
            Math.max(2, Math.min(6, Runtime.getRuntime().availableProcessors())));

    MlKitEngine(String source) {
        this.fixed = "auto".equals(source) ? null : source;
    }

    private synchronized Translator translator(String language) throws Exception {
        Translator t = translators.get(language);
        if (t == null) {
            t = Translation.getClient(new TranslatorOptions.Builder()
                    .setSourceLanguage(language)
                    .setTargetLanguage(TranslateLanguage.ARABIC)
                    .build());
            translators.put(language, t);
        }
        if (ready.add(language)) {
            try {
                Tasks.await(t.downloadModelIfNeeded(new DownloadConditions.Builder().build()));
            } catch (Exception e) {
                ready.remove(language);
                throw e;
            }
        }
        return t;
    }

    @Override
    public List<String> translate(List<String> texts) throws Exception {
        // نحمّل نماذج اللغات المطلوبة أول شي حتى ما تتزاحم الخيوط عليها
        Set<String> needed = new HashSet<>();
        for (String text : texts) needed.add(languageOf(text));
        for (String language : needed) translator(language);
        List<Callable<String>> jobs = new ArrayList<>();
        for (String text : texts) {
            jobs.add(() -> {
                String own = Glossary.user(text);
                if (own != null) return own;
                String language = languageOf(text);
                try {
                    Translator t = translator(language);
                    return Text.offline("en".equals(language) ? Slang.expand(Text.comicCase(text)) : text,
                            "en".equals(language), part -> {
                                // جملة جملة أدق للمترجم الصغير
                                StringBuilder all = new StringBuilder();
                                for (String one : part.split("(?<=[.!?…])\\s+")) {
                                    String known = "en".equals(language) ? Glossary.lookup(one) : null;
                                    if (all.length() > 0) all.append(' ');
                                    all.append(known != null ? known : Tasks.await(t.translate(one)));
                                }
                                return all.toString();
                            });
                } catch (Exception e) {
                    return null;
                }
            });
        }
        List<String> out = new ArrayList<>();
        for (Future<String> done : pool.invokeAll(jobs)) out.add(done.get());
        return out;
    }

    private String languageOf(String text) {
        return fixed != null ? fixed : Detect.language(text);
    }

    @Override
    public void close() {
        pool.shutdownNow();
        for (Translator t : translators.values()) t.close();
    }
}
