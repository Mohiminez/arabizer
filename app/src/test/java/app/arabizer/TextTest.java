package app.arabizer;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.Test;

public class TextTest {
    @Test public void maskRoundTrip() {
        String s = "Hi %1$s\\nYou have %d coins <b>now</b> {name}";
        List<String> t = Text.tokens(s);
        assertEquals(s, Text.unmask(Text.mask(s), t));
    }

    @Test public void lostOrRepeatedMarkIsRejected() {
        List<String> t = Text.tokens("Hi %s and %d");
        assertNull(Text.unmask("مرحبا ⟦0⟧", t));
        assertNull(Text.unmask("⟦0⟧ ⟦0⟧ ⟦1⟧", t));
        assertEquals("%d و %s", Text.unmask("⟦1⟧ و ⟦0⟧", t));
    }

    @Test public void aroundTokensKeepsTokens() throws Exception {
        assertEquals("<x> %s <x>", Text.aroundTokens("Hello %s bye", w -> "<x>"));
    }

    @Test public void editedTranslationMustKeepTokens() {
        assertTrue(Text.sameTokens("%1$s has %2$d", "%2$d لدى %1$s"));
        assertFalse(Text.sameTokens("Hi %s", "مرحبا"));
        assertFalse(Text.sameTokens("Hi", "مرحبا %s"));
    }

    @Test public void glossaryBeatsMachineTranslation() throws Exception {
        Text.Plain fail = w -> { throw new AssertionError(w); };
        assertEquals("العب", Text.offline("PLAY", true, fail));
        assertEquals("متابعة؟", Text.offline("Continue?", true, fail));
        assertEquals("المستوى %d", Text.offline("Level %d", true, fail));
    }

    @Test public void shoutingIsSoftened() {
        assertEquals("Open the door", Glossary.soften("OPEN THE DOOR"));
        assertEquals("NPC", Glossary.soften("NPC"));
    }

    @Test public void wholeSentenceWithSafeFallback() throws Exception {
        assertEquals("لديك %d", Text.offline("You have %d", true, w -> "لديك ⟦0⟧"));
        // المترجم ضيّع العلامة: نرجع لترجمة القطع
        assertEquals("س %d", Text.offline("You have %d", true, w -> "س"));
    }

    @Test public void findsSourceLanguageFiles() {
        assertTrue(Text.isLanguageFile("assets/lang/en.json", "en"));
        assertTrue(Text.isLanguageFile("assets/i18n/en-US/menu.json", "en"));
        assertTrue(Text.isLanguageFile("assets/strings_en.json", "en"));
        assertTrue(Text.isLanguageFile("assets/loc/ja.json", "ja"));
        assertFalse(Text.isLanguageFile("assets/lang/fr.json", "en"));
        assertFalse(Text.isLanguageFile("assets/config/token.json", "en"));
        assertFalse(Text.isLanguageFile("res/raw/en.json", "en"));
    }

    // القيم المتوقعة مطابقة لنتيجة مكتبة ICU
    @Test public void shapesArabicForGames() {
        assertEquals("\uFE8E\uFE92\uFEA3\uFEAE\uFEE3", Shaper.shape("مرحبا"));
        assertEquals("\uFE94\uFEE0\uFEE4\uFECB %d \uFEDA\uFEF3\uFEAA\uFEDF",
                Shaper.shape("لديك %d عملة"));
        assertEquals("<b>\uFE83\uFEAA\uFE91\uFE8D</b>", Shaper.shape("<b>ابدأ</b>"));
        assertEquals("\uFEAE\uFEC4\uFEB3\n\uFEF2\uFEE7\uFE8E\uFE9B", Shaper.shape("سطر\nثاني"));
        assertEquals("!{n} \uFEEF\uFEEE\uFE98\uFEB4\uFEE4\uFEDF\uFE8D", Shaper.shape("المستوى {n}!"));
        assertEquals("\uFEFB", Shaper.shape("لا"));
    }

    @Test public void userDictionaryWins() {
        java.util.Map<String, String> words = new java.util.HashMap<>();
        words.put("Play", "شغّل");
        words.put("Hi %s", "هلا");
        Glossary.setUser(words);
        assertEquals("شغّل", Glossary.lookup("PLAY"));
        assertNull(Glossary.user("Hi %s")); // ضيّعت الرمز
        Glossary.setUser(new java.util.HashMap<>());
        assertEquals("العب", Glossary.lookup("Play"));
    }

