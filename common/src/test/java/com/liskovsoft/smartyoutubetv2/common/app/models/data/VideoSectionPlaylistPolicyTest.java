package com.liskovsoft.smartyoutubetv2.common.app.models.data;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.Arrays;

/** The current-section playlist guard is phone-specific; TV keeps its D-pad queue behavior. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class VideoSectionPlaylistPolicyTest {
    @Test
    public void historyRemainsAQueueOnTvButNotOnThePhone() {
        Video current = video("history-current", null);
        Video next = video("history-next", null);
        VideoGroup history = VideoGroup.from(Arrays.asList(current, next));
        history.setType(MediaGroup.TYPE_HISTORY);

        assertTrue(Video.shouldUseSectionPlaylist(true, false, current));
        assertFalse(Video.shouldUseSectionPlaylist(true, true, current));
    }

    @Test
    public void watchLaterPlaylistRemainsEligibleOnBothPlatforms() {
        Video current = video("watch-later-current", "WL");
        Video next = video("watch-later-next", "WL");
        VideoGroup watchLater = VideoGroup.from(Arrays.asList(current, next));
        watchLater.setType(MediaGroup.TYPE_CHANNEL_UPLOADS);

        assertTrue(Video.shouldUseSectionPlaylist(true, false, current));
        assertTrue(Video.shouldUseSectionPlaylist(true, true, current));
    }

    @Test
    public void ordinaryFeedRowsRemainPhoneSuggestionsButKeepTheTvBehavior() {
        Video current = video("home-current", null);
        Video next = video("home-next", null);
        VideoGroup home = VideoGroup.from(Arrays.asList(current, next));
        home.setType(MediaGroup.TYPE_HOME);

        assertTrue(Video.shouldUseSectionPlaylist(true, false, current));
        assertFalse(Video.shouldUseSectionPlaylist(true, true, current));
    }

    @Test
    public void explicitSectionPlaylistPreferenceStillAppliesOnBothPlatforms() {
        Video current = video("history-current", null);
        Video next = video("history-next", null);
        VideoGroup history = VideoGroup.from(Arrays.asList(current, next));
        history.setType(MediaGroup.TYPE_HISTORY);

        assertFalse(Video.shouldUseSectionPlaylist(false, false, current));
        assertFalse(Video.shouldUseSectionPlaylist(false, true, current));
    }

    private static Video video(String id, String playlistId) {
        Video video = new Video();
        video.videoId = id;
        video.playlistId = playlistId;
        return video;
    }
}
