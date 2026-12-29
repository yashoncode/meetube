package com.liskovsoft.smartyoutubetv2.common.misc;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;

import java.util.function.Supplier;

/**
 * MEETUBE(profiles): what the profile in use goes without, for the code here that can't see the app's
 * Profiles. Set once at start and kept until the process ends; the defaults hide nothing.
 */
public final class ProfileLimits {
    /** Kids, Student: a Shorts link opens as an ordinary video, nothing is fetched for a Shorts tab. */
    public static volatile boolean sNoShorts;
    /** Student: no related videos, and nothing plays on after a video but its own playlist or queue. */
    public static volatile boolean sNoSuggestions;
    /** Kids: no live chat, a replayed one included. */
    public static volatile boolean sNoLiveChat;
    /** Kids with "Only channels I approve"; null otherwise. */
    @Nullable
    public static volatile Approval sApproval;

    /** Told by the app: which channels a grown-up approved. */
    public interface Approval {
        /** By id when there is one, else by name. False while the list is still loading. */
        boolean isApproved(@Nullable String channelId, @Nullable String name);

        /**
         * Whether {@code video} must not play now. Asks a grown-up, and runs {@code play} once the
         * channel is approved (or the list has loaded). Main thread.
         */
        boolean holds(@NonNull Video video, @NonNull Runnable play);

        /** Runs {@code then} once a grown-up typed the PIN. */
        void guard(@NonNull Runnable then);
    }

    /** The channel whose page is being filled: its cards don't name it. */
    private static final ThreadLocal<String> sPage = new ThreadLocal<>();

    private ProfileLimits() {
    }

    /** Whether a list of {@code groupType} leaves {@code video} out: its channel isn't approved, or can't be told. */
    public static boolean hides(@Nullable Video video, int groupType) {
        Approval approval = sApproval;
        if (approval == null || video == null || video.isChapter) {
            return false;
        }
        if (video.videoId == null) {
            // A channel stays in sight, so a grown-up can open and approve it; what a playlist holds is checked
            // when it opens, and the own ones name no channel.
            return video.playlistId != null && video.channelId != null && groupType != MediaGroup.TYPE_USER_PLAYLISTS
                    && !approval.isApproved(video.channelId, null);
        }
        if (video.channelId == null && sPage.get() != null) {
            if (!approval.isApproved(sPage.get(), null)) {
                return true;
            }
            video.channelId = sPage.get(); // known from here on: this card may be put in another list
            return false;
        }
        return !approval.isApproved(video.channelId, video.getAuthor());
    }

    /** Runs {@code fill} with the cards that name no channel taken as {@code channelId}'s own. */
    public static <T> T onPageOf(@Nullable String channelId, @NonNull Supplier<T> fill) {
        if (sApproval == null) {
            return fill.get();
        }
        sPage.set(channelId);
        try {
            return fill.get();
        } finally {
            sPage.remove();
        }
    }

    /** See {@link Approval#holds}. */
    public static boolean holds(@Nullable Video video, @NonNull Runnable play) {
        Approval approval = sApproval;
        return approval != null && video != null && video.channelId != null && approval.holds(video, play);
    }

    /** The same answer, without asking anybody. */
    public static boolean isHeld(@Nullable Video video) {
        Approval approval = sApproval;
        return approval != null && video != null && video.channelId != null && !approval.isApproved(video.channelId, null);
    }

    /** Around every subscribe and unsubscribe: there it approves a channel, so a grown-up does it. */
    public static void guardSubscribe(@NonNull Runnable then) {
        Approval approval = sApproval;
        if (approval != null) {
            approval.guard(then);
        } else {
            then.run();
        }
    }
}
