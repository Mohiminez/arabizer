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
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** يعرّب النصوص والقوائم والجمع داخل resources.arsc (بدون توقيع). */
final class ApkArabizer {
    interface Progress { void update(int done, int total, String source, String arabic); }

    static final class Result {
        String packageName;
        int translated, total, reused, gameStrings;
        String languages = "";
        String note;
        final Map<String, String> pairs = new LinkedHashMap<>();
    }

    private static final int BATCH = 60;

    static final class Options {
        boolean gameFiles, shape, rtl;
        String language;
    }

    /** source: ملف APK واحد، أو مجلد بيه أجزاء APK مقسّم. */
    static Result arabize(File source, File output, Engine engine, Map<String, String> cache,
                          Runnable saveCache, Progress progress, Options options) throws Exception {
        if (source.isDirectory()) {
            try (ApkBundle bundle = new ApkBundle()) {
                bundle.loadApkDirectory(source);
                try (ApkModule merged = bundle.mergeModules()) {
                    return process(merged, output, engine, cache, saveCache, progress, options);
                }
            }
        }
        try (ApkModule apk = ApkModule.loadApkFile(source)) {
            return process(apk, output, engine, cache, saveCache, progress, options);
        }
    }

    private static Result process(ApkModule apk, File output, Engine engine, Map<String, String> cache,
                                  Runnable saveCache, Progress progress, Options options) throws Exception {
        TableBlock table = apk.getTableBlock();
        // النص الأصلي -> كل الأماكن اللي يظهر بيها
        Map<String, List<Consumer<String>>> targets = new LinkedHashMap<>();
        // ترجمة عربية جاهزة داخل التطبيق: أدق وأسرع من أي مترجم
        Map<String, String> builtIn = new HashMap<>();
        int[] reused = {0};
        for (PackageBlock pkg : table.listPackages()) {
            for (String type : new String[]{"string", "plurals", "array"}) {
                Iterator<ResourceEntry> resources = pkg.getResources(type);
                while (resources.hasNext()) {
                    ResourceEntry resource = resources.next();
                    String ready = type.equals("string") ? existingArabic(resource) : null;
                    for (Entry entry : resource) {
                        if (entry == null || entry.isNull() || !entry.isDefault()) continue;
                        if (!type.equals("string")) addItems(entry, targets);
                        else if (ready != null && copyArabic(entry, ready, cache, builtIn)) reused[0]++;
                        else addString(entry, targets);
                    }
                }
            }
        }
        Result result = new Result();
        GameFiles files = new GameFiles(apk);
        if (options.gameFiles) {
            files.collect(options.language, (text, set) -> add(targets, text,
                    options.shape ? arabic -> set.accept(Shaper.shape(arabic)) : set));
            result.gameStrings = files.strings;
        }
        result.packageName = apk.getAndroidManifest().getPackageName();
        java.util.List<String> paths = new ArrayList<>();
        for (com.reandroid.archive.InputSource s : apk.getZipEntryMap().listInputSources()) paths.add(s.getAlias());
        result.note = Frameworks.note(paths);
        result.total = targets.size();
        result.languages = Detect.summary(targets.keySet());
        result.reused = reused[0];
        if (result.total == 0 && result.reused == 0) {
            throw new IllegalStateException(result.note != null ? result.note
                    : "ما لكيت نصوص قابلة للترجمة. استعمل وضع فوق الشاشة.");
        }

        for (String text : targets.keySet()) {
            String own = Glossary.user(text);
            if (own != null) cache.put(text, own);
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
            String sample = batch.get(batch.size() - 1);
            progress.update(done, result.total, sample, cache.get(sample));
        }

        for (Map.Entry<String, List<Consumer<String>>> target : targets.entrySet()) {
            String arabic = Text.polish(cache.get(target.getKey()));
            if (arabic == null) continue;
            for (Consumer<String> place : target.getValue()) place.accept(arabic);
            result.translated++;
            result.pairs.put(target.getKey(), arabic);
        }
        result.pairs.putAll(builtIn);
        if (result.translated + result.reused == 0) throw new IllegalStateException("فشلت ترجمة كل النصوص.");
        files.finish();
        if (options.rtl) enableRtl(apk);
        table.refreshFull();
        apk.writeApk(output);
        return result;
    }

    private static String existingArabic(ResourceEntry resource) {
        for (Entry entry : resource) {
            if (entry == null || entry.isNull() || entry.isComplex()
                    || entry.getValueType() != DataType.STRING) continue;
            if ("ar".equals(entry.getResConfig().getLanguage())) {
                return entry.getResValue().getDataAsString();
            }
        }
        return null;
    }

    private static boolean copyArabic(Entry entry, String arabic, Map<String, String> cache,
                                     Map<String, String> builtIn) {
        if (entry.isComplex() || entry.getValueType() != DataType.STRING) return false;
        ResValue value = entry.getResValue();
        String source = value.getDataAsString();
        if (source == null || !Text.sameTokens(source, arabic)) return false;
        arabic = cache.getOrDefault(source, arabic); // تعديلك له الأولوية
        value.setDataAsString(arabic);
        builtIn.put(source, arabic);
        return true;
    }

    private static void add(Map<String, List<Consumer<String>>> targets, String text, Consumer<String> place) {
        targets.computeIfAbsent(text, k -> new ArrayList<>()).add(place);
    }

    private static void addString(Entry entry, Map<String, List<Consumer<String>>> targets) {
        if (entry.isComplex() || entry.getValueType() != DataType.STRING) return;
        ResValue value = entry.getResValue();
        if (value.getDataAsPoolString() == null) return;
        String text = value.getDataAsString();
        // النص المنسّق (خط عريض ونحوه) نترجمه كنص عادي: نخسر التنسيق لكن ما يبقى إنكليزي
        if (value.getDataAsPoolString().hasStyle()) text = Text.stripMarkup(text);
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
            if (item.getDataAsPoolString() == null) continue;
            String text = item.getDataAsString();
            if (item.getDataAsPoolString().hasStyle()) text = Text.stripMarkup(text);
            // كلمة صغيرة الحروف وحدها غالباً قيمة برمجية
            if (Text.isUserText(name, text) && !text.matches("[a-z0-9]+")) {
                add(targets, text, item::setDataAsString);
            }
        }
    }

    /** يفعّل android:supportsRtl حتى تنعكس واجهة التطبيق (يمين لليسار). */
    private static void enableRtl(ApkModule apk) {
        com.reandroid.arsc.chunk.xml.ResXmlElement app = apk.getAndroidManifest().getApplicationElement();
        if (app == null) return;
        app.getOrCreateAndroidAttribute("supportsRtl", 0x010103af).setValueAsBoolean(true);
    }
}