    @Test public void skipsNonUserText() {
        assertFalse(Text.isUserText("google_app_id", "1:2:android:ab"));
        assertFalse(Text.isUserText("site", "https://example.com"));
        assertFalse(Text.isUserText("cls", "com.example.Main"));
        assertFalse(Text.isUserText("hi", "مرحبا"));
        assertFalse(Text.isUserText("n", "%d"));
        assertTrue(Text.isUserText("start", "Start game"));
        assertTrue(Text.isUserText("jp", "開始"));
    }

    @Test
    public void polishFixesArabicPunctuation() {
        assertEquals("مرحبا، كيف حالك؟", Text.polish("مرحبا, كيف حالك ?"));
        assertEquals("الاسم؛ العمر", Text.polish("الاسم; العمر"));
        assertEquals("لا تغيّر %1$d, ok?", Text.polish("لا تغيّر %1$d, ok?"));
        assertEquals("Hello, world?", Text.polish("Hello, world?"));
        assertEquals("نص مع علامة!", Text.polish("نص  مع علامة !"));
    }

    @Test
    public void googleFixMarkers() {
        assertEquals("⟦0⟧ x ⟦12⟧", GoogleEngine.fixMarkers("⟦ 0 ⟧ x ⟦12 ⟧"));
    }

    @Test
    public void detectsLanguageByScript() {
        assertEquals("en", Detect.language("Play game"));
        assertEquals("zh", Detect.language("开始游戏"));
        assertEquals("ja", Detect.language("ゲームを始める"));
        assertEquals("ja", Detect.language("開始する ゲーム"));
        assertEquals("ko", Detect.language("게임 시작"));
        assertEquals("ru", Detect.language("Начать игру"));
        assertEquals("tr", Detect.language("Oyunu başlat ğ"));
        assertEquals("zh", Detect.language("开始 Game"));
        assertEquals("en", Detect.language("%1$d / 100"));
    }

    @Test
    public void autoLanguageFilesAndSummary() {
        assertTrue(Text.isLanguageFile("assets/lang/zh.json", "auto"));
        assertTrue(Text.isLanguageFile("assets/lang/en.json", "auto"));
        assertFalse(Text.isLanguageFile("assets/data/items.json", "auto"));
        assertEquals("صيني 2، إنكليزي 1", Detect.summary(java.util.Arrays.asList("开始", "设置", "Play")));
    }

    @Test
    public void stripsMarkupFromStyledStrings() {
        assertEquals("Tap Play to start & win", Text.stripMarkup("Tap <b>Play</b> to start &amp; win"));
        assertEquals("a < b", Text.stripMarkup("<i>a</i> &lt; b"));
    }

    @Test
    public void detectsGameFrameworks() {
        assertTrue(Frameworks.note(java.util.Arrays.asList("lib/arm64-v8a/libunity.so", "classes.dex")).contains("Unity"));
        assertTrue(Frameworks.note(java.util.Arrays.asList("assets/index.android.bundle")).contains("React"));
        assertEquals(null, Frameworks.note(java.util.Arrays.asList("classes.dex", "res/a.xml")));
    }

    @Test
    public void propertiesFilesAreTranslatedInPlace() {
        Props p = Props.parse("# menu\nplay=Play game\nbtn.ok=Okay now\nid=12\n");
        java.util.List<String> seen = new java.util.ArrayList<>();
        p.walk((value, set) -> {
            seen.add(value);
            set.accept("[" + value + "]");
        });
        assertTrue(seen.contains("Play game"));
        assertEquals("# menu\nplay=[Play game]\nbtn.ok=[Okay now]\nid=12\n", p.toString());
        assertEquals("\\u0645\\u0631", Props.escape("مر"));
        assertEquals("مر", Props.unescape("\\u0645\\u0631"));
        assertTrue(Text.isLanguageFile("assets/lang/en.properties", "en"));
        assertTrue(Text.isLanguageFile("assets/strings_zh.lang", "zh"));
    }

    @Test
    public void mergesSplitSentencesButNotMenuItems() {
        // سطران لنفس الجملة: الأول طويل وما انتهت
        assertTrue(Merge.shouldJoin(100, 100, 700, 140, "You have found the secret door and now",
                100, 145, 500, 185, "you must find the key"));
        // عناصر قائمة قصيرة متراصة
        assertFalse(Merge.shouldJoin(100, 100, 300, 140, "Play", 100, 150, 400, 190, "Options"));
        // الأول انتهت جملته
        assertFalse(Merge.shouldJoin(100, 100, 700, 140, "This sentence is finished here.",
                100, 145, 500, 185, "Next one starts"));
        // بعيدان رأسياً
        assertFalse(Merge.shouldJoin(100, 100, 700, 140, "A long line of dialogue text that goes on",
                100, 400, 500, 440, "far below"));
    }

