package app.arabizer;

import android.content.Context;
import java.util.*;

/** ترجمة بنموذج على نفس الجهاز (داخل التطبيق)، بدون إنترنت. يرجع للاحتياطي إذا فشل. */
final class LocalEngine implements Engine {
    private final Engine fallback;
    private final Context context;
    private final Set<String> weak = new HashSet<>();

    LocalEngine(Context context, Engine fallback) {
        this.context = context.getApplicationContext();
        this.fallback = fallback;
    }

    @Override
    public List<String> translate(List<String> texts) throws Exception {
        List<String> out = new ArrayList<>();
        for (String text : texts) {
            String own = Glossary.user(text);
            if (own == null && Text.tokens(text).isEmpty()) own = ask(Text.comicCase(text));
            if (own == null) {
                weak.add(text);
                own = fallback.translate(Collections.singletonList(text)).get(0);
            }
            out.add(own);
        }
        return out;
    }

    private String ask(String text) {
        String r = Llama.ask(context, "Translate into natural Arabic. It is game, app or comic text. Expand abbreviations and translate their meaning. "
                + "Reply with the translation only.\n\n" + text);
        // رد بلا حروف عربية يعني النموذج ما ترجم
        return r != null && r.codePoints().anyMatch(x -> x >= 0x600 && x <= 0x6FF) ? r : null;
    }

    @Override
    public boolean keep(String source) { return !weak.contains(source); }

    @Override
    public void close() { fallback.close(); }
}
