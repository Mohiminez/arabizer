package app.arabizer;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * قاموس مصطلحات الألعاب والتطبيقات (إنكليزي). الكلمات القصيرة أضعف نقطة
 * بالترجمة الآلية لأنها بلا سياق (Play تصير "مسرحية")، فنترجمها من هنا.
 */
final class Glossary {
    private static final Map<String, String> WORDS = new HashMap<>();

    static {
        String data =
            // القوائم
            "play=العب;play now=العب الآن;play again=العب مرة أخرى;start=ابدأ;start game=ابدأ اللعبة;"
            + "new game=لعبة جديدة;continue=متابعة;resume=استئناف;pause=إيقاف مؤقت;paused=متوقف مؤقتاً;"
            + "restart=إعادة البدء;retry=أعد المحاولة;try again=حاول مرة أخرى;quit=خروج;exit=خروج;"
            + "quit game=الخروج من اللعبة;menu=القائمة;main menu=القائمة الرئيسية;home=الرئيسية;"
            + "back=رجوع;next=التالي;previous=السابق;skip=تخطي;done=تم;ok=موافق;okay=حسناً;yes=نعم;no=لا;"
            + "cancel=إلغاء;confirm=تأكيد;accept=قبول;decline=رفض;close=إغلاق;open=فتح;apply=تطبيق;"
            + "save=حفظ;load=تحميل;save game=حفظ اللعبة;load game=تحميل لعبة;delete=حذف;edit=تعديل;"
            // الإعدادات
            + "settings=الإعدادات;options=الخيارات;controls=التحكم;graphics=الرسوميات;audio=الصوت;"
            + "sound=الصوت;sounds=الأصوات;music=الموسيقى;sfx=المؤثرات;sound effects=المؤثرات الصوتية;"
            + "vibration=الاهتزاز;language=اللغة;quality=الجودة;low=منخفض;medium=متوسط;high=عالٍ;"
            + "on=تشغيل;off=إيقاف;sensitivity=الحساسية;brightness=السطوع;volume=مستوى الصوت;"
            + "notifications=الإشعارات;reset=إعادة ضبط;default=الافتراضي;help=المساعدة;about=حول;"
            + "credits=فريق العمل;tutorial=الشرح;support=الدعم;privacy policy=سياسة الخصوصية;"
            + "terms of service=شروط الخدمة;version=الإصدار;update=تحديث;download=تنزيل;"
            // اللعب
            + "level=المستوى;level up=ارتقيت مستوى;stage=المرحلة;chapter=الفصل;mission=المهمة;"
            + "missions=المهمات;quest=المهمة;quests=المهمات;objective=الهدف;score=النقاط;"
            + "high score=أعلى نتيجة;best=الأفضل;rank=الرتبة;ranking=التصنيف;leaderboard=لوحة المتصدرين;"
            + "achievements=الإنجازات;reward=المكافأة;rewards=المكافآت;daily reward=المكافأة اليومية;"
            + "claim=استلم;collect=اجمع;unlock=افتح;unlocked=مفتوح;locked=مقفل;upgrade=ترقية;"
            + "equip=تجهيز;equipped=مجهّز;inventory=المخزن;shop=المتجر;store=المتجر;buy=شراء;sell=بيع;"
            + "price=السعر;free=مجاني;coins=العملات;gems=الجواهر;gold=الذهب;energy=الطاقة;"
            + "health=الصحة;hp=الصحة;xp=الخبرة;exp=الخبرة;mana=المانا;attack=هجوم;defense=دفاع;"
            + "speed=السرعة;damage=الضرر;weapon=السلاح;weapons=الأسلحة;armor=الدرع;skill=المهارة;"
            + "skills=المهارات;character=الشخصية;characters=الشخصيات;player=اللاعب;players=اللاعبون;"
            + "enemy=العدو;boss=الزعيم;team=الفريق;clan=العشيرة;guild=النقابة;friends=الأصدقاء;"
            + "chat=الدردشة;online=متصل;offline=غير متصل;multiplayer=لعب جماعي;single player=لاعب واحد;"
            + "battle=معركة;fight=قاتل;match=مباراة;victory=انتصار;defeat=هزيمة;you win=فزت;"
            + "you lose=خسرت;winner=الفائز;game over=انتهت اللعبة;mission complete=اكتملت المهمة;"
            + "level complete=اكتمل المستوى;loading=جارٍ التحميل;connecting=جارٍ الاتصال;"
            + "please wait=يرجى الانتظار;tap to start=اضغط للبدء;tap to continue=اضغط للمتابعة;"
            // الحساب
            + "login=تسجيل الدخول;log in=تسجيل الدخول;sign in=تسجيل الدخول;sign up=إنشاء حساب;"
            + "logout=تسجيل الخروج;log out=تسجيل الخروج;account=الحساب;profile=الملف الشخصي;"
            + "password=كلمة المرور;username=اسم المستخدم;name=الاسم;email=البريد الإلكتروني;"
            + "search=بحث;share=مشاركة;send=إرسال;rate us=قيّمنا;more=المزيد;all=الكل;new=جديد;"
            + "error=خطأ;warning=تحذير;success=تم بنجاح;no internet connection=لا يوجد اتصال بالإنترنت;"
            // حوارات ومانغا وألعاب
            + "thank you=شكراً لك;thanks=شكراً;sorry=آسف;i'm sorry=أنا آسف;hello=مرحباً;hi=أهلاً;goodbye=وداعاً;wait=انتظر;stop=توقف;look out=احترس;watch out=انتبه;run=اهرب;what=ماذا;what the=ما هذا;why=لماذا;who are you=من أنت;no way=مستحيل;really=حقاً;come on=هيا;shut up=اخرس;let's go=هيا بنا;of course=بالطبع;i see=فهمت;i know=أعرف;i don't know=لا أعرف;damn=تباً;huh=هاه;hmm=همم;wow=واو;oh=أوه;are you ok=هل أنت بخير;are you okay=هل أنت بخير;new quest=مهمة جديدة;side quest=مهمة جانبية;main quest=المهمة الرئيسية;save point=نقطة حفظ;checkpoint=نقطة تفتيش;difficulty=الصعوبة;easy=سهل;normal=عادي;hard=صعب;stats=الإحصائيات;crafting=الصناعة;craft=اصنع;repair=إصلاح;use=استخدم;drop=ارمِ;talk=تحدّث;interact=تفاعل;jump=اقفز;reload=أعد التلقيم;aim=صوّب;shoot=أطلق;map=الخريطة;items=العناصر;key=المفتاح;log=السجل;mail=البريد;event=الحدث;events=الأحداث;offer=العرض;summon=استدعاء;heroes=الأبطال;hero=البطل;auto=تلقائي;claim all=استلم الكل;sold out=نفدت الكمية;max=الحد الأقصى";
        for (String pair : data.split(";")) {
            int at = pair.indexOf('=');
            WORDS.put(pair.substring(0, at), pair.substring(at + 1));
        }
    }

