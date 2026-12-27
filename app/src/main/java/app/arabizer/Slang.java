package app.arabizer;

import java.util.Locale;
import java.util.regex.*;

/** المترجم الأوفلاين يضيع بالعامية: نرجعها إنكليزي فصيح قبل الترجمة. */
final class Slang {
    private Slang() {}

    private static final String[][] RULES = {
        {"gonna", "going to"}, {"wanna", "want to"}, {"gotta", "have to"}, {"gimme", "give me"},
        {"lemme", "let me"}, {"kinda", "kind of"}, {"sorta", "sort of"}, {"outta", "out of"},
        {"dunno", "do not know"}, {"i ain't", "I am not"}, {"ain't", "is not"}, {"y'all", "you all"}, {"ya", "you"},
        {"c'mon", "come on"}, {"'cause", "because"}, {"cuz", "because"}, {"nah", "no"},
        {"yeah", "yes"}, {"yep", "yes"}, {"nope", "no"}, {"whatcha", "what are you"},
        {"gotcha", "I understand"}, {"betcha", "I bet you"}, {"shoulda", "should have"},
        {"coulda", "could have"}, {"woulda", "would have"}, {"til", "until"}, {"em", "them"},
    };

    // تنبني مرة وحدة بدل كل نص
    private static final Pattern[] PATTERNS = new Pattern[RULES.length];
    static {
        for (int i = 0; i < RULES.length; i++) {
            PATTERNS[i] = Pattern.compile("(?<![\\p{L}'])" + Pattern.quote(RULES[i][0]) + "(?![\\p{L}'])",
                    Pattern.CASE_INSENSITIVE);
        }
    }

    static String expand(String text) {
        String s = text.replace('’', '\'');
        for (int i = 0; i < RULES.length; i++) {
            String[] rule = RULES[i];
            Matcher m = PATTERNS[i].matcher(s);
            StringBuffer out = new StringBuffer();
            while (m.find()) {
                String to = rule[1];
                if (m.group().replace("'", "").matches("^\\p{Lu}.*")) {
                    to = to.substring(0, 1).toUpperCase(Locale.ROOT) + to.substring(1);
                }
                m.appendReplacement(out, Matcher.quoteReplacement(to));
            }
            s = m.appendTail(out).toString();
        }
        // "doin'" -> "doing"
        return s.replaceAll("(?<=\\p{L}{2}in)'(?!\\p{L})", "g");
    }
}
