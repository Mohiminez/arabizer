package app.arabizer;

import java.util.Locale;

/** يتعرف على محرك اللعبة/التطبيق من ملفاته ويقول للمستخدم شنو يتوقع. */
final class Frameworks {
    private Frameworks() {}

    /** null إذا ما عرفنا شي. paths: أسماء الملفات داخل الـAPK مفصولة بسطر. */
    static String note(Iterable<String> paths) {
        boolean unity = false, unreal = false, flutter = false, rn = false, godot = false, cocos = false;
        for (String raw : paths) {
            String p = raw.toLowerCase(Locale.ROOT);
            if (p.endsWith("libunity.so") || p.startsWith("assets/bin/data/")) unity = true;
            else if (p.endsWith("libue4.so") || p.endsWith("libunreal.so")) unreal = true;
            else if (p.endsWith("libflutter.so") || p.contains("flutter_assets/")) flutter = true;
            else if (p.endsWith("index.android.bundle") || p.endsWith("libreactnativejni.so")) rn = true;
            else if (p.endsWith("libgodot_android.so")) godot = true;
            else if (p.contains("libcocos")) cocos = true;
        }
        if (unity) return "لعبة Unity: أغلب نصوصها داخل ملفات اللعبة (assets) ولا تنترجم من هنا. استعمل وضع فوق الشاشة.";
        if (unreal) return "لعبة Unreal: النصوص داخل ملفات pak ولا تنترجم من هنا. استعمل وضع فوق الشاشة.";
        if (flutter) return "تطبيق Flutter: واجهته مرسومة داخل التطبيق، فقد يبقى أغلب نصه إنكليزي. استعمل وضع فوق الشاشة للباقي.";
        if (rn) return "تطبيق React Native: نصوصه داخل ملف JavaScript، فقد يبقى أغلبها. استعمل وضع فوق الشاشة للباقي.";
        if (godot) return "لعبة Godot: النصوص داخل ملف pck. استعمل وضع فوق الشاشة.";
        if (cocos) return "لعبة Cocos: غالباً نصوصها بملفات اللعبة، فجرّب وضع فوق الشاشة إذا بقي شي بالإنكليزي.";
        return null;
    }
}
