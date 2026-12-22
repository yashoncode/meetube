package com.liskovsoft.smartyoutubetv2.common.app.models.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** A manually queued video must not replace the interrupted playlist's next item. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class PlaylistQueueContinuationTest {
    private Playlist playlist;

    @Before
    public void setUp() {
        playlist = Playlist.instance();
        playlist.clear();
    }

    @After
    public void tearDown() {
        playlist.clear();
    }

    private static Video video(String id, String playlistId) {
        Video video = new Video();
        video.videoId = id;
        video.playlistId = playlistId;
        return video;
    }

    private static MediaItem mediaItem(String id, String playlistId) {
        return SimpleMediaItem.from(video(id, playlistId));
    }

    /** What the player asks: the queue first, then the interrupted playlist. */
    private Video next() {
        Video queued = playlist.getNext();
        return queued != null ? queued : playlist.getQueueContinuation();
    }

    /** The Queue row and Autoplay off read these: a playlist to go back to is not a queued video. */
    @Test
    public void continuationIsNotPartOfTheQueue() {
        playQueuedAfterPlaylist();

        assertFalse(playlist.hasNext());
        assertNull(playlist.getNext());
        assertNull(playlist.getAllAfterCurrent());
        assertEquals("playlist-next", playlist.getQueueContinuation().videoId);
    }

    @Test
    public void heldPickWinsOverTheListOrder() {
        Video current = video("current", "PL1");
        current.nextMediaItem = mediaItem("playlist-next", "PL1");
        playlist.setCurrent(current);
        playlist.preserveCurrentNextForQueue();
        Video queued = video("manual-next", null);
        playlist.next(queued);
        assertTrue(playlist.isAtQueueContinuationSource());
        playlist.holdQueueContinuation(video("shuffled", "PL1"));
        playlist.setCurrent(queued);

        assertEquals("shuffled", next().videoId);
        playlist.setCurrent(next());
        assertNull(playlist.getQueueContinuation());
    }

    @Test
    public void aPickOfAnotherPlaylistIsNotHeld() {
        playQueuedAfterPlaylist();
        playlist.holdQueueContinuation(video("other", "PL2"));

        assertEquals("playlist-next", next().videoId);
    }

    private Video playQueuedAfterPlaylist() {
        Video current = video("current", "PL1");
        current.nextMediaItem = mediaItem("playlist-next", "PL1");
        playlist.setCurrent(current);
        playlist.preserveCurrentNextForQueue();
        Video queued = video("manual-next", null);
        playlist.next(queued);
        playlist.setCurrent(queued);
        return queued;
    }

    @Test
    public void playNextRunsBeforeTheInterruptedPlaylistEntry() {
        Video current = video("current", "PL1");
        current.nextMediaItem = mediaItem("playlist-next", "PL1");
        playlist.add(current);
        playlist.setCurrent(current);

        playlist.preserveCurrentNextForQueue();
        Video queued = video("manual-next", null);
        playlist.next(queued);

        assertEquals("manual-next", next().videoId);

        playlist.setCurrent(queued);
        assertEquals("playlist-next", next().videoId);

        Video continuation = next();
        playlist.setCurrent(continuation);
        assertEquals("playlist-next", playlist.getCurrent().videoId);
        assertNull(next());
    }

    @Test
    public void continuationCanArriveAfterTheManualQueueWasAdded() {
        Video current = video("current", "PL1");
        playlist.add(current);
        playlist.setCurrent(current);

        playlist.preserveCurrentNextForQueue();
        Video queued = video("manual-next", null);
        playlist.next(queued);
        playlist.setCurrent(queued);

        assertNull(next());

        // Suggestions metadata may still be in flight when the user taps Play next.
        current.nextMediaItem = mediaItem("late-playlist-next", "PL1");
        assertEquals("late-playlist-next", next().videoId);
    }

    @Test
    public void playlistContinuationStaysAfterAllManuallyQueuedItems() {
        Video current = video("current", "PL1");
        current.nextMediaItem = mediaItem("playlist-next", "PL1");
        playlist.add(current);
        playlist.setCurrent(current);
        playlist.preserveCurrentNextForQueue();

        Video playNext = video("play-next", "PL2");
        playlist.next(playNext);
        playlist.setCurrent(playNext);
        // A second action while this other-playlist item plays must not replace PL1's continuation.
        playlist.preserveCurrentNextForQueue();

        // An Add to queue action after Play next goes behind it, but ahead of the playlist.
        Video addToQueue = video("add-to-queue", null);
        playlist.add(addToQueue);
        assertEquals("add-to-queue", next().videoId);

        playlist.setCurrent(addToQueue);
        assertEquals("playlist-next", next().videoId);
    }

    @Test
    public void doesNotUseAnUnrelatedPlaylistAsTheContinuation() {
        Video current = video("current", "PL1");
        current.nextMediaItem = mediaItem("other-playlist-video", "PL2");
        playlist.add(current);
        playlist.setCurrent(current);
        playlist.preserveCurrentNextForQueue();

        Video queued = video("manual-next", null);
        playlist.next(queued);
        playlist.setCurrent(queued);

        assertNull(next());
    }

    @Test
    public void clearingTheQueueDropsItsSavedContinuation() {
        Video current = video("current", "PL1");
        current.nextMediaItem = mediaItem("playlist-next", "PL1");
        playlist.add(current);
        playlist.setCurrent(current);
        playlist.preserveCurrentNextForQueue();
        playlist.next(video("manual-next", null));

        playlist.clear();

        assertNull(next());
    }
}
