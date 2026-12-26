package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import androidx.media3.extractor.metadata.id3.BinaryFrame;
import androidx.media3.extractor.metadata.id3.TextInformationFrame;
import androidx.media3.extractor.metadata.vorbis.VorbisComment;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;

public class LocalLyricsTest {
    private static byte[] sylt(Object... textsAndTimes) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[] {3, 'e', 'n', 'g', 2, 1, 0});
        for (int i = 0; i < textsAndTimes.length; i += 2) {
            out.write(((String) textsAndTimes[i]).getBytes(StandardCharsets.UTF_8));
            out.write(0);
            out.write(ByteBuffer.allocate(4).putInt((Integer) textsAndTimes[i + 1]).array());
        }
        return out.toByteArray();
    }

    @Test
    public void syncedId3IsReadByLineAndBySyllable() throws Exception {
        Lyrics lines = LocalLyrics.parse(LocalLyrics.lyrics(new BinaryFrame("SYLT", sylt("One", 1000, "Two", 62_500))), "", "", "");
        assertEquals(Arrays.asList("One", "Two"), lines.lines);
        assertArrayEquals(new long[] {1000, 62_500}, lines.times);
        lines = LocalLyrics.parse(LocalLyrics.lyrics(
                new BinaryFrame("SYLT", sylt("Hel", 1000, "lo", 1200, "\nWorld", 2000))), "", "", "");
        assertEquals(Arrays.asList("Hello", "World"), lines.lines);
        assertArrayEquals(new long[] {1000, 2000}, lines.times);
    }

    @Test
    public void unsyncedId3InUtf16HoldsLrc() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[] {1, 'e', 'n', 'g', -1, -2, 0, 0});
        out.write("[00:01.50]\u0BB5\u0BC0\u0BB0".getBytes(StandardCharsets.UTF_16));
        Lyrics lyrics = LocalLyrics.parse(LocalLyrics.lyrics(new BinaryFrame("USLT", out.toByteArray())), "", "", "");
        assertEquals(Collections.singletonList("\u0BB5\u0BC0\u0BB0"), lyrics.lines);
        assertArrayEquals(new long[] {1500}, lyrics.times);
    }

    @Test
    public void flacAndM4aTagsAndBrokenOnes() {
        assertEquals("a", LocalLyrics.lyrics(new VorbisComment("SYNCEDLYRICS", "a")));
        assertNull(LocalLyrics.lyrics(new VorbisComment("ARTIST", "a")));
        assertEquals("b", LocalLyrics.lyrics(new TextInformationFrame("USLT", null, Collections.singletonList("b"))));
        assertNull(LocalLyrics.lyrics(new BinaryFrame("SYLT", new byte[] {0, 1})));
        assertNull(LocalLyrics.lyrics(new BinaryFrame("USLT", new byte[] {1, 'e', 'n', 'g', 5})));
        assertNull(LocalLyrics.parse("just\nwords", "", "", "").times);
    }

    @Test
    public void lrcBesideTheSongIsFoundInAPickedFolder() {
        String primary = "/storage/emulated/0";
        assertEquals("primary:Music/a.lrc", LocalLyrics.documentId(primary + "/Music/a.lrc", primary));
        assertEquals("1A2B-3C4D:Music/x/a.lrc", LocalLyrics.documentId("/storage/1A2B-3C4D/Music/x/a.lrc", primary));
    }
}
