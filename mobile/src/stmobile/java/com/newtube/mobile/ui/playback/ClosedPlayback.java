package com.newtube.mobile.ui.playback;

import android.content.Context;
import android.net.ConnectivityManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants;
import com.liskovsoft.smartyoutubetv2.common.misc.NetPath;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData;
import com.newtube.mobile.car.CarMediaService;
import com.newtube.mobile.player.AudioEffects;
import com.newtube.mobile.ui.meetune.CarMusic;
import com.newtube.mobile.ui.meetune.MeeTune;

import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * What plays once the app is closed from Recents. Android destroys {@link MobilePlaybackActivity}
 * with the app, and its player goes with it, so {@link MobilePlaybackService} (still in the
 * foreground) carries on with this one: sound only, the same song from the same moment, then what
 * was queued after it. It ends when the app opens a player again. Main thread.
 */
final class ClosedPlayback implements Player.Listener {
    private static final long RETRY_MS = 5_000;

    final ExoPlayer player;
    /** Nothing of it is kept as watched. */
    final boolean incognito;
    private final Context mContext;
    /** One per item in the player, in its order. */
    private final List<Video> mVideos = new ArrayList<>();
    /** A MeeTune song started it: all that follows is music, and its radio goes on after the queue. */
    private final boolean mMusic;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final ExecutorService mWork = Executors.newSingleThreadExecutor();
    private final Runnable mRetry = this::retry;
    /** The item already given fresh links once after an error (-1: none). */
    private int mFreshIndex = -1;
    /** Since when the network has kept it from playing, or 0. */
    private long mStuckSinceMs;
    /** The song whose radio was last asked for. */
    @Nullable private String mRadioFor;
    private boolean mReleased;

    ClosedPlayback(Context context, Video video, List<Video> next, long positionMs, PlaybackParameters speed,
                   boolean incognito) {
        mContext = context.getApplicationContext();
        this.incognito = incognito;
        mMusic = MeeTune.isMusic(video);
        player = CarMediaService.soundPlayer(mContext);
        AudioEffects.follow(mContext, player);
        mVideos.add(video);
        player.setMediaItem(item(video), positionMs);
        player.setPlaybackParameters(speed);
        player.addListener(this);
        SleepTimer.attach(player, () -> player.setPlayWhenReady(false));
        applyMode();
        player.setPlayWhenReady(true);
        player.prepare();
        add(next);
    }

    Video current() {
        return mVideos.get(Math.min(player.getCurrentMediaItemIndex(), mVideos.size() - 1));
    }

    void release() {
        mReleased = true;
        SleepTimer.detach(player);
        mMain.removeCallbacksAndMessages(null);
        mWork.shutdownNow();
        player.release();
    }

