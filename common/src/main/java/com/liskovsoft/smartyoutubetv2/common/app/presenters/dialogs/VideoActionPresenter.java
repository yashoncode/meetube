package com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs;

import android.content.Context;

import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelUploadsPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SearchPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.base.BasePresenter;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.common.utils.LoadingManager;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class VideoActionPresenter extends BasePresenter<Void> {
    private static final String TAG = VideoActionPresenter.class.getSimpleName();
    // The mix kinds that end with their first video's id. Artist mixes (RDEM) and the bare RDMM name none.
    private static final Pattern MIX_SEED = Pattern.compile("^RD(?:MM|AMVM|GMEM[\\w-]{22}VM)?([\\w-]{11})$");
    private static final Pattern IMAGE_VIDEO = Pattern.compile("/vi(?:_webp)?/([\\w-]{11})/");

    /**
     * NEWTUBE(same-video-tap): the phone's way back to a player that already plays the tapped
     * video (PiP window or in-app mini player): expand it instead of opening the video again.
     */
    public interface PlayingReturn {
        /** True when the tap was answered by bringing the playing player back. */
        boolean bringToFront(Video tapped);
    }

    /** Set once from the phone's Application; the TV flavors never set it (every tap opens). */
    private static volatile PlayingReturn sPlayingReturn;

    public static void setPlayingReturn(PlayingReturn playingReturn) {
        sPlayingReturn = playingReturn;
    }

    private VideoActionPresenter(Context context) {
        super(context);
    }

    public static VideoActionPresenter instance(Context context) {
        return new VideoActionPresenter(context);
    }

    public void apply(Video item) {
        if (item == null) {
            return;
        }

        // MEETUBE(issue #743): a Mix has no page of its own, play it from its first video
        if (!item.hasVideo() || item.isBadgePlaylistInChannel()) {
            String seed = firstMixVideoId(item);
            if (seed != null) {
                Video mix = Video.from(seed);
                mix.playlistId = mixId(item);
                mix.title = item.title;
                mix.cardImageUrl = item.cardImageUrl;
                mix.bgImageUrl = item.bgImageUrl;
                item = mix;
            }
        }

        // Show playlist contents in channel instead of instant playback
        if (item.hasVideo() && !item.isBadgePlaylistInChannel()) {
            PlayingReturn playingReturn = sPlayingReturn;
            if (playingReturn != null && playingReturn.bringToFront(item)) {
                return;
            }
            PlaybackPresenter.instance(getContext()).openVideo(item);
        } else if (item.hasChannel() || (item.belongsToChannelUploads() && item.hasNestedItems())) {
            MediaServiceManager.chooseChannelPresenter(getContext(), item);
        } else if (item.hasPlaylist() || item.hasNestedItems()) {
            if (item.belongsToMusic()) {
                startFistPlaylistItem(item);
            } else {
                ChannelUploadsPresenter.instance(getContext()).openChannel(item);
            }
        } else if (item.isChapter) {
            PlaybackPresenter.instance(getContext()).setPosition(item.startTimeMs);
        } else if (item.searchQuery != null ) {
            SearchPresenter.instance(getContext()).onSearch(item.searchQuery);
        } else {
            MessageHelpers.showMessage(getContext(), "Video item doesn't contain needed data!");
        }
    }

    /** The first video of the Mix this card stands for, or null when it is no Mix or names no video. */
    static String firstMixVideoId(Video item) {
        String id = mixId(item);
        if (id == null) {
            return null;
        }
        Matcher seed = MIX_SEED.matcher(id);
        if (seed.find()) {
            return seed.group(1);
        }
        Matcher image = IMAGE_VIDEO.matcher(item.cardImageUrl != null ? item.cardImageUrl : "");
        return image.find() ? image.group(1) : null;
    }

    private static String mixId(Video item) {
        String id = item.playlistId;
        if (id == null && item.channelId != null && item.channelId.startsWith("VL")) {
            id = item.channelId.substring(2);
        }
        // RDCLAK5uy_ and its kind are real playlists with a page
        return id != null && id.startsWith("RD") && !id.startsWith("RDCLAK") && !id.contains("AK5uy_") ? id : null;
    }

    private void startFistPlaylistItem(Video item) {
        LoadingManager.showLoading(getContext(), true);
        ChannelUploadsPresenter.instance(getContext()).obtainGroup(item, mediaGroup -> {
            LoadingManager.showLoading(getContext(), false);
            if (!mediaGroup.isEmpty()) {
                PlaybackPresenter.instance(getContext()).openVideo(Video.from(mediaGroup.getMediaItems().get(0)));
            }
        },
        e -> LoadingManager.showLoading(getContext(), false),
        () -> LoadingManager.showLoading(getContext(), false));
    }
}
