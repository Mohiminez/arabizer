package app.arabizer;

import java.util.*;
import java.util.regex.*;

/** اختصارات الألعاب والتطبيقات: "HP +10" تصير "الصحة +10" بدون ما تروح للمترجم. */
final class Abbrev {
    private Abbrev() {}

    private static final Map<String, String> WORDS = new HashMap<>();

    static {
        String data = "HP=الصحة;MP=الطاقة السحرية;SP=نقاط المهارة;XP=الخبرة;EXP=الخبرة;LV=المستوى;LVL=المستوى;"
                + "ATK=الهجوم;DEF=الدفاع;SPD=السرعة;DMG=الضرر;STR=القوة;DEX=الرشاقة;INT=الذكاء;AGI=خفة الحركة;"
                + "VIT=الحيوية;LUK=الحظ;CRIT=ضربة حرجة;CD=وقت الانتظار;DPS=الضرر بالثانية;AOE=ضرر المنطقة;"
                + "NPC=شخصية غير لاعبة;PVP=لاعب ضد لاعب;PVE=لاعب ضد البيئة;AFK=بعيد عن اللعبة;GG=لعبة حلوة;"
                + "MVP=أفضل لاعب;KO=ضربة قاضية;VS=ضد;MAX=الحد الأقصى;MIN=الحد الأدنى;QTY=الكمية;NO=لا;"
                + "OK=حسناً;FAQ=الأسئلة الشائعة;ID=المعرّف;DLC=محتوى إضافي;VIP=عضوية مميزة;BGM=موسيقى الخلفية;"
                + "SFX=المؤثرات الصوتية;FPS=إطار بالثانية;ETA=الوقت المتوقع;ASAP=بأسرع وقت;FYI=للعلم";
        for (String pair : data.split(";")) {
            int at = pair.indexOf('=');
            WORDS.put(pair.substring(0, at), pair.substring(at + 1));
        }
    }

    // اختصار لحاله، أو وياه رقم: "Lv. 5" و"ATK: +12%" و"HP 30/100"
    private static final Pattern SHAPE =
            Pattern.compile("\\s*([A-Za-z]{2,4})\\.?(\\s*[:+\\-x]?\\s*[+\\-]?\\d[\\d,./%]*)?\\s*:?\\s*");

    // المؤثرات الصوتية: المفتاح بعد دمج الحروف المكررة ("BOOOM" تصير "BOM")
    private static final Map<String, String> SOUNDS = new HashMap<>();

    static {
        String data = "BOM=بووم;BANG=بانغ;BAM=بام;CRASH=تحطّم;SLAM=طاخ;THUD=دب;WHOSH=ووش;SWOSH=ووش;"
                + "CLICK=طقة;KNOCK=طق;SPLASH=طرطشة;GASP=شهقة;SIGH=تنهيدة;GRR=غرر;HA=ها;HAHA=هاها;"
                + "HMPH=همف;UGH=أف;SMACK=طراخ;RUMBLE=دمدمة;SNIF=شمشمة;GULP=بلع";
        for (String pair : data.split(";")) {
            int at = pair.indexOf('=');
            SOUNDS.put(pair.substring(0, at), pair.substring(at + 1));
        }
    }

    private static String sound(String text) {
        String word = text.trim().replaceAll("[!?.~…\\-]+$", "");
        if (word.isEmpty() || !word.matches("[A-Z]+")) return null;
        String found = SOUNDS.get(word);
        if (found == null) found = SOUNDS.get(word.replaceAll("(.)\\1+", "$1"));
        return found == null ? null : found + (text.trim().endsWith("!") ? "!" : "");
    }

    private static final String[] LETTERS = ("إيه بي سي دي إي إف جي إتش آي جيه كي إل إم "
            + "إن أو بي كيو آر إس تي يو في دبليو إكس واي زد").split(" ");

    /** اختصار مجهول وواضح (بنقاط "F.B.I." أو بدون حروف علة "XKCD"): نعرّب حروفه. */
    private static String spell(String text) {
        String word = text.trim();
        if (!word.matches("(?:[A-Z]\\.){2,6}") && !word.matches("[B-DF-HJ-NP-TV-XZ]{2,5}")) return null;
        StringBuilder out = new StringBuilder();
        for (char c : word.toCharArray()) {
            if (c == '.') continue;
            if (out.length() > 0) out.append(' ');
            out.append(LETTERS[c - 'A']);
        }
        return out.toString();
    }

    static String translate(String text) {
        String sfx = sound(text);
        if (sfx != null) return sfx;
        Matcher m = SHAPE.matcher(text);
        if (!m.matches()) return spell(text);
        String word = m.group(1);
        // حروف صغيرة بدون رقم غالباً كلمة عادية ("no", "min")، ما نلمسها
        boolean label = word.equals(word.toUpperCase(Locale.ROOT))
                || (m.group(2) != null && Character.isUpperCase(word.charAt(0)));
        String arabic = label ? WORDS.get(word.toUpperCase(Locale.ROOT)) : null;
        if (arabic == null) return spell(text);
        if (word.equals("NO") && m.group(2) != null) return null;
        return m.group(2) == null ? arabic : arabic + " " + m.group(2).replaceFirst("^\\s*:?\\s*", "");
    }
}
