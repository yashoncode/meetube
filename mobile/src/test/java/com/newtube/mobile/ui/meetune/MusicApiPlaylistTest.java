package com.newtube.mobile.ui.meetune;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;

import android.app.Application;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.ArrayList;
import java.util.List;

/** A long playlist's later pages: every track, in order, on the playlist's own shelf (issues #308, #699). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class MusicApiPlaylistTest {
    @Test
    public void laterPagesFollowTheFirstOnItsShelf() throws Exception {
        JSONObject response = playlist(rows("a", "b").put(next("t1")));
        List<String> asked = new ArrayList<>();
        MusicApi.restOfPlaylist(response, token -> {
            asked.add(token);
            return page("t1".equals(token) ? rows("c", "d").put(next("t2")) : rows("e"));
        });

        List<MusicApi.Shelf> shelves = MusicApi.shelves(response, "VLx");
        assertEquals("[t1, t2]", asked.toString());
        assertEquals("suggestions stay their own shelf", 2, shelves.size());
        assertEquals("[a, b, c, d, e]", ids(shelves.get(0)));
        assertEquals("[z]", ids(shelves.get(1)));
    }

    @Test
    public void stopsAtAnAnswerWithoutTracks() throws Exception {
        JSONObject response = playlist(rows("a").put(next("t1")));
        MusicApi.restOfPlaylist(response, token -> new JSONObject());
        assertEquals("[a]", ids(MusicApi.shelves(response, "VLx").get(0)));
    }

    @Test
    public void aCopyIsNotTheKeptPage() throws Exception {
        MusicApi.Shelf kept = MusicApi.shelves(playlist(rows("a")), "VLx").get(0);
        MusicApi.Shelf shown = kept.copy();
        assertEquals(ids(kept), ids(shown));
        assertNotSame(kept.items.get(0), shown.items.get(0));
        shown.items.get(0).saved = true;
        shown.items.clear();
        assertFalse(kept.items.get(0).saved);
    }

    /** Issue #719: a Library page kept for offline comes back as it was. */
    @Test
    public void aPageKeptOnThePhoneComesBackWhole() throws Exception {
        List<MusicApi.Shelf> shelves = MusicApi.shelves(playlist(rows("a", "b")), "VLx");
        List<MusicApi.Shelf> back = MeeTunePages.fromJson(new JSONArray(MeeTunePages.toJson(shelves).toString()));
        assertEquals(shelves.size(), back.size());
        assertEquals(ids(shelves.get(0)), ids(back.get(0)));
        assertEquals(shelves.get(0).title, back.get(0).title);
        assertEquals(shelves.get(0).items.get(0).title, back.get(0).items.get(0).title);
    }

    private static String ids(MusicApi.Shelf shelf) {
        List<String> ids = new ArrayList<>();
        for (MusicApi.Item item : shelf.items) ids.add(item.videoId);
        return ids.toString();
    }

    private static JSONObject playlist(JSONArray rows) throws Exception {
        return new JSONObject().put("contents", new JSONArray()
                .put(new JSONObject().put("musicPlaylistShelfRenderer", new JSONObject().put("contents", rows)))
                .put(new JSONObject().put("musicShelfRenderer", new JSONObject().put("contents", rows("z")))));
    }

    private static JSONObject page(JSONArray rows) throws Exception {
        return new JSONObject().put("onResponseReceivedActions", new JSONArray().put(new JSONObject()
                .put("appendContinuationItemsAction", new JSONObject().put("continuationItems", rows))));
    }

    private static JSONArray rows(String... ids) throws Exception {
        JSONArray rows = new JSONArray();
        for (String id : ids) {
            JSONObject title = new JSONObject().put("runs", new JSONArray().put(new JSONObject().put("text", "Song " + id)));
            rows.put(new JSONObject().put("musicResponsiveListItemRenderer", new JSONObject()
                    .put("flexColumns", new JSONArray().put(new JSONObject()
                            .put("musicResponsiveListItemFlexColumnRenderer", new JSONObject().put("text", title))))
                    .put("playlistItemData", new JSONObject().put("videoId", id))));
        }
        return rows;
    }

    private static JSONObject next(String token) throws Exception {
        return new JSONObject().put("continuationItemRenderer", new JSONObject().put("continuationEndpoint",
                new JSONObject().put("continuationCommand", new JSONObject().put("token", token))));
    }
}
