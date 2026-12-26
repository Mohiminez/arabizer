package app.arabizer;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** ملفات key=value (.properties / .lang) بدون أي مكتبات. */
final class Props {
    private final String[] lines;
    private final String newline;
    private final boolean escapes;

    private Props(String text) {
        this.newline = text.contains("\r\n") ? "\r\n" : "\n";
        this.lines = text.split("\r?\n", -1);
        this.escapes = text.contains("\\u");
    }

    static Props parse(String text) {
        return new Props(text);
    }

    /** يمرر كل قيمة قابلة للترجمة مع دالة تبدّلها. */
    void walk(BiConsumer<String, Consumer<String>> found) {
        for (int i = 0; i < lines.length; i++) {
            int index = i;
            String line = lines[i];
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!")) continue;
            int eq = line.indexOf('=');
            if (eq <= 0 || line.endsWith("\\")) continue; // سطر مكمّل بالسطر التالي: نتركه
            String key = line.substring(0, eq).trim();
            String value = line.substring(eq + 1).trim();
            if (escapes) value = unescape(value);
            if (!Text.isUserText(key, value)) continue;
            String head = line.substring(0, eq + 1);
            found.accept(value, arabic -> lines[index] = head + (escapes ? escape(arabic) : arabic));
        }
    }

    @Override
    public String toString() {
        return String.join(newline, lines);
    }

    static String unescape(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 5 < s.length() + 0 && s.charAt(i + 1) == 'u') {
                try {
                    sb.append((char) Integer.parseInt(s.substring(i + 2, i + 6), 16));
                    i += 5;
                    continue;
                } catch (NumberFormatException ignored) {
                    // نتركها كما هي
                }
            }
            sb.append(c);
        }
        return sb.toString();
    }

    static String escape(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c > 127) sb.append(String.format("\\u%04x", (int) c));
            else sb.append(c);
        }
        return sb.toString();
    }
}
