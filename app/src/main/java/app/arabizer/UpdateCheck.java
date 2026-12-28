package app.arabizer;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Scanner;
import java.util.function.IntConsumer;

/** فحص التحديثات من GitHub Releases (للمستودعات العامة، بدون أي مفتاح). */
final class UpdateCheck {
    static final class Info {
        String tag = "", notes = "", page = "", apk = "";
    }

    private static final long EVERY = 6L * 60 * 60 * 1000;

    private UpdateCheck() {}

    /** "v0.8.1" -> {0, 8, 1} */
    static int[] parse(String version) {
        int[] out = new int[3];
        String s = version == null ? "" : version.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        String[] parts = s.split("[^0-9]+");
        for (int i = 0, k = 0; i < parts.length && k < 3; i++) {
            if (!parts[i].isEmpty()) out[k++] = Integer.parseInt(parts[i].length() > 6 ? "0" : parts[i]);
        }
        return out;
    }

    static boolean newer(String remote, String local) {
        int[] a = parse(remote), b = parse(local);
        for (int i = 0; i < 3; i++) {
            if (a[i] != b[i]) return a[i] > b[i];
        }
        return false;
    }

    static String installed(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "0.0.0";
        }
    }

    /** آخر تحديث معروف أحدث من المثبّت ولم يتجاهله المستخدم، أو null. force = تجاهل مهلة 6 ساعات. */
    static Info available(Context c, boolean force) {
        SharedPreferences p = Settings.of(c);
        String repo = BuildConfig.UPDATE_REPO;
        if (repo == null || repo.isEmpty()) return null;
        long now = System.currentTimeMillis();
        if (force || now - p.getLong("update_checked", 0) > EVERY) {
            try {
                Info fresh = fetch(repo);
                if (fresh != null) {
                    p.edit().putLong("update_checked", now).putString("update_tag", fresh.tag)
                            .putString("update_notes", fresh.notes).putString("update_page", fresh.page)
                            .putString("update_apk", fresh.apk).apply();
                }
            } catch (Exception ignored) {
                // ماكو نت أو المستودع خاص: نكمل بآخر معلومة محفوظة
            }
        }
        Info info = new Info();
        info.tag = p.getString("update_tag", "");
        info.notes = p.getString("update_notes", "");
        info.page = p.getString("update_page", "");
        info.apk = p.getString("update_apk", "");
        if (info.tag.isEmpty() || !newer(info.tag, installed(c))) return null;
        if (info.tag.equals(p.getString("update_skip", ""))) return null;
        return info;
    }

    private static Info fetch(String repo) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(
                "https://api.github.com/repos/" + repo + "/releases?per_page=15").openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("User-Agent", "Arabizer-updater");
        try {
            if (c.getResponseCode() != 200) return null;
            String body;
            try (Scanner s = new Scanner(c.getInputStream(), "UTF-8").useDelimiter("\\A")) {
                body = s.hasNext() ? s.next() : "";
            }
            // أحدث إصدار حقيقي: نتجاهل الجسر v0.99.0 والأرقام القديمة الغلط
            JSONArray all = new JSONArray(body);
            JSONObject json = null;
            for (int i = 0; i < all.length() && json == null; i++) {
                JSONObject r = all.getJSONObject(i);
                String tag = r.optString("tag_name");
                if (tag.startsWith("v0.") && !tag.equals("v0.99.0")
                        && !r.optBoolean("draft") && !r.optBoolean("prerelease")) json = r;
            }
            if (json == null) return null;
            Info info = new Info();
            info.tag = json.optString("tag_name");
            info.notes = json.optString("body");
            info.page = json.optString("html_url");
            boolean arm64 = Build.SUPPORTED_ABIS.length > 0 && Build.SUPPORTED_ABIS[0].contains("arm64");
            JSONArray assets = json.optJSONArray("assets");
            for (int i = 0; assets != null && i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                String name = a.optString("name");
                if (!name.endsWith(".apk")) continue;
                boolean match = arm64 ? name.contains("arm64") : name.contains("armeabi");
                if (match || info.apk.isEmpty()) info.apk = a.optString("browser_download_url");
                if (match) break;
            }
            return info;
        } finally {
            c.disconnect();
        }
    }

    /** ينزّل الـAPK لملف بالكاش مع نسبة التقدم (0-100). */
    static File download(Context c, String url, IntConsumer progress) throws Exception {
        File out = new File(c.getCacheDir(), "update.apk");
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(30000);
        h.setRequestProperty("User-Agent", "Arabizer-updater");
        try (InputStream in = h.getInputStream(); FileOutputStream o = new FileOutputStream(out)) {
            long total = h.getContentLengthLong(), got = 0;
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) {
                o.write(buf, 0, n);
                got += n;
                if (total > 0) progress.accept((int) (got * 100 / total));
            }
        } finally {
            h.disconnect();
        }
        return out;
    }
}
