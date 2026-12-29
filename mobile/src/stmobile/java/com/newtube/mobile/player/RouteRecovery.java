package com.newtube.mobile.player;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.source.LoadEventInfo;
import androidx.media3.exoplayer.source.MediaLoadData;

import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;
import com.liskovsoft.youtubeapi.videoinfo.V2.VideoInfoService;

import java.io.IOException;

/**
 * Fresh links after an error, for the players beside the main one: the car's, the closed app's and
 * the Home previews'. Add it to the player as an analytics listener: it tells the wall memory what
 * was refused, as ErrorFixerController does for the main player. Without that nobody learned that
 * googlevideo refuses a source past one minute, and every next song met the same wall.
 */
@UnstableApi
public final class RouteRecovery implements AnalyticsListener {
    /** Fresh links per play of a video: sources can refuse it past a minute, or have no usable files, in turn. */
    static final int MAX_TRIES = 5;

    final MediaRequestLedger mRequests = new MediaRequestLedger();
    @Nullable private Object mPeriod;
    @Nullable private String mVideoId;
    private int mTries;
    private int mSkipped;
    private boolean mSkipping;

    /** Whether {@code videoId} may be given fresh links (again); counts this one. Main thread. */
    public boolean take(@NonNull String videoId) {
        if (!videoId.equals(mVideoId)) {
            mVideoId = videoId;
            mTries = 0;
        }
        return mTries++ < MAX_TRIES;
    }

    /**
     * Whether to skip to the next song of a queue of {@code songs}, this one being given up. False once
     * none of them played: with Repeat all the queue has no end, and a lone song is its own next one.
     */
    public boolean skip(int songs) {
        mSkipping = ++mSkipped < songs;
        if (!mSkipping) {
            onNewPlay(); // Play tries it all again
        }
        return mSkipping;
    }

    /** Another play begins, also of the same video. Main thread. */
    public void onNewPlay() {
        mVideoId = null;
        if (!mSkipping) {
            mSkipped = 0;
        }
        mSkipping = false;
    }

    /** Blocking: the next /player answer for a video that failed with {@code error} comes from another client. */
    public void freshRoute(@NonNull String videoId, @Nullable Throwable error) {
        VideoInfoService service = VideoInfoService.instance();
        service.anchorRouteToVideo(videoId);
        boolean refused = MediaRequestLedger.isForbidden(error);
        if (refused) { // a weak signal is not the source's fault
            service.markCurrentPlaybackRouteForbidden();
        }
        if (refused && mRequests.forbiddenStartMs() >= 0) {
            service.notePlaybackMedia403(videoId, mRequests.forbiddenStartMs(),
                    mRequests.lowestServedStartMs(), mRequests.highestServedStartMs());
        }
        mRequests.reset(); // the new answer starts clean
        YouTubeServiceManager.instance().applyNoPlaybackFix();
    }

    @Override
    public void onLoadCompleted(@NonNull EventTime time, @NonNull LoadEventInfo info, @NonNull MediaLoadData data) {
        if (isMedia(time, data) && info.bytesLoaded > 0) {
            mRequests.onServed(data.mediaStartTimeMs);
        }
    }

    @Override
    public void onLoadError(@NonNull EventTime time, @NonNull LoadEventInfo info, @NonNull MediaLoadData data,
            @NonNull IOException error, boolean wasCanceled) {
        if (isMedia(time, data) && MediaRequestLedger.isForbidden(error)) {
            mRequests.onForbidden(data.mediaStartTimeMs);
        }
    }

    private boolean isMedia(EventTime time, MediaLoadData data) {
        if (time.mediaPeriodId == null) {
            return false;
        }
        if (!time.mediaPeriodId.periodUid.equals(mPeriod)) { // the next song of the queue, loading ahead
            mPeriod = time.mediaPeriodId.periodUid;
            mRequests.reset();
        }
        return data.dataType == C.DATA_TYPE_MEDIA && data.mediaStartTimeMs != C.TIME_UNSET;
    }
}
