package app.arabizer;

import java.text.Bidi;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * محركات ألعاب كثيرة ترسم الحروف كما هي من اليسار، فيطلع العربي مقطّع ومعكوس.
 * الحل: نكتب أشكال الحروف المتصلة بالترتيب المرئي. (جافا خالصة، عليها اختبارات)
 */
final class Shaper {
    // لكل حرف من U+0621: أول شكل له، وعدد أشكاله (منفصل، آخر، أول، وسط)
    private static final int[] FIRST = {
            0xFE80, 0xFE81, 0xFE83, 0xFE85, 0xFE87, 0xFE89, 0xFE8D, 0xFE8F, 0xFE93, 0xFE95, 0xFE99,
            0xFE9D, 0xFEA1, 0xFEA5, 0xFEA9, 0xFEAB, 0xFEAD, 0xFEAF, 0xFEB1, 0xFEB5, 0xFEB9, 0xFEBD,
            0xFEC1, 0xFEC5, 0xFEC9, 0xFECD, 0, 0, 0, 0, 0, 0, 0xFED1, 0xFED5, 0xFED9, 0xFEDD,
            0xFEE1, 0xFEE5, 0xFEE9, 0xFEED, 0xFEEF, 0xFEF1};
    private static final String COUNT = "122224242444442222444444440000004444444224";
    // الأسطر والوسوم تبقى بمكانها، ونشكّل ما بينها
    private static final Pattern BOUNDARY = Pattern.compile("\\n|\\\\n|<[^>]+>");
    private static final Pattern DIACRITICS = Pattern.compile("[\\u064b-\\u065f\\u0670]");

    static String shape(String text) {
        StringBuilder out = new StringBuilder();
        Matcher m = BOUNDARY.matcher(text);
        int last = 0;
        while (m.find()) {
            out.append(segment(text.substring(last, m.start()))).append(m.group());
            last = m.end();
        }
        return out.append(segment(text.substring(last))).toString();
    }

    private static String segment(String text) {
        if (text.isEmpty()) return text;
        // رموز القيم (%s و {n}) نخبّيها بحرف واحد حتى ما تنقلب
        java.util.List<String> tokens = Text.tokens(text);
        String masked = Text.mask(text);
        for (int i = 0; i < tokens.size(); i++) {
            masked = masked.replace("⟦" + i + "⟧", String.valueOf((char) (0xE000 + i)));
        }
        String result = reorder(join(DIACRITICS.matcher(masked).replaceAll("")));
        for (int i = 0; i < tokens.size(); i++) {
            result = result.replace(String.valueOf((char) (0xE000 + i)), tokens.get(i));
        }
        return result;
    }

    private static int forms(char c) {
        if (c == 0x0640) return 4; // التطويل يتصل من الجهتين
        int i = c - 0x0621;
        return i >= 0 && i < COUNT.length() ? COUNT.charAt(i) - '0' : 0;
    }

    private static String join(String s) {
        StringBuilder out = new StringBuilder();
        boolean linked = false; // الحرف السابق يتصل بالذي بعده
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int count = forms(c);
            if (count == 0) {
                out.append(c);
                linked = false;
                continue;
            }
            boolean before = linked && count > 1;
            char next = i + 1 < s.length() ? s.charAt(i + 1) : 0;
            int alef = c == 'ل' ? "آأإا".indexOf(next) : -1;
            if (alef >= 0) { // لا ولأخواتها
                out.append((char) (0xFEF5 + alef * 2 + (before ? 1 : 0)));
                i++;
                linked = false;
                continue;
            }
            boolean after = count == 4 && forms(next) > 1;
            if (c == 0x0640) out.append(c);
            else out.append((char) (FIRST[c - 0x0621] + (before ? (after ? 3 : 1) : (after ? 2 : 0))));
            linked = after;
        }
        return out.toString();
    }

    private static String reorder(String line) {
        Bidi bidi = new Bidi(line, Bidi.DIRECTION_RIGHT_TO_LEFT);
        int n = bidi.getRunCount();
        byte[] levels = new byte[n];
        Object[] runs = new Object[n];
        for (int i = 0; i < n; i++) {
            levels[i] = (byte) bidi.getRunLevel(i);
            StringBuilder run = new StringBuilder(
                    line.substring(bidi.getRunStart(i), bidi.getRunLimit(i)));
            if ((levels[i] & 1) == 1) {
                run.reverse();
                for (int k = 0; k < run.length(); k++) run.setCharAt(k, mirror(run.charAt(k)));
            }
            runs[i] = run.toString();
        }
        Bidi.reorderVisually(levels, 0, runs, 0, n);
        StringBuilder out = new StringBuilder();
        for (Object run : runs) out.append(run);
        return out.toString();
    }

    private static char mirror(char c) {
        String pairs = "()[]{}<>«»";
        int i = pairs.indexOf(c);
        return i < 0 ? c : pairs.charAt(i ^ 1);
    }
}
