package app.arabizer;

import org.json.JSONArray;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * ترجمة أونلاين مجانية بدون مفتاح (نقطة Google Translate العامة)، أدق بكثير من ترجمة الجهاز.
 * تعمل بالتوازي. أي نص يفشل أو تضيع رموزه يروح للمترجم الأوفلاين.
 */
final class GoogleEngine implements Engine {
    private static final String URL_BASE = "https://translate.googleapis.com/translate_a/single";
    private final String source;
    private final Engine fallback;
    private final ExecutorService pool = Executors.newFixedThreadPool(8);
    private final Set<String> offline = ConcurrentHashMap.newKeySet();
    private volatile int failures;
    private volatile boolean worked;

    GoogleEngine(String source, Engine fallback) {
        this.source = source;
        this.fallback = fallback;
    }

    @Override
    public List<String> translate(List<String> texts) throws Exception {
        List<Future<String>> jobs = new ArrayList<>();
        java.util.Map<String, Future<String>> same = new java.util.HashMap<>();
        for (String text : texts) { // النص المكرر ينطلب مرة وحدة
            jobs.add(same.computeIfAbsent(text, k -> pool.submit(() -> one(k))));
        }
        List<String> out = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            String text = texts.get(i), t = jobs.get(i).get();
            if (t == null) {
                offline.add(text);
                t = fallback.translate(texts.subList(i, i + 1)).get(0);
            }
            out.add(t);
        }
        return out;
    }

    private String one(String text) {
        String own = Glossary.user(text);
        if (own != null) return own;
        String known = Glossary.lookup(text.trim());
        if (known != null) return known;
        // ما نكرر المحاولة إذا ماكو نت أو انحجبنا
        if (!worked && failures >= 6) return null;
        try {
            String masked = Text.mask(text);
            String raw = null;
            for (int attempt = 0; attempt < 3 && raw == null; attempt++) {
                if (attempt > 0) Thread.sleep(400L * attempt);
                try {
                    raw = request(masked);
                } catch (java.io.IOException e) {
                    if (attempt == 2) throw e;
                }
            }
            String t = raw == null ? null : Text.unmask(fixMarkers(raw), Text.tokens(text));
            if (t != null || Text.tokens(text).isEmpty() && raw != null) {
                worked = true;
                return t != null ? t : raw;
            }
            return null;
        } catch (Exception e) {
            failures++;
            return null;
        }
    }

    private String request(String text) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(URL_BASE).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(12000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36");
        String body = "client=gtx&dt=t&sl=" + source + "&tl=ar&q=" + URLEncoder.encode(text, "UTF-8");
        try (OutputStream o = c.getOutputStream()) {
            o.write(body.getBytes(StandardCharsets.UTF_8));
        }
        if (c.getResponseCode() != 200) {
            failures++;
            return null;
        }
        try (Scanner s = new Scanner(c.getInputStream(), "UTF-8").useDelimiter("\\A")) {
            return parse(s.hasNext() ? s.next() : "");
        } finally {
            c.disconnect();
        }
    }

    /** يجمع أجزاء الجمل من رد [[["ترجمة","أصل",...],...],...]. */
    static String parse(String json) {
        try {
            JSONArray parts = new JSONArray(json).getJSONArray(0);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.length(); i++) {
                JSONArray part = parts.optJSONArray(i);
                if (part != null && !part.isNull(0)) sb.append(part.getString(0));
            }
            return sb.length() == 0 ? null : sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    /** أحياناً يضيف المترجم مسافات داخل العلامة: ⟦ 0 ⟧ */
    static String fixMarkers(String s) {
        return s.replaceAll("⟦\\s*(\\d+)\\s*⟧", "⟦$1⟧");
    }

    @Override
    public boolean keep(String source) {
        return !offline.contains(source) && fallback.keep(source);
    }

    @Override
    public void close() {
        pool.shutdownNow();
        try {
            fallback.close();
        } catch (Exception ignored) {
        }
    }
}
