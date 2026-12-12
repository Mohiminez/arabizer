package app.arabizer;

import com.reandroid.apk.ApkBundle;
import com.reandroid.apk.ApkModule;
import com.reandroid.arsc.chunk.PackageBlock;
import com.reandroid.arsc.chunk.TableBlock;
import com.reandroid.arsc.model.ResourceEntry;
import com.reandroid.arsc.value.DataType;
import com.reandroid.arsc.value.Entry;
import com.reandroid.arsc.value.ResTableMapEntry;
import com.reandroid.arsc.value.ResValue;
import com.reandroid.arsc.value.ResValueMap;

import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** يعرّب النصوص والقوائم والجمع داخل resources.arsc (بدون توقيع). */
final class ApkArabizer {
    interface Progress { void update(int done, int total); }

    static final class Result {
        String packageName;
        int translated, total;
        final Map<String, String> pairs = new LinkedHashMap<>();
    }

    private static final int BATCH = 40;

    /** source: ملف APK واحد، أو مجلد بيه أجزاء APK مقسّم. */
    static Result arabize(File source, File output, Engine engine, Map<String, String> cache,
                          Runnable saveCache, Progress progress) throws Exception {
        if (source.isDirectory()) {
            try (ApkBundle bundle = new ApkBundle()) {
                bundle.loadApkDirectory(source);
                try (ApkModule merged = bundle.mergeModules()) {
                    return process(merged, output, engine, cache, saveCache, progress);
                }
            }
        }
        try (ApkModule apk = ApkModule.loadApkFile(source)) {
            return process(apk, output, engine, cache, saveCache, progress);
        }
    }

    private static Result process(ApkModule apk, File output, Engine engine, Map<String, String> cache,
                                  Runnable saveCache, Progress progress) throws Exception {
        TableBlock table = apk.getTableBlock();
        // النص الأصلي -> كل الأماكن اللي يظهر بيها
        Map<String, List<Consumer<String>>> targets = new LinkedHashMap<>();
        for (PackageBlock pkg : table.listPackages()) {
            for (String type : new String[]{"string", "plurals", "array"}) {
                Iterator<ResourceEntry> resources = pkg.getResources(type);
                while (resources.hasNext()) {
                    for (Entry entry : resources.next()) {
                        if (entry == null || entry.isNull() || !entry.isDefault()) continue;
                        if (type.equals("string")) addString(entry, targets);
                        else addItems(entry, targets);
                    }
                }
            }
        }
        Result result = new Result();
        result.packageName = apk.getAndroidManifest().getPackageName();
        result.total = targets.size();
        if (result.total == 0) {
            throw new IllegalStateException("ما لكيت نصوص قابلة للترجمة. استعمل وضع فوق الشاشة.");
        }

        List<String> pending = new ArrayList<>();
        for (String text : targets.keySet()) if (!cache.containsKey(text)) pending.add(text);
        int done = result.total - pending.size();
        for (int from = 0; from < pending.size(); from += BATCH) {
            if (Thread.interrupted()) throw new InterruptedException();
            List<String> batch = pending.subList(from, Math.min(from + BATCH, pending.size()));
            List<String> arabic = engine.translate(batch);
            for (int i = 0; i < batch.size(); i++) {
                if (arabic.get(i) != null) cache.put(batch.get(i), arabic.get(i));
            }
            saveCache.run(); // حتى نكمل من نفس المكان إذا انقطع
            done += batch.size();
            progress.update(done, result.total);
        }

        for (Map.Entry<String, List<Consumer<String>>> target : targets.entrySet()) {
            String arabic = cache.get(target.getKey());
            if (arabic == null) continue;
            for (Consumer<String> place : target.getValue()) place.accept(arabic);
            result.translated++;
            result.pairs.put(target.getKey(), arabic);
        }
        if (result.translated == 0) throw new IllegalStateException("فشلت ترجمة كل النصوص.");
        table.refreshFull();
        apk.writeApk(output);
        return result;
    }

    private static void add(Map<String, List<Consumer<String>>> targets, String text, Consumer<String> place) {
        targets.computeIfAbsent(text, k -> new ArrayList<>()).add(place);
    }

    private static void addString(Entry entry, Map<String, List<Consumer<String>>> targets) {
        if (entry.isComplex() || entry.getValueType() != DataType.STRING) return;
        ResValue value = entry.getResValue();
        // النصوص المنسّقة (خط عريض ونحوه) تفقد تنسيقها، فنتركها
        if (value.getDataAsPoolString() == null || value.getDataAsPoolString().hasStyle()) return;
        String text = value.getDataAsString();
        if (Text.isUserText(entry.getName(), text)) add(targets, text, value::setDataAsString);
    }

    private static void addItems(Entry entry, Map<String, List<Consumer<String>>> targets) {
        if (!(entry.getTableEntry() instanceof ResTableMapEntry)) return;
        String name = entry.getName();
        // قوائم القيم البرمجية ما تنلمس
        if (name != null && name.matches("(?i).*(value|values|key|keys|code|codes|id|ids)$")) return;
        Iterator<ResValueMap> items = ((ResTableMapEntry) entry.getTableEntry()).iterator();
        while (items.hasNext()) {
            ResValueMap item = items.next();
            if (item.getDataType() != DataType.STRING) continue;
            if (item.getDataAsPoolString() == null || item.getDataAsPoolString().hasStyle()) continue;
            String text = item.getDataAsString();
            // كلمة صغيرة الحروف وحدها غالباً قيمة برمجية
            if (Text.isUserText(name, text) && !text.matches("[a-z0-9]+")) {
                add(targets, text, item::setDataAsString);
            }
        }
    }
}