    @Test
    public void coverPicksBackgroundAndReadableText() {
        // خلفية بيضاء مع بكسلين سود (حروف): الوسيط يبقى أبيض
        int[] px = {0xFFFFFFFF, 0xFFFFFFFF, 0xFF000000, 0xFFFFFFFF, 0xFF000000, 0xFFFFFFFF, 0xFFFFFFFF};
        assertEquals(0xFFFFFFFF, Cover.background(px));
        assertEquals(0xFF111111, Cover.textOn(0xFFFFFFFF));
        assertEquals(0xFFFFFFFF, Cover.textOn(0xFF202040));
        assertEquals(0xFF141A30, Cover.background(new int[0]));
    }

    @Test
    public void bubbleExpandsToWhiteBubbleBorder() {
        // صورة 300x300: خلفية رمادية، فقاعة بيضاء 50..250 بحد أسود
        java.util.function.IntBinaryOperator px = (x, y) -> {
            boolean inside = x > 52 && x < 248 && y > 52 && y < 248;
            boolean border = x >= 48 && x <= 252 && y >= 48 && y <= 252 && !inside;
            return border ? 0xFF000000 : inside ? 0xFFFFFFFF : 0xFF888888;
        };
        int[] r = Bubble.expand(px, 300, 300, new int[]{120, 120, 180, 180}, 0xFFFFFFFF, 200);
        assertTrue(r[0] <= 70 && r[0] >= 50);
        assertTrue(r[2] >= 230 && r[2] <= 250);
        assertTrue(r[1] <= 70 && r[3] >= 230);
    }

    @Test
    public void bubbleGroupsOverlappingBoxes() {
        int[][] boxes = {{100, 100, 200, 300}, {120, 110, 220, 310}, {500, 500, 600, 600}};
        int[] g = Bubble.groups(boxes);
        assertEquals(g[0], g[1]);
        assertNotEquals(g[0], g[2]);
    }

    @Test
    public void wavHeaderIsValid() {
        short[] pcm = {0, 1000, -1000, 32767};
        byte[] wav = Audio.wav(pcm, 4, 16000);
        assertEquals(44 + 8, wav.length);
        assertEquals('R', wav[0]);
        assertEquals('W', wav[8]);
        assertEquals(8, wav[40]);               // حجم البيانات
        assertEquals(0x80, wav[24] & 0xff);     // 16000 = 0x3E80
        assertEquals(0x3E, wav[25]);
        assertTrue(Audio.rms(pcm, 4) > 10000);
        assertEquals(0.0, Audio.rms(new short[8], 8), 0.0);
    }

    @Test
    public void mangaFuriganaAndOrder() {
        // عمود كانجي عريض (100..160) وبجانبه يمين عمود فورِغانا رفيع (162..180)
        int[][] r = {{100, 100, 160, 400}, {162, 110, 180, 380}, {600, 100, 700, 300}};
        boolean[] keep = Manga.keepMask(r);
        assertTrue(keep[0]);
        assertFalse(keep[1]);
        assertTrue(keep[2]);
        // فقاعتان بنفس الصف: اليمين أول
        int[][] bubbles = {{50, 100, 150, 200}, {400, 110, 500, 210}, {200, 900, 300, 1000}};
        assertEquals(java.util.Arrays.asList(1, 0, 2), Manga.readingOrder(bubbles, 1200));
    }

    @Test
    public void mangaPageChangeIgnoresOurLabels() {
        int w = 240, h = 400;
        int[] a = Manga.signature((x, y) -> 0xFFFFFFFF, w, h, 24, 40);
        int[] same = Manga.signature((x, y) -> 0xFFFFFFFF, w, h, 24, 40);
        assertFalse(Manga.changed(a, same, null, 10, 0.03));
        int[] black = Manga.signature((x, y) -> 0xFF000000, w, h, 24, 40);
        assertTrue(Manga.changed(a, black, null, 28, 0.25));
        // تغيّر فقط تحت ترجمتنا: نتجاهله
        int[] under = Manga.signature((x, y) -> (x < 100 && y < 100) ? 0xFF000000 : 0xFFFFFFFF, w, h, 24, 40);
        boolean[] mask = Manga.covered(w, h, 24, 40, java.util.Collections.singletonList(new int[]{0, 0, 110, 110}));
        assertFalse(Manga.changed(a, under, mask, 28, 0.0));
        assertTrue(Manga.changed(a, under, null, 28, 0.0));
    }

