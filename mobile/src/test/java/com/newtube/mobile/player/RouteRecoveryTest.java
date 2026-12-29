package com.newtube.mobile.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.net.Uri;

import androidx.media3.common.C;
import androidx.media3.common.Timeline;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.source.LoadEventInfo;
import androidx.media3.exoplayer.source.MediaLoadData;
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId;

import com.liskovsoft.youtubeapi.videoinfo.V2.sources.PlaybackWallMemory;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.Collections;

/** Songs in the car and Home previews began again after one minute, for ever. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class RouteRecoveryTest {
    private static final DataSpec SPEC = new DataSpec(Uri.parse("https://r1.googlevideo.com/videoplayback"));

    @Test
    public void aFewTriesPerPlayThenItGivesUp() {
        RouteRecovery recovery = new RouteRecovery();
        for (int i = 0; i < RouteRecovery.MAX_TRIES; i++) {
            assertTrue(recovery.take("a"));
        }
        assertFalse(recovery.take("a"));
        assertTrue(recovery.take("b"));

        for (int i = 0; i < RouteRecovery.MAX_TRIES; i++) {
            recovery.take("a");
        }
        assertFalse(recovery.take("a"));
        recovery.onNewPlay(); // the same song on repeat
        assertTrue(recovery.take("a"));
    }

    @Test
    public void theWallIsSeenAlsoAfterAnotherSong() {
        RouteRecovery recovery = new RouteRecovery();
        served(recovery, "song 1", 0);
        served(recovery, "song 1", 170_000); // it played past the minute
        served(recovery, "song 2", 0); // loading ahead
        served(recovery, "song 2", 50_000);
        refused(recovery, "song 2", 60_001);
        assertEquals(PlaybackWallMemory.Signature.WALL, PlaybackWallMemory.classify(
                recovery.mRequests.forbiddenStartMs(), recovery.mRequests.lowestServedStartMs(),
                recovery.mRequests.highestServedStartMs()));
    }

    @Test
    public void repeatAllEndsOnceNoSongPlayed() {
        RouteRecovery recovery = new RouteRecovery();
        assertFalse(recovery.skip(1)); // a lone song is its own next one

        assertTrue(recovery.skip(3));
        recovery.onNewPlay(); // the skip's own transition
        assertTrue(recovery.skip(3));
        recovery.onNewPlay();
        assertFalse(recovery.skip(3));

        assertTrue(recovery.skip(3));
        recovery.onNewPlay();
        recovery.onNewPlay(); // that song ended by itself: counted afresh
        assertTrue(recovery.skip(3));
        recovery.onNewPlay();
        assertTrue(recovery.skip(3));
    }

    @Test
    public void aRefusalIsNotBlamedOnTheNextSong() {
        RouteRecovery recovery = new RouteRecovery();
        served(recovery, "song 1", 50_000);
        refused(recovery, "song 1", 60_001);
        // Skipped to song 2, whose first bytes (no media times) are refused.
        recovery.onLoadError(time("song 2"), new LoadEventInfo(1, SPEC, SPEC.uri, Collections.emptyMap(), 0, 0, 0),
                new MediaLoadData(C.DATA_TYPE_MEDIA_INITIALIZATION), new java.io.IOException(), false);
        assertTrue(recovery.mRequests.forbiddenStartMs() < 0);
    }

    private static void served(RouteRecovery recovery, String song, long startMs) {
        recovery.onLoadCompleted(time(song), new LoadEventInfo(1, SPEC, SPEC.uri, Collections.emptyMap(), 0, 0, 1_000),
                data(startMs));
    }

    private static void refused(RouteRecovery recovery, String song, long startMs) {
        recovery.onLoadError(time(song), new LoadEventInfo(1, SPEC, SPEC.uri, Collections.emptyMap(), 0, 0, 0),
                data(startMs), new HttpDataSource.InvalidResponseCodeException(403, "test", null,
                        Collections.emptyMap(), SPEC, new byte[0]), false);
    }

    private static MediaLoadData data(long startMs) {
        return new MediaLoadData(C.DATA_TYPE_MEDIA, C.TRACK_TYPE_AUDIO, null, C.SELECTION_REASON_UNKNOWN, null,
                startMs, startMs + 10_000);
    }

    private static AnalyticsListener.EventTime time(String song) {
        MediaPeriodId id = new MediaPeriodId(song);
        return new AnalyticsListener.EventTime(0, Timeline.EMPTY, 0, id, 0, Timeline.EMPTY, 0, id, 0, 0);
    }
}
