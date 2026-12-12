package app.arabizer;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** ترجمة على الجهاز، تشتغل أوفلاين بعد تنزيل اللغة. */
final class MlKitEngine implements Engine {
    private final Translator translator;
    private final boolean english;
    private final ExecutorService pool = Executors.newFixedThreadPool(
            Math.max(2, Math.min(6, Runtime.getRuntime().availableProcessors())));
    private boolean ready;

    MlKitEngine(String source) {
        english = TranslateLanguage.ENGLISH.equals(source);
        translator = Translation.getClient(new TranslatorOptions.Builder()
                .setSourceLanguage(source)
                .setTargetLanguage(TranslateLanguage.ARABIC)
                .build());
    }

    @Override
    public List<String> translate(List<String> texts) throws Exception {
        if (!ready) {
            Tasks.await(translator.downloadModelIfNeeded(new DownloadConditions.Builder().build()));
            ready = true;
        }
        // عدة نصوص سوا بدل واحد واحد
        List<Callable<String>> jobs = new ArrayList<>();
        for (String text : texts) {
            jobs.add(() -> {
                String own = Glossary.user(text);
                if (own != null) return own;
                try {
                    return Text.offline(text, english, part -> Tasks.await(translator.translate(part)));
                } catch (Exception e) {
                    return null;
                }
            });
        }
        List<String> out = new ArrayList<>();
        for (Future<String> done : pool.invokeAll(jobs)) out.add(done.get());
        return out;
    }

    @Override
    public void close() {
        pool.shutdownNow();
        translator.close();
    }
}
