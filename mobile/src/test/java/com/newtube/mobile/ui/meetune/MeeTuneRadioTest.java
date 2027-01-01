package com.newtube.mobile.ui.meetune;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class MeeTuneRadioTest {
    private static MusicApi.Item item(String id, String title, String artist) {
        MusicApi.Item item = new MusicApi.Item();
        item.videoId = id;
        item.title = title;
        item.artist = artist;
        return item;
    }

    private static String ids(List<MusicApi.Item> items) {
        StringBuilder ids = new StringBuilder();
        for (MusicApi.Item item : items) ids.append(item.videoId).append(' ');
        return ids.toString().trim();
    }

    @Test
    public void sameSongUnderAnotherIdIsNotNew() {
        Set<String> known = new HashSet<>(Arrays.asList("a", MeeTuneRadio.key("Halo", "Beyoncé")));
        List<MusicApi.Item> songs = Arrays.asList(item("a", "One", "X"), item("b", "Halo (Official Video)", "Beyoncé"),
                item("c", "Two", "X"), item("c2", "Two", "X"), item("d", "Three", "X"), item("e", "Two (Remastered)", "X"));
        assertEquals("c c2 d", ids(MeeTuneRadio.fresh(songs, known))); // c2, right after c, is its video
        assertEquals("", ids(MeeTuneRadio.fresh(songs, known)));
    }

    @Test
    public void rowLeavesOutEditsAndOneArtistsFlood() {
        List<MusicApi.Item> songs = Arrays.asList(item("cover", "Halo (Cover)", "Someone"), item("b1", "Listen", "Beyoncé"),
                item("b2", "Love On Top", "Beyoncé"), item("r1", "Umbrella", "Rihanna"), item("r2", "Diamonds", "Rihanna"),
                item("r3", "Work", "Rihanna"), item("k", "Roar", "Katy Perry"));
        assertEquals("b1 r1 r2 k", ids(MeeTuneRadio.capped(item("s", "Halo", "Beyoncé"), songs, 4)));
        assertEquals("b1 r1 r2 k b2 r3", ids(MeeTuneRadio.capped(item("s", "Halo", "Beyoncé"), songs, 9)));
    }

    @Test
    public void songMoreSeedsLeadToComesFirst() {
        Map<List<MusicApi.Item>, Float> lists = new LinkedHashMap<>();
        lists.put(Arrays.asList(item("a", "A", "1"), item("both", "B", "2"), item("heard", "H", "3")), 100f);
        lists.put(Arrays.asList(item("c", "C", "4"), item("both", "B", "2")), 90f);
        List<MusicApi.Item> out = MeeTuneRadio.blend(lists, Collections.emptyMap(), Collections.singleton("heard"), new Random(1));
        assertEquals("both a c", ids(out));
    }

    @Test
    public void seedsAreTheLateSongsThenTheArtistsPlayedMost() {
        List<MusicApi.Item> history = new ArrayList<>();
        for (int i = 0; i < 10; i++) history.add(item("n" + i, "New " + i, "Late"));
        for (int i = 0; i < 20; i++) history.add(item("f" + i, "Song " + i, "Favourite"));
        history.add(item("once", "Once", "Other"));
        Map<String, Float> taste = MeeTuneRadio.taste(history);
        assertTrue(taste.get("favourite") > taste.get("other"));
        Map<MusicApi.Item, Float> seeds = MeeTuneRadio.seeds(history, taste, new Random(1));
        assertEquals(3, seeds.size()); // one an artist
        assertEquals("Late", seeds.keySet().iterator().next().artist);
    }

    @Test
    public void queueSaysHowItGoesOn() throws Exception {
        MusicApi.Queue queue = MusicApi.queue(new JSONObject("{\"contents\":{\"playlistPanelRenderer\":{\"contents\":["
                + "{\"playlistPanelVideoRenderer\":{\"videoId\":\"a\",\"title\":{\"runs\":[{\"text\":\"A\"}]}}},"
                + "{\"playlistPanelVideoRenderer\":{\"videoId\":\"gone\",\"unplayableText\":{},\"title\":{\"runs\":[{\"text\":\"G\"}]}}},"
                + "{\"automixPreviewVideoRenderer\":{\"content\":{\"automixPlaylistVideoRenderer\":{\"navigationEndpoint\":"
                + "{\"watchPlaylistEndpoint\":{\"playlistId\":\"RDAMVMa\"}}}}}}],"
                + "\"continuations\":[{\"nextRadioContinuationData\":{\"continuation\":\"T\"}}]}}}"), "RDx");
        assertEquals("a", ids(queue.songs));
        assertEquals("T", queue.token);
        assertEquals("RDAMVMa", queue.automix);
    }
}