    void next() {
        if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem();
            play();
        }
    }

    void previous() {
        player.seekToPrevious(); // past its first seconds: its start, as the app's own
        play();
    }

    /** Play pressed: a stuck one tries again now. */
    void play() {
        player.setPlayWhenReady(true);
        if (player.getPlaybackState() == Player.STATE_IDLE) {
            mStuckSinceMs = 0;
            mMain.removeCallbacks(mRetry);
            player.prepare();
        }
    }

    /** The play mode picked in the app, or from the notification since. */
    void applyMode() {
        int mode = MeeTune.isMusic(current()) ? MeeTune.playMode(mContext)
                : PlayerData.instance(mContext).getPlaybackMode();
        player.setRepeatMode(mode == PlayerConstants.PLAYBACK_MODE_ONE ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
        player.setShuffleModeEnabled(mode == PlayerConstants.PLAYBACK_MODE_SHUFFLE);
        player.setPauseAtEndOfMediaItems(SleepTimer.isEndOfVideo() || mode == PlayerConstants.PLAYBACK_MODE_PAUSE
                || mode == PlayerConstants.PLAYBACK_MODE_CLOSE);
        addRadio();
    }

    /** Queued behind: whether a song is whole on the phone is read from the disk, song by song. */
    private void add(List<Video> videos) {
        mWork.execute(() -> {
            List<MediaItem> items = new ArrayList<>();
            for (Video video : videos) {
                items.add(item(video));
            }
            mMain.post(() -> {
                if (mReleased) {
                    return;
                }
                Set<String> queued = new HashSet<>();
                for (Video video : mVideos) {
                    queued.add(video.videoId);
                }
                for (int i = 0; i < items.size(); i++) {
                    if (queued.add(videos.get(i).videoId)) {
                        mVideos.add(videos.get(i));
                        player.addMediaItem(items.get(i));
                    }
                }
                NetPath.log("closed playback queued=" + mVideos.size());
                addRadio();
            });
        });
    }

    /** Autoplay: the queue's last song goes on with its radio, as in the app. */
    private void addRadio() {
        String videoId = current().videoId;
        if (mReleased || !mMusic || player.hasNextMediaItem() || player.getPauseAtEndOfMediaItems()
                || player.getRepeatMode() != Player.REPEAT_MODE_OFF || videoId.equals(mRadioFor)) {
            return;
        }
        mRadioFor = videoId;
        mWork.execute(() -> {
            List<CarMusic.Row> rows;
            try {
                rows = CarMusic.radio(mContext, videoId);
            } catch (Exception e) {
                NetPath.log("closed playback radio failed " + e);
                mMain.post(() -> mRadioFor = null); // asked again when it next gets sound
                return;
            }
            mMain.post(() -> {
                if (mReleased) {
                    return;
                }
                List<Video> songs = new ArrayList<>();
                for (CarMusic.Row row : rows) {
                    if (row.videoId != null) {
                        songs.add(CarMusic.video(row));
                    }
                }
                if (!songs.isEmpty()) {
                    add(songs);
                }
            });
        });
    }

    private MediaItem item(Video video) {
        MediaItem.Builder item = new MediaItem.Builder().setMediaId("closed#" + video.videoId);
        String local = video.localUri != null ? video.localUri : CarMusic.cachedUri(mContext, video.videoId);
        return (local != null ? item.setUri(local) : item).build();
    }

    @Override
    public void onMediaItemTransition(@Nullable MediaItem item, int reason) {
        mFreshIndex = -1;
        Video video = current();
        if (mMusic || MeeTune.isMusic(video)) {
            MeeTune.keep(video);
            MeeTune.remember(mContext, video);
        }
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon() // the network it is on now
                .setMaxAudioBitrate(CarMusic.maxAudioBitrate(mContext)).build());
        addRadio();
    }

    @Override
    public void onPlaybackStateChanged(int state) {
        if (state == Player.STATE_READY) {
            mStuckSinceMs = 0;
            addRadio();
        }
    }

    @Override
    public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
        if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
            SleepTimer.onPausedAtEnd();
        }
    }

    /**
     * No network: tried again until it is back (the service keeps the phone awake as long). Refused
     * links are routine: once per song fresh ones, as in the car, then the next song.
     */
    @Override
    public void onPlayerError(@NonNull PlaybackException error) {
        int index = player.getCurrentMediaItemIndex();
        String videoId = current().videoId;
        boolean network = !online() || isNetwork(error);
        NetPath.log("closed playback error video=" + videoId + " code=" + error.getErrorCodeName() + " network=" + network);
        MediaItem item = player.getCurrentMediaItem();
        if (network) {
            retryLater();
        } else if (index != mFreshIndex && item != null && item.localConfiguration == null) {
            mFreshIndex = index;
            mWork.execute(() -> {
                CarMediaService.freshRoute(videoId);
                mMain.post(mRetry);
            });
        } else if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem();
            player.prepare();
        } else {
            player.setPlayWhenReady(false);
        }
    }

    private void retryLater() {
        long now = SystemClock.elapsedRealtime();
        if (mStuckSinceMs == 0) {
            mStuckSinceMs = now;
        }
        if (now - mStuckSinceMs < MobilePlaybackService.RECOVER_KEEP_MS) { // then only Play tries again
            mMain.removeCallbacks(mRetry);
            mMain.postDelayed(mRetry, RETRY_MS);
        }
    }

    private void retry() {
        if (mReleased || !player.getPlayWhenReady() || player.getPlaybackState() != Player.STATE_IDLE) {
            return; // paused while stuck: it waits for Play
        }
        if (online()) {
            player.prepare();
        } else {
            retryLater();
        }
    }

    private boolean online() {
        ConnectivityManager manager = mContext.getSystemService(ConnectivityManager.class);
        return manager == null || manager.getActiveNetwork() != null;
    }

    /** The connection failed, rather than the server saying no. */
    static boolean isNetwork(@Nullable Throwable error) {
        for (Throwable e = error; e != null; e = e.getCause()) {
            if (e instanceof HttpDataSource.InvalidResponseCodeException) {
                return false;
            }
            if (e instanceof HttpDataSource.HttpDataSourceException || e instanceof UnknownHostException
                    || e instanceof SocketException || e instanceof SocketTimeoutException) {
                return true;
            }
        }
        return false;
    }

    /** Whether closing the app hands what plays to this, or ends it as it always has. */
    static boolean playsOn(boolean playWhenReady, int state, boolean live, boolean shorts, boolean allowed) {
        // ponytail: a live stream still ends with the app; CarMediaSource plays none.
        return playWhenReady && state != Player.STATE_ENDED && !live && !shorts && allowed;
    }

    /** The setting for it: MeeTune's own for a song (issue #770), Background play for a video. */
    static boolean allowed(Context context, @Nullable Video video) {
        return MeeTune.isMusic(video) ? MeeTune.playClosed(context)
                : com.newtube.mobile.ui.settings.PlayerPages.backgroundPlay(context);
    }

    /** What follows {@code playing}: the queue, then for a song its Up next. */
    static List<Video> next(Video playing) {
        // ponytail: a video's playlist or suggestions don't follow it, only what the user queued.
        boolean music = MeeTune.isMusic(playing);
        List<Video> next = new ArrayList<>();
        List<Video> queued = Playlist.instance().getAllAfterCurrent();
        if (queued != null) {
            next.addAll(queued);
        }
        next.addAll(MeeTune.upNext(playing)); // empty for a video
        next.removeIf(video -> video == null || video.videoId == null || video.isLive
                || music && !MeeTune.isMusic(video));
        return next;
    }
}
