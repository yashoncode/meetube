package com.newtube.mobile.ui.meetune;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class SongFirstTest {
    private static MusicApi.Item item(String id, String title, String artist, String type) {
        MusicApi.Item item = new MusicApi.Item();
        item.videoId = id;
        item.title = title;
        item.artist = artist;
        item.videoType = type;
        return item;
    }

    @Test
    public void songGoesAboveItsMusicVideo() {
        MusicApi.Shelf top = new MusicApi.Shelf();
        top.top = true;
        top.items.add(item("omv", "Shape of You", "Ed Sheeran", "MUSIC_VIDEO_TYPE_OMV"));
        MusicApi.Shelf rest = new MusicApi.Shelf();
        rest.items.add(item("cover", "Shape of You", "Someone Else", "MUSIC_VIDEO_TYPE_ATV"));
        rest.items.add(item("atv", "Shape of You", "Ed Sheeran", "MUSIC_VIDEO_TYPE_ATV"));
        List<MusicApi.Shelf> shelves = new ArrayList<>();
        shelves.add(top);
        shelves.add(rest);
        MusicApi.songFirst(shelves);
        assertEquals("atv", top.items.get(0).videoId);
        assertEquals("omv", top.items.get(1).videoId);
        assertEquals(1, rest.items.size());
    }

    @Test
    public void songTopStaysPut() {
        MusicApi.Shelf top = new MusicApi.Shelf();
        top.top = true;
        top.items.add(item("atv", "Blinding Lights", "The Weeknd", "MUSIC_VIDEO_TYPE_ATV"));
        List<MusicApi.Shelf> shelves = new ArrayList<>();
        shelves.add(top);
        MusicApi.songFirst(shelves);
        assertEquals("atv", top.items.get(0).videoId);
    }
}
