package app.arabizer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** منطق النصوص (جافا خالصة، تغطيه اختبارات الوحدة). */
final class Text {
    // رموز التنسيق والوسوم لازم تبقى مثل ما هي، وإلا ينهار التطبيق المعرّب
    private static final Pattern TOKEN = Pattern.compile(
            "%(?:\\d+\\$)?[-#+ 0,(<]*\\d*(?:\\.\\d+)?(?:[tT][a-zA-Z]|[a-zA-Z%])"
            + "|\\\\[nt'\"]|\\n|\\t|<[^>]+>|\\$?\\{[^}]*\\}|&[a-zA-Z#0-9]+;");
    private static final Pattern WORD =
            Pattern.compile("\\p{L}{2,}|[\\u3040-\\u30ff\\u3400-\\u9fff\\uac00-\\ud7af]");
    private static final Pattern ARABIC = Pattern.compile("[\\u0600-\\u06ff\\u0750-\\u077f]");
    private static final Pattern MARK = Pattern.compile("⟦(\\d+)⟧");

    interface Plain { String translate(String text) throws Exception; }

    static boolean worthTranslating(String text) {
        return text != null && WORD.matcher(text).find() && !ARABIC.matcher(text).find();
    }

    /** يستبعد المعرّفات والروابط والمسارات. */
    static boolean isUserText(String name, String text) {
        if (name != null && (name.startsWith("google_") || name.startsWith("firebase_")
                || name.startsWith("gcm_") || name.startsWith("facebook_")
                || name.endsWith("_key") || name.endsWith("_id") || name.endsWith("_url"))) return false;
        if (!worthTranslating(text)) return false;
        boolean oneWord = text.indexOf(' ') < 0;
        return !(oneWord && (text.contains("/") || text.contains("_") || text.startsWith("@")
                || text.matches("[A-Za-z0-9]+(\\.[A-Za-z0-9]+)+")));
    }

    /** ملف JSON داخل assets يخص لغة المصدر، مثل assets/lang/en.json */
    static boolean isLanguageFile(String path, String language) {
        if ("auto".equals(language)) {
            for (String l : new String[]{"en", "ja", "zh", "ko", "tr", "ru"}) {
                if (isLanguageFile(path, l)) return true;
            }
            return false;
        }
        String p = path.toLowerCase(java.util.Locale.ROOT);
        if (!p.startsWith("assets/") || !p.matches(".*\\.(json|properties|lang)$")) return false;
        String mark;
        switch (language) {
            case "en": mark = "en|eng|english|en[-_](us|gb)"; break;
            case "ja": mark = "ja|jp|jpn|japanese|ja[-_]jp"; break;
            case "zh": mark = "zh|cn|chs|chinese|zh[-_](cn|hans|tw)"; break;
            case "ko": mark = "ko|kr|kor|korean|ko[-_]kr"; break;
            case "tr": mark = "tr|turkish|tr[-_]tr"; break;
            default: mark = "ru|rus|russian|ru[-_]ru";
        }
        // اسم الملف أو أحد المجلدات هو رمز اللغة، أو ينتهي به (strings_en)
        String end = "(/|\\.(json|properties|lang)$)";
        return p.matches(".*/(" + mark + ")" + end + ".*")
                || p.matches(".*(lang|locale|local|i18n|string|text|translat)[^/]*[-_.](" + mark + ")\\.(json|properties|lang)$");
    }

    static List<String> tokens(String text) {
        List<String> found = new ArrayList<>();
        Matcher m = TOKEN.matcher(text);
        while (m.find()) found.add(m.group());
        return found;
    }

    /** ترجمة معدّلة يدوياً مقبولة فقط إذا بيها نفس رموز الأصل. */
    static boolean sameTokens(String source, String translation) {
        List<String> a = tokens(source), b = tokens(translation);
        Collections.sort(a);
        Collections.sort(b);
        return a.equals(b);
    }

    /** يبدّل كل رمز بعلامة ⟦n⟧. */
    static String mask(String text) {
        Matcher m = TOKEN.matcher(text);
        StringBuffer out = new StringBuffer();
        for (int i = 0; m.find(); i++) m.appendReplacement(out, "⟦" + i + "⟧");
        m.appendTail(out);
        return out.toString();
    }

    /** يرجّع الرموز، أو null إذا المترجم ضيّع أو كرّر علامة. */
    static String unmask(String translated, List<String> tokens) {
        Matcher m = MARK.matcher(translated);
        StringBuffer out = new StringBuffer();
        boolean[] used = new boolean[tokens.size()];
        int count = 0;
        while (m.find()) {
            int i;
            try { i = Integer.parseInt(m.group(1)); } catch (NumberFormatException e) { return null; }
            if (i >= tokens.size() || used[i]) return null;
            used[i] = true;
            count++;
            m.appendReplacement(out, Matcher.quoteReplacement(tokens.get(i)));
        }
        m.appendTail(out);
        return count == tokens.size() ? out.toString() : null;
    }