    private static volatile Map<String, String> mine = new HashMap<>();

    static void setUser(Map<String, String> entries) {
        Map<String, String> map = new HashMap<>();
        for (Map.Entry<String, String> e : entries.entrySet()) {
            map.put(e.getKey().trim().toLowerCase(Locale.ROOT), e.getValue());
        }
        mine = map;
    }

    /** ترجمة المستخدم للنص كاملاً، أو null. تنرفض إذا غيّرت رموز التنسيق. */
    static String user(String text) {
        String found = mine.get(text.trim().toLowerCase(Locale.ROOT));
        return found != null && Text.sameTokens(text, found) ? found : null;
    }

    /** يرجّع الترجمة مع علامة الترقيم الأخيرة، أو null. */
    static String lookup(String text) {
        String own = user(text);
        if (own != null) return own;
        String short_ = Abbrev.translate(text);
        if (short_ != null) return short_;
        int end = text.length();
        while (end > 0 && ":.!?…".indexOf(text.charAt(end - 1)) >= 0) end--;
        String found = WORDS.get(text.substring(0, end).trim().replaceAll("\\s+", " ")
                .toLowerCase(Locale.ROOT));
        return found == null ? null : found + text.substring(end).replace('?', '؟');
    }

    /** الحروف الكبيرة كلها تربك المترجم: "OPEN THE DOOR" تصير "Open the door". */
    static String soften(String text) {
        boolean shouting = text.equals(text.toUpperCase(Locale.ROOT))
                && !text.equals(text.toLowerCase(Locale.ROOT))
                && (text.length() > 4 || text.indexOf(' ') >= 0);
        if (!shouting) return text;
        return text.charAt(0) + text.substring(1).toLowerCase(Locale.ROOT);
    }
}
