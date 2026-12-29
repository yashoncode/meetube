package com.newtube.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.misc.ProfileLimits;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** MEETUBE(profiles): what "Only channels I approve" lets through, and that nothing is held without it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = android.app.Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class ProfileLimitsTest {
    @After
    public void backToMain() {
        ProfileLimits.sApproval = null;
    }

    @Test
    public void nothingIsHiddenWithoutApproval() {
        assertFalse(ProfileLimits.hides(video("v", "UCother"), -1));
        assertFalse(ProfileLimits.isHeld(video("v", "UCother")));
        assertFalse(ProfileLimits.holds(video("v", "UCother"), () -> {}));
    }

    @Test
    public void onlyApprovedChannelsPass() {
        ProfileLimits.sApproval = new OnlyGood();
        assertFalse(ProfileLimits.hides(video("v", "UCgood"), -1));
        assertTrue(ProfileLimits.hides(video("v", "UCother"), -1));
        assertTrue(ProfileLimits.hides(video("v", null), -1)); // can't be told
        assertFalse(ProfileLimits.isHeld(video("v", "UCgood")));
        assertTrue(ProfileLimits.isHeld(video("v", "UCother")));
        assertFalse(ProfileLimits.hides(video(null, "UCother"), -1)); // a channel can be opened, to approve it
    }

    @Test
    public void cardsOfAChannelPageAreThatChannels() {
        ProfileLimits.sApproval = new OnlyGood();
        Video card = video("v", null);
        assertFalse(ProfileLimits.onPageOf("UCgood", () -> ProfileLimits.hides(card, -1)));
        assertEquals("UCgood", card.channelId);
        assertTrue(ProfileLimits.onPageOf("UCother", () -> ProfileLimits.hides(video("v", null), -1)));
        assertTrue(ProfileLimits.hides(video("v", null), -1)); // the page is forgotten after it
    }

    private static Video video(@Nullable String id, @Nullable String channelId) {
        Video video = new Video();
        video.videoId = id;
        video.channelId = channelId;
        return video;
    }

    private static final class OnlyGood implements ProfileLimits.Approval {
        @Override
        public boolean isApproved(@Nullable String channelId, @Nullable String name) {
            return "UCgood".equals(channelId);
        }

        @Override
        public boolean holds(@NonNull Video video, @NonNull Runnable play) {
            return !isApproved(video.channelId, null);
        }

        @Override
        public void guard(@NonNull Runnable then) {
            then.run();
        }
    }
}
