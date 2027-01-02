package com.newtube.mobile.ui.meetune;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

public class MeeTuneTransferTest {
    @Test
    public void readsATableAndSplitsItByPlaylist() {
        List<MeeTuneTransfer.Source> lists = MeeTuneTransfer.parse("Track name,Artist name,Album,Playlist name,Duration (ms)\r\n"
                + "\"Hello, \"\"you\"\"\",\"A, B\",X,Road,215000\r\nSecond,C,Y,Gym,\r\nThird,D,Z,Road,1000\r\n", "file");
        assertEquals(2, lists.size());
        assertEquals("Road", lists.get(0).name);
        assertEquals(2, lists.get(0).tracks.size());
        MeeTuneSpotify.Track t = lists.get(0).tracks.get(0);
        assertEquals("Hello, \"you\"", t.title);
        assertEquals(Arrays.asList("A", "B"), t.artists);
        assertEquals(215_000, t.durationMs);
        assertFalse(t.loose);
        assertEquals(1, lists.get(1).tracks.size());
    }

    @Test
    public void readsM3uAndPlainLines() {
        List<MeeTuneTransfer.Source> m3u = MeeTuneTransfer.parse("#EXTM3U\n#EXTINF:215,JVKE - golden hour\n/music/a.mp3\n", "Mine");
        assertEquals("golden hour", m3u.get(0).tracks.get(0).title);
        assertEquals(Arrays.asList("JVKE"), m3u.get(0).tracks.get(0).artists);
        assertEquals(215_000, m3u.get(0).tracks.get(0).durationMs);

        List<MeeTuneTransfer.Source> lines = MeeTuneTransfer.parse("1. Queen - Bohemian Rhapsody\n\nnot a song\nABBA – SOS", "Old");
        assertEquals("Old", lines.get(0).name);
        assertEquals(2, lines.get(0).tracks.size());
        assertEquals(Arrays.asList("Queen"), lines.get(0).tracks.get(0).artists);
        assertTrue(lines.get(0).tracks.get(0).loose);
    }

    @Test
    public void refusesWhatIsNoSongList() {
        assertTrue(MeeTuneTransfer.parse("", "x").isEmpty());
        assertTrue(MeeTuneTransfer.parse("just some words\nand more", "x").isEmpty());
        assertTrue(MeeTuneTransfer.parse("PK\0\0 - zip", "x").isEmpty());
    }

    @Test
    public void readsTheFilesEncoding() {
        assertEquals("Ä - B", MeeTuneTransfer.text("\ufeffÄ - B".getBytes(StandardCharsets.UTF_16LE)));
        assertEquals("Ä - B", MeeTuneTransfer.text("\ufeffÄ - B".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void knowsThePlaylistLinks() {
        assertTrue(MeeTuneTransfer.isLink("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=x"));
        assertTrue(MeeTuneTransfer.isLink("https://music.apple.com/us/playlist/todays-hits/pl.f4d106fed2bd41149aaacabb233eb5eb"));
        assertTrue(MeeTuneTransfer.isLink("https://www.deezer.com/en/playlist/1313621735"));
        assertFalse(MeeTuneTransfer.isLink("https://open.spotify.com/track/123"));
        assertFalse(MeeTuneTransfer.isLink("https://evil.example/?https:/open.spotify.com"));
    }
}
