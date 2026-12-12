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

    @Test public void skipsNonUserText() {
        assertFalse(Text.isUserText("google_app_id", "1:2:android:ab"));
        assertFalse(Text.isUserText("site", "https://example.com"));
        assertFalse(Text.isUserText("cls", "com.example.Main"));
        assertFalse(Text.isUserText("hi", "مرحبا"));
        assertFalse(Text.isUserText("n", "%d"));
        assertTrue(Text.isUserText("start", "Start game"));
        assertTrue(Text.isUserText("jp", "開始"));
    }
}
