package app.arabizer;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

import java.util.ArrayList;
import java.util.List;

/** ترجمة على الجهاز، تشتغل أوفلاين بعد تنزيل اللغة. */
final class MlKitEngine implements Engine {
    private final Translator translator;
    private final boolean english;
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
        List<String> out = new ArrayList<>();
        for (String text : texts) {
            if (Thread.interrupted()) throw new InterruptedException();
            try {
                out.add(Text.offline(text, english, part -> Tasks.await(translator.translate(part))));
            } catch (InterruptedException e) {
                throw e;
            } catch (Exception e) {
                out.add(null);
            }
        }
        return out;
    }

    @Override
    public void close() {
        translator.close();
    }
}
