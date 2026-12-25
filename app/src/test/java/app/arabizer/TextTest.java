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
}
