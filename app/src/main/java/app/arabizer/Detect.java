package app.arabizer;

import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** يحدد لغة النص من نوع الحروف (جافا خالصة): بدون إنترنت وبدون مكتبات. */
final class Detect {
    private Detect() {}

    /** رمز لغة ML Kit: ja zh ko ru tr أو en للاتيني. */
    static String language(String text) {
        int han = 0, kana = 0, hangul = 0, cyrillic = 0, latin = 0, turkish = 0;
        for (int i = 0; i < text.length(); ) {
            int c = text.codePointAt(i);
            i += Character.charCount(c);
            if ((c >= 0x3040 && c <= 0x30ff) || (c >= 0x31f0 && c <= 0x31ff)) kana++;
            else if ((c >= 0x3400 && c <= 0x4dbf) || (c >= 0x4e00 && c <= 0x9fff)
                    || (c >= 0xf900 && c <= 0xfaff)) han++;
            else if ((c >= 0xac00 && c <= 0xd7af) || (c >= 0x1100 && c <= 0x11ff)
                    || (c >= 0x3130 && c <= 0x318f)) hangul++;
            else if (c >= 0x0400 && c <= 0x04ff) cyrillic++;
            else if (Character.isLetter(c) && c < 0x0250) {
                latin++;
                if (c == 'ğ' || c == 'Ğ' || c == 'ş' || c == 'Ş' || c == 'ı' || c == 'İ') turkish++;
            }
        }
        // اليابانية فيها كانا، والصينية هان فقط
        if (kana > 0) return "ja";
        int cjk = han + hangul;
        if (cjk > 0 && cjk * 3 >= latin && cjk >= cyrillic) return hangul >= han ? "ko" : "zh";
        if (cyrillic > latin) return "ru";
        return turkish > 0 ? "tr" : "en";
    }

    static String name(String code) {
        switch (code) {
            case "ja": return "ياباني";
            case "zh": return "صيني";
            case "ko": return "كوري";
            case "ru": return "روسي";
            case "tr": return "تركي";
            default: return "إنكليزي";
        }
    }

    /** "صيني 120، إنكليزي 300" */
    static String summary(Iterable<String> texts) {
        Map<String, Integer> count = new TreeMap<>();
        for (String t : texts) count.merge(language(t), 1, Integer::sum);
        StringBuilder sb = new StringBuilder();
        count.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).forEach(e -> {
            if (sb.length() > 0) sb.append("، ");
            sb.append(name(e.getKey())).append(' ').append(e.getValue());
        });
        return sb.toString().toLowerCase(Locale.ROOT).isEmpty() ? "" : sb.toString();
    }
}
