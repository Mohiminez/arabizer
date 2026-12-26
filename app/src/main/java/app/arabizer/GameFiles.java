package app.arabizer;

import com.reandroid.apk.ApkModule;
import com.reandroid.archive.ByteInputSource;
import com.reandroid.archive.InputSource;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** ملفات لغة الألعاب (JSON داخل assets). */
final class GameFiles {
    private static final int MAX_BYTES = 3 * 1024 * 1024;

    private final ApkModule apk;
    private final List<Runnable> writers = new ArrayList<>();
    int strings;

    GameFiles(ApkModule apk) {
        this.apk = apk;
    }

    /** يمرر كل نص مع دالة تبدّله؛ finish() يكتب الملفات المتغيرة. */
    void collect(String language, BiConsumer<String, Consumer<String>> found) throws IOException {
        for (InputSource source : apk.getZipEntryMap().listInputSources()) {
            String path = source.getAlias();
            if (!Text.isLanguageFile(path, language)) continue;
            byte[] data = read(source);
            if (data == null) continue;
            String text = new String(data, StandardCharsets.UTF_8);
            if (text.startsWith("\uFEFF")) text = text.substring(1);
            if (!path.toLowerCase(java.util.Locale.ROOT).endsWith(".json")) {
                Props props = Props.parse(text);
                boolean[] edited = {false};
                props.walk((value, set) -> {
                    strings++;
                    found.accept(value, arabic -> {
                        set.accept(arabic);
                        edited[0] = true;
                    });
                });
                writers.add(() -> {
                    if (!edited[0]) return;
                    ByteInputSource replacement =
                            new ByteInputSource(props.toString().getBytes(StandardCharsets.UTF_8), path);
                    replacement.setMethod(source.getMethod());
                    apk.add(replacement);
                });
                continue;
            }
            Object json;
            try {
                json = new JSONTokener(text).nextValue();
            } catch (JSONException e) {
                continue;
            }
            boolean[] changed = {false};
            walk(json, (value, set) -> {
                strings++;
                found.accept(value, arabic -> {
                    set.accept(arabic);
                    changed[0] = true;
                });
            });
            writers.add(() -> {
                if (!changed[0]) return;
                ByteInputSource replacement =
                        new ByteInputSource(json.toString().getBytes(StandardCharsets.UTF_8), path);
                replacement.setMethod(source.getMethod());
                apk.add(replacement);
            });
        }
    }

    void finish() {
        for (Runnable writer : writers) writer.run();
    }

    private static void walk(Object node, BiConsumer<String, Consumer<String>> found) {
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            List<String> keys = new ArrayList<>();
            for (Iterator<String> i = object.keys(); i.hasNext(); ) keys.add(i.next());
            for (String key : keys) {
                Object child = object.opt(key);
                if (child instanceof String) {
                    if (Text.isUserText(key, (String) child)) {
                        found.accept((String) child, v -> {
                            try {
                                object.put(key, v);
                            } catch (JSONException ignored) {
                                // المفتاح موجود أصلاً
                            }
                        });
                    }
                } else {
                    walk(child, found);
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                Object child = array.opt(i);
                int index = i;
                if (child instanceof String) {
                    if (Text.isUserText(null, (String) child)) {
                        found.accept((String) child, v -> {
                            try {
                                array.put(index, v);
                            } catch (JSONException ignored) {
                                // الفهرس ضمن الحدود
                            }
                        });
                    }
                } else {
                    walk(child, found);
                }
            }
        }
    }

    private static byte[] read(InputSource source) throws IOException {
        try (InputStream in = source.openStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) {
                out.write(buffer, 0, n);
                if (out.size() > MAX_BYTES) return null;
            }
            return out.toByteArray();
        }
    }
}
