package app.arabizer;

import java.io.*;
import java.util.*;
import java.util.regex.*;

/** قائمة willwade/txt-sms-abbreviations (Apache-2.0): تنضاف وقت البناء إلى assets/sms.csv. */
final class Sms {
    private Sms() {}

    private static final Map<String, String> LIST = new HashMap<>();
    private static final Pattern ROW = Pattern.compile("^(\"(?:[^\"]|\"\")*\"|[^,]*),(\"(?:[^\"]|\"\")*\"|[^,]*),\\s*(\\w+)");
    private static final Pattern TOKEN = Pattern.compile("(?<![\\p{L}\\p{N}'])[\\p{L}\\p{N}]{3,11}(?![\\p{L}\\p{N}'])");

    static synchronized void load(InputStream in) throws IOException {
        if (!LIST.isEmpty()) return;
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        for (String line; (line = r.readLine()) != null; ) {
            Matcher m = ROW.matcher(line);
            // الكلمات الحقيقية (IsWord) ما نلمسها حتى ما يتخرب النص العادي
            if (m.find() && m.group(3).equalsIgnoreCase("false")) {
                LIST.putIfAbsent(unquote(m.group(1)).toUpperCase(Locale.ROOT), unquote(m.group(2)));
            }
        }
    }

    private static String unquote(String s) {
        s = s.trim();
        return s.startsWith("\"") ? s.substring(1, s.length() - 1).replace("\"\"", "\"") : s;
    }

    static String expand(String text) {
        if (LIST.isEmpty()) return text;
        Matcher m = TOKEN.matcher(text);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String word = m.group();
            String full = word.matches(".*\\p{L}.*") ? LIST.get(word.toUpperCase(Locale.ROOT)) : null;
            m.appendReplacement(out, Matcher.quoteReplacement(full == null ? word : full));
        }
        return m.appendTail(out).toString();
    }
}
