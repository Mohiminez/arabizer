package app.arabizer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** سجل آخر التطبيقات اللي عرّبناها (آخر 15). */
final class History {
    private static final String KEY = "history";
    private static final int MAX = 15;

    private History() {}

    static void add(Context c, String pkg, int done, int total, String languages) {
        try {
            SharedPreferences p = Settings.of(c);
            JSONArray old = new JSONArray(p.getString(KEY, "[]"));
            JSONArray out = new JSONArray();
            JSONObject e = new JSONObject();
            e.put("pkg", pkg == null ? "" : pkg);
            e.put("time", System.currentTimeMillis());
            e.put("done", done);
            e.put("total", total);
            e.put("lang", languages == null ? "" : languages);
            out.put(e);
            for (int i = 0; i < old.length() && out.length() < MAX; i++) {
                if (!pkg.equals(old.getJSONObject(i).optString("pkg"))) out.put(old.get(i));
            }
            p.edit().putString(KEY, out.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    /** أسطر جاهزة للعرض، الأحدث أولاً. */
    static String summary(Context c, int limit) {
        try {
            JSONArray a = new JSONArray(Settings.of(c).getString(KEY, "[]"));
            StringBuilder b = new StringBuilder();
            SimpleDateFormat f = new SimpleDateFormat("d/M HH:mm", Locale.ENGLISH);
            for (int i = 0; i < a.length() && i < limit; i++) {
                JSONObject e = a.getJSONObject(i);
                String name = e.optString("pkg");
                try {
                    name = c.getPackageManager().getApplicationLabel(
                            c.getPackageManager().getApplicationInfo(name, 0)).toString();
                } catch (Exception ignored) {
                }
                if (b.length() > 0) b.append('\n');
                b.append("• ").append(name).append(" — ").append(e.optInt("done")).append('/')
                        .append(e.optInt("total")).append(" — ").append(f.format(new Date(e.optLong("time"))));
            }
            return b.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