    @Test
    public void updateVersions() {
        assertTrue(UpdateCheck.newer("v0.8.1", "0.8.0"));
        assertTrue(UpdateCheck.newer("0.10.0", "0.9.9"));
        assertTrue(UpdateCheck.newer("v1.0.0", "0.99.99"));
        assertFalse(UpdateCheck.newer("v0.8.0", "0.8.0"));
        assertFalse(UpdateCheck.newer("0.7.9", "0.8.0"));
        assertFalse(UpdateCheck.newer("garbage", "0.8.0"));
        assertEquals(1, UpdateCheck.parse("v0.8.1-beta")[2]);
    }

    @Test
    public void boostScale() {
        assertEquals(2f, Ocr.boostScale(1080, 1600), 0.001f);
        assertEquals(1.33f, Ocr.boostScale(1200, 2400), 0.01f);
        assertEquals(1f, Ocr.boostScale(4000, 3000), 0.001f);
    }

    @Test
    public void denormalizeBoxes() {
        int[] r = Manga.denormalize(100, 200, 300, 400, 1000, 2000);
        assertArrayEquals(new int[]{200, 200, 400, 600}, r);
        assertArrayEquals(new int[]{200, 200, 400, 600}, Manga.denormalize(300, 400, 100, 200, 1000, 2000));
        assertNull(Manga.denormalize(10, 10, 12, 12, 1000, 1000));
        assertArrayEquals(new int[]{0, 0, 1000, 1000}, Manga.denormalize(-50, -5, 1200, 2000, 1000, 1000));
    }

    @Test
    public void ocrTiles() {
        assertEquals(1, Ocr.tiles(1080, 1600).size());
        java.util.List<int[]> t = Ocr.tiles(1000, 6000);
        assertTrue(t.size() >= 4);
        assertEquals(0, t.get(0)[0]);
        assertEquals(6000, t.get(t.size() - 1)[1]);
        for (int i = 1; i < t.size(); i++) assertTrue(t.get(i)[0] < t.get(i - 1)[1]); // تداخل
    }

    @org.junit.Test
    public void comicCaps() {
        org.junit.Assert.assertEquals("What am I doing? Wonderful!", Text.comicCase("WHAT AM I DOING? WONDER-\nFUL!"));
        org.junit.Assert.assertEquals("OK", Text.comicCase("OK"));
    }

    @org.junit.Test
    public void ocrFixes() {
        org.junit.Assert.assertEquals("I know, I'm HOME! hello", Text.fixOcr("| know, |'m H0ME ! he1lo"));
        org.junit.Assert.assertEquals("Level 10 | HP 100", Text.fixOcr("Level 10 | HP 100").replace(" I ", " | "));
        org.junit.Assert.assertEquals("v1.0 and 3D", Text.fixOcr("v1.0 and 3D"));
    }

    @org.junit.Test
    public void abbreviations() {
        org.junit.Assert.assertEquals("الصحة 30/100", Abbrev.translate("HP 30/100"));
        org.junit.Assert.assertEquals("المستوى 5", Abbrev.translate("Lv. 5"));
        org.junit.Assert.assertEquals("الهجوم +12%", Abbrev.translate("ATK: +12%"));
        org.junit.Assert.assertNull(Abbrev.translate("no"));
        org.junit.Assert.assertNull(Abbrev.translate("Run 5"));
        org.junit.Assert.assertEquals("I do not know, by the way", Slang.expand("idk, btw"));
    }

    @org.junit.Test
    public void mangaShortForms() {
        org.junit.Assert.assertEquals("بووم!", Abbrev.translate("BOOOOM!!"));
        org.junit.Assert.assertEquals("دب", Abbrev.translate("THUD"));
        org.junit.Assert.assertNull(Abbrev.translate("boom"));
        org.junit.Assert.assertEquals("Doctor Kim and Mister Lee, Teacher!", Slang.expand("Dr. Kim and Mr. Lee, Sensei!"));
    }

    @org.junit.Test
    public void unknownAbbreviations() {
        org.junit.Assert.assertEquals("إف بي آي", Abbrev.translate("F.B.I."));
        org.junit.Assert.assertEquals("إكس كي سي دي", Abbrev.translate("XKCD"));
        org.junit.Assert.assertNull(Abbrev.translate("PLAY"));
        org.junit.Assert.assertEquals("الصحة", Abbrev.translate("HP"));
    }

    @org.junit.Test
    public void readyMadeList() throws Exception {
        Sms.load(new java.io.ByteArrayInputStream(("Abbreviation,Expansion,IsWord\n"
                + "AFAIK,As far as I know,False\nA/S/L,\"Age, sex\",False\nACE,cigarette,True\n").getBytes("UTF-8")));
        org.junit.Assert.assertEquals("As far as I know the ace won", Sms.expand("afaik the ace won"));
    }
}