    /**
     * ترجمة الجهاز: القاموس أولاً، ثم الجملة كاملة حتى يبقى السياق،
     * وإذا ضاعت الرموز نترجم القطع بينها.
     */
    /** خط المانغا الكبير (ALL CAPS) يخرّب الترجمة الأوفلاين: نرجعه لحالة الجملة ونوصل الكلمات المقسومة. */
    static String comicCase(String text) {
        String s = text.replaceAll("(?<=\\p{L})-\n(?=\\p{L})", "");
        if (!s.trim().contains(" ") || s.chars().anyMatch(Character::isLowerCase)
                || s.indexOf('%') >= 0 || s.indexOf('{') >= 0 || s.indexOf('<') >= 0) return s;
        char[] c = s.toLowerCase(java.util.Locale.ROOT).toCharArray();
        boolean start = true;
        for (int i = 0; i < c.length; i++) {
            boolean loneI = c[i] == 'i' && (i == 0 || !Character.isLetter(c[i - 1]))
                    && (i + 1 == c.length || !Character.isLetter(c[i + 1]));
            if (Character.isLetter(c[i]) && (start || loneI)) c[i] = Character.toUpperCase(c[i]);
            if (Character.isLetter(c[i])) start = false;
            if (".!?".indexOf(c[i]) >= 0) start = true;
        }
        return new String(c);
    }

    /** أخطاء القراءة الشائعة بخطوط الألعاب والمانغا: | بدل I، وصفر أو 1 وسط كلمة. */
    static String fixOcr(String s) {
        return s.replaceAll("(?<![\\p{L}\\p{N}|])\\|(?=$|[ '’])", "I")
                .replaceAll("(?<=\\p{Lu})0(?=\\p{Lu})", "O")
                .replaceAll("(?<=\\p{Ll})0(?=\\p{Ll})", "o")
                .replaceAll("(?<=\\p{Ll})1(?=\\p{Ll})", "l")
                .replaceAll(" +([!?,.])(?=$|[ !?.])", "$1");
    }

    static String offline(String text, boolean english, Plain engine) throws Exception {
        Plain smart = english ? part -> {
            String known = Glossary.lookup(part);
            return known != null ? known : engine.translate(Glossary.soften(part));
        } : engine;
        List<String> found = tokens(text);
        // رموز القيم فقط (%s و {name})؛ الأسطر والوسوم تبقى بمكانها
        boolean whole = !found.isEmpty() && found.stream()
                .allMatch(t -> t.startsWith("%") || t.startsWith("{") || t.startsWith("$"));
        if (whole && english) {
            boolean allKnown = true;
            for (String part : TOKEN.split(text)) {
                if (WORD.matcher(part).find() && Glossary.lookup(part.trim()) == null) allKnown = false;
            }
            whole = !allKnown;
        }
        if (whole) {
            String result = unmask(engine.translate(Glossary.soften(mask(text))), found);
            if (result != null) return result;
        }
        return aroundTokens(text, smart);
    }

    /** للمترجم البسيط: يترجم ما بين الرموز فقط. */
    static String aroundTokens(String text, Plain engine) throws Exception {
        StringBuilder out = new StringBuilder();
        Matcher m = TOKEN.matcher(text);
        int last = 0;
        while (m.find()) {
            out.append(part(text.substring(last, m.start()), engine)).append(m.group());
            last = m.end();
        }
        return out.append(part(text.substring(last), engine)).toString();
    }

    private static String part(String part, Plain engine) throws Exception {
        if (!WORD.matcher(part).find()) return part;
        String core = part.trim();
        int start = part.indexOf(core);
        return part.substring(0, start) + engine.translate(core) + part.substring(start + core.length());
    }

    private static final Pattern AR_COMMA = Pattern.compile("(?<=[\\u0600-\\u06ff]),");
    private static final Pattern AR_QUESTION = Pattern.compile("(?<=[\\u0600-\\u06ff])\\s*\\?");
    private static final Pattern AR_SEMI = Pattern.compile("(?<=[\\u0600-\\u06ff]);");
    private static final Pattern SPACE_BEFORE = Pattern.compile("[ \\t]+([،؛؟.!:])");
    private static final Pattern DOUBLE_SPACE = Pattern.compile("[ \\t]{2,}");

    /** تنظيف علامات الترقيم العربية بعد الترجمة (، ؛ ؟) وإزالة المسافات الزائدة. */
    static String polish(String arabic) {
        if (arabic == null || !ARABIC.matcher(arabic).find()) return arabic;
        String s = AR_COMMA.matcher(arabic).replaceAll("،");
        s = AR_QUESTION.matcher(s).replaceAll("؟");
        s = AR_SEMI.matcher(s).replaceAll("؛");
        s = SPACE_BEFORE.matcher(s).replaceAll("$1");
        s = DOUBLE_SPACE.matcher(s).replaceAll(" ");
        return s;
    }

    private static final Pattern TAGS = Pattern.compile("</?[a-zA-Z][^>]*>");

    /** نص منسّق (خط عريض، رابط…) -> نص عادي بدون وسوم، حتى يتترجم بدل ما يبقى إنكليزي. */
    static String stripMarkup(String xml) {
        return TAGS.matcher(xml).replaceAll("")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&apos;", "'").replace("&amp;", "&").trim();
    }
}
