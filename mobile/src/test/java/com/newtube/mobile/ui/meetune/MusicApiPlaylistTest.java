package com.newtube.mobile.ui.meetune;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.Application;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.io.IOException;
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

    /** Issue #819: a podcast showed its first 20 episodes only; the rest come by the old kind of continuation. */
    @Test
    public void aPodcastsLaterEpisodesFollow() throws Exception {
        JSONObject response = new JSONObject().put("contents", new JSONObject().put("musicShelfRenderer",
                new JSONObject().put("contents", rows("a", "b")).put("continuations", more("t/1"))));
        List<String> asked = new ArrayList<>();
        MusicApi.restOfLibrary(response, (path, body) -> {
            asked.add(path);
            JSONObject rest = new JSONObject().put("contents", asked.size() == 1 ? rows("c", "d") : rows("e"));
            if (asked.size() == 1) rest.put("continuations", more("t2"));
            return new JSONObject().put("continuationContents", new JSONObject().put("musicShelfContinuation", rest));
        });
        assertEquals("[browse?ctoken=t%2F1&continuation=t%2F1&type=next, browse?ctoken=t2&continuation=t2&type=next]",
                asked.toString());
        assertEquals("[a, b, c, d, e]", ids(MusicApi.shelves(response, "MPSPx").get(0)));
    }

    private static JSONArray more(String token) throws Exception {
        return new JSONArray().put(new JSONObject().put("nextContinuationData", new JSONObject().put("continuation", token)));
    }

    /** One page of a long list refused: the songs before it still come, marked as not the whole list. */
    @Test
    public void aFailedPageKeepsTheTracksBeforeIt() throws Exception {
        JSONObject response = playlist(rows("a", "b").put(next("t1")));
        try {
            MusicApi.wholePlaylist(response, "VLLM", token -> {
                if ("t2".equals(token)) throw new MusicApi.HttpError(503);
                return page(rows("c", "d").put(next("t2")));
            });
            fail("a list cut short passed for a whole one");
        } catch (MusicApi.Partial e) {
            assertEquals("[a, b, c, d]", ids(e.shelves.get(0)));
        }
    }

    @Test
    public void aPageThatFailsOnceIsAskedAgain() throws Exception {
        JSONObject response = playlist(rows("a").put(next("t1")));
        int[] asked = {0};
        MusicApi.wholePlaylist(response, "VLLM", token -> {
            if (asked[0]++ == 0) throw new IOException("timeout");
            return page(rows("b"));
        });
        assertEquals(2, asked[0]);
        assertEquals("[a, b]", ids(MusicApi.shelves(response, "VLLM").get(0)));
    }

    @Test
    public void aListCutShortNeverHidesAFullerCopy() throws Exception {
        List<MusicApi.Shelf> saved = MusicApi.shelves(playlist(rows("a", "b", "c")), "VLLM");
        List<MusicApi.Shelf> came = MusicApi.shelves(playlist(rows("a", "b")), "VLLM");
        assertSame(saved, MusicApi.fuller(saved, came));
        assertSame(saved, MusicApi.fuller(came, saved));
        assertSame(came, MusicApi.fuller(null, came));
    }

    /** What YouTube Music answers for Liked Music when the sign-in has run out. */
    @Test
    public void likedMusicAskedAsNoOneIsNotAnEmptyList() throws Exception {
        JSONObject button = new JSONObject().put("buttonRenderer", new JSONObject().put("navigationEndpoint",
                new JSONObject().put("signInEndpoint", new JSONObject().put("hack", true))));
        JSONObject signedOut = new JSONObject().put("contents", new JSONObject().put("itemSectionRenderer",
                new JSONObject().put("contents", new JSONArray().put(new JSONObject()
                        .put("messageRenderer", new JSONObject().put("button", button))))));
        assertTrue(MusicApi.asksSignIn(signedOut));
        assertFalse(MusicApi.asksSignIn(playlist(rows("a"))));
        assertFalse("no likes yet", MusicApi.asksSignIn(new JSONObject().put("contents", new JSONObject())));
    }

    /** Issue #772: an artist's head has its Subscribe, and its state is not the top song's like. */
    @Test
    public void anArtistHeadKnowsWhetherItIsSubscribed() throws Exception {
        MusicApi.Item head = MusicApi.shelves(artist(true, "INDIFFERENT"), "UCx").get(0).items.get(0);
        assertEquals("UCx", head.subscribeId);
        assertTrue(head.saved);
        assertFalse(MusicApi.shelves(artist(false, "LIKE"), "UCx").get(0).items.get(0).saved);
    }

    private static JSONObject artist(boolean subscribed, String topSong) throws Exception {
        JSONObject like = new JSONObject().put("likeButtonRenderer", new JSONObject().put("likeStatus", topSong));
        JSONObject button = new JSONObject().put("channelId", "UCx").put("subscribed", subscribed);
        return new JSONObject().put("contents", new JSONArray().put(like))
                .put("header", new JSONObject().put("musicImmersiveHeaderRenderer", new JSONObject()
                        .put("title", new JSONObject().put("simpleText", "Artist"))
                        .put("subscriptionButton", new JSONObject().put("subscribeButtonRenderer", button))));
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
