package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.Arrays;

@RunWith(RobolectricTestRunner.class) // org.json and spans are Android's
@Config(sdk = 34, application = android.app.Application.class) // not the whole app
@ConscryptMode(ConscryptMode.Mode.OFF) // its native library is not there on Windows
public class LastwaveTest {
    private static final String JSON = "{\"durationMs\":200000,\"syncType\":\"word\",\"lines\":["
            + "{\"start\":1000,\"end\":2000,\"text\":\"one more\",\"isBg\":false,"
            + "\"words\":[{\"text\":\"one \",\"start\":1000},{\"text\":\"more\",\"start\":1400}]},"
            + "{\"start\":1500,\"end\":2000,\"text\":\"echo\",\"isBg\":true,\"words\":[{\"text\":\"echo\",\"start\":1600}]},"
            + "{\"start\":9000,\"end\":10000,\"text\":\"two\"},{\"start\":11000,\"text\":\" \"}]}";

    @Test
    public void readsLinesBackingVocalsAndBreaks() throws Exception {
        Lyrics lyrics = LyricsSources.parseLastwave(JSON, new LyricsSources.Query("t", "a", 201, null));
        assertEquals(Arrays.asList("one more (echo)", "two"), lyrics.lines);
        assertArrayEquals(new long[] {1000, 9000}, lyrics.times);
        assertArrayEquals(new long[] {2000}, lyrics.breaks);
    }

    @Test
    public void wordsLightAsTheyAreSung() throws Exception {
        Lyrics lyrics = LyricsSources.parseLastwave(JSON, new LyricsSources.Query("t", "a", 201, null));
        assertEquals("", lit(lyrics.sung(0, 999, 0xFFFFFFFF, false)));
        assertEquals("o", lit(lyrics.sung(0, 1000, 0xFFFFFFFF, false))); // letter by letter till the next word
        assertEquals("on", lit(lyrics.sung(0, 1300, 0xFFFFFFFF, false)));
        assertEquals("one|mo|e", lit(lyrics.sung(0, 1700, 0xFFFFFFFF, false))); // the last ones till the line ends
        assertEquals("one|more|echo", lit(lyrics.sung(0, 2000, 0xFFFFFFFF, false)));
        assertEquals(133, lyrics.nextWordIn(0, 1000)); // its next letter
        assertEquals(1000, lyrics.nextWordIn(0, 0)); // the first word
        assertEquals(-1, lyrics.nextWordIn(0, 2000));
        assertNull(lyrics.sung(1, 9500, 0xFFFFFFFF, false)); // a line without word timing lights whole
    }

    @Test
    public void sortsOutOfOrderLinesWithoutSeparatingWordTimings() throws Exception {
        String json = "{\"durationMs\":200000,\"lines\":["
                + "{\"start\":9000,\"end\":10000,\"text\":\"later\","
                + "\"words\":[{\"text\":\"later\",\"start\":9000}]},"
                + "{\"start\":1000,\"end\":2000,\"text\":\"earlier\","
                + "\"words\":[{\"text\":\"earlier\",\"start\":1000}]}]}";
        Lyrics lyrics = LyricsSources.parseLastwave(json, new LyricsSources.Query("t", "a", 201, null));

        assertEquals(Arrays.asList("earlier", "later"), lyrics.lines);
        assertArrayEquals(new long[] {1000, 9000}, lyrics.times);
        assertEquals("ear", lit(lyrics.sung(0, 1500, 0xFFFFFFFF, false)));
        assertEquals("la", lit(lyrics.sung(1, 9500, 0xFFFFFFFF, false)));
    }

    @Test
    public void anotherRecordingsLengthKeepsTheWordsUntimed() throws Exception {
        Lyrics lyrics = LyricsSources.parseLastwave(JSON, new LyricsSources.Query("t", "a", 260, null));
        assertNull(lyrics.times);
        assertNull(lyrics.words);
    }

    /** The lit stretches of a line, in order, joined by "|". */
    private static String lit(CharSequence line) {
        Spanned spanned = (Spanned) line;
        StringBuilder out = new StringBuilder();
        for (ForegroundColorSpan span : spanned.getSpans(0, line.length(), ForegroundColorSpan.class)) {
            out.append(out.length() > 0 ? "|" : "").append(line.subSequence(spanned.getSpanStart(span), spanned.getSpanEnd(span)));
        }
        return out.toString();
    }
}
