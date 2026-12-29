package com.newtube.mobile.ui.playback;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.os.Binder;
import android.os.Build;
import android.os.IBinder;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import androidx.media3.common.ForwardingPlayer;
import androidx.media3.common.Player;
import androidx.media3.common.Timeline;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerNotificationManager;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter;
import com.liskovsoft.smartyoutubetv2.common.utils.ClickbaitRemover;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * Lightweight foreground service that keeps audio playing when {@link MobilePlaybackActivity} is
 * backgrounded or the screen turns off, and drives the lock-screen / media notification.
 *
 * <p>It does NOT own a player - it reuses the single media3 {@link ExoPlayer} instance created by
 * {@link MobilePlaybackActivity} (handed over through {@link #attachPlayer}). Media3 has no
 * {@code MediaSessionConnector}, so this wires the live player to:
 * <ul>
 *   <li>a {@link MediaSessionCompat} synced by a small inline connector (transport callbacks
 *       routed to the player, prev/next to the reused {@link PlaybackPresenter} queue, playback
 *       state pushed on every player event), and</li>
 *   <li>a media3 {@link PlayerNotificationManager} whose notification listener promotes/demotes
 *       this service to/from the foreground so audio survives on API 34+. The player handed to it
 *       is wrapped in a {@link ForwardingPlayer} that always advertises prev/next and forwards
 *       them to the presenter's queue (our player only ever holds one MediaItem).</li>
 * </ul>
 *
 * <p>The service is bound + started by the Activity while it is in the foreground (the player is
 * created on a visible screen), so the FIRST {@code startForeground} is always reached from the
 * foreground. A RE-attach (engine restart while backgrounded, e.g. a network flap) must not forfeit
 * that grant: {@link #attachPlayer} suppresses the teardown that swapping players would otherwise
 * trigger, and {@code startForeground} is additionally guarded against
 * {@code ForegroundServiceStartNotAllowedException} (API 31+) - see the notification listener.
 * Closed from Recents while playing, the Activity takes its player with it and {@link #playOn} goes
 * on with one of the service's own. On real finish the Activity calls {@link #detachPlayer()} which clears the player (cancelling
 * the notification -> stopForeground) before the player itself is released.
 */
public class MobilePlaybackService extends Service {

    private static final String TAG = MobilePlaybackService.class.getSimpleName();

    public static final String CHANNEL_ID = "newtube_playback_channel";
    private static final int NOTIFICATION_ID = 41337;
    /** Cap the notification/lock-screen art at a sane size instead of decoding the full-res image. */
    // hqdefault is 480px wide; asking for 512 forced a much larger CDN rendition for a tiny icon.
    private static final int ART_SIZE_PX = 480;

    private static final long SESSION_ACTIONS = PlaybackStateCompat.ACTION_PLAY
            | PlaybackStateCompat.ACTION_PAUSE
            | PlaybackStateCompat.ACTION_PLAY_PAUSE
            | PlaybackStateCompat.ACTION_SEEK_TO
            | PlaybackStateCompat.ACTION_SKIP_TO_NEXT
            | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
            | PlaybackStateCompat.ACTION_STOP;
    private static final String ACTION_MEETUNE_LIKE = "meetune_toggle_like";
    private static final String ACTION_MEETUNE_UNLIKE = "meetune_toggle_unlike";
    private static final String ACTION_MEETUNE_MODE_AUTOPLAY = "meetune_mode_autoplay";
    private static final String ACTION_MEETUNE_MODE_SHUFFLE = "meetune_mode_shuffle";
    private static final String ACTION_MEETUNE_MODE_ONE = "meetune_mode_one";
    private static final String ACTION_MEETUNE_MODE_OFF = "meetune_mode_off";
    private static final String ACTION_MEETUNE_REPEAT = "meetune_cycle_repeat";

    private final IBinder mBinder = new LocalBinder();

    private PlayerNotificationManager mNotificationManager;
    private MediaSessionCompat mMediaSession;
    private PlaybackPresenter mPresenter;
    // Reused player instance (owned by the Activity, or mClosed's).
    private ExoPlayer mPlayer;
    /** Plays while the app is closed, with no screen and no {@link #mPresenter}; else null. */
    @Nullable private ClosedPlayback mClosed;
    private Player mNotificationPlayer;
    private Player.Listener mSessionSyncListener;
    private boolean mIsForeground;
    private static final long DEMOTE_GRACE_MS = 10_000;
    private final android.os.Handler mDemoteHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable mDemote = () -> {
        // MEETUBE(party): Android freezes a paused app and closes its sockets, and the party was over.
        // The same took the network from a stalled video before its retry, and it loaded until the app was opened.
        if (com.newtube.mobile.ui.party.Party.isOn() || recovering()) {
            this.mDemoteHandler.postDelayed(this.mDemote, DEMOTE_GRACE_MS);
            return;
        }
        // MEETUBE(issue #398): 0, not DETACH: the paused notification stays tied to the service, so
        // Android removes it when the app is closed. A detached one outlived the killed process.
        cancelDemote();
        ServiceCompat.stopForeground(this, 0);
        mIsForeground = false;
        // Posts the one left up again, now with a time limit (expiring). Android keeps every media
        // notification from being cleared, so that limit is what takes it away.
        if (mNotificationManager != null) mNotificationManager.invalidate();
    };
    /** As long as Android itself keeps a paused media card in view. */
    static final long PAUSED_TIMEOUT_MS = 10 * 60_000;
    /** When the paused notification goes, or 0. A paused live stream posts it again every few seconds. */
    private long mPausedUntilMs;
    /** {@link #mDemote} is on its way. */
    private boolean mDemoting;
    /** How long a video that should be playing may be stuck before the service gives up on it. */
    static final long RECOVER_KEEP_MS = 10 * 60_000;
    /** Since when the player is stuck, failed retries included, or 0. */
    private long mStalledSinceMs;
    /** media3 drops its own while the player is IDLE, and with the CPU asleep no retry timer runs. */
    @Nullable private android.os.PowerManager.WakeLock mRecoverLock;
    /**
     * MEETUBE(shorts swipe): a short's open fires a burst of player events, and each one rebuilt the
     * lock screen's session (state, metadata with its picture, the widgets: binder calls and a bitmap
     * parcel), once more when the picture came. ~30 ms of the main thread per swipe, mid-slide. Now
     * one sync per burst, this long after its first event.
     */
    private static final long SYNC_COALESCE_MS = 300;
    private boolean mSyncPosted;
    private final Runnable mSyncSession = () -> {
        mSyncPosted = false;
        syncSession();
    };
    /** What the session's metadata last said: unchanged, it is not sent again. */
    @Nullable private String mMetadataKey;
    /** The video the player's media was loaded for; null while it holds none. */
    @Nullable private String mMediaVideoId;
    /** MEETUBE(issue #235): the last pause came from a media key and nothing has played since. */
    private boolean mKeyPaused;
    private long mPauseKeyAtMs = -10_000;
    /**
     * A new player is being attached over an old one: the old notification's cancel callback must
     * not stopForeground/stopSelf, or the new player's first ongoing notification would call
     * startForeground from the background (API 31+ crash).
     */
    private boolean mReattaching;
    /** MEETUBE(issue #121): told of a play from outside the screen (see {@link #notifyPlayClicked}). */
    @Nullable private Runnable mOnExternalPlay;

    private final NotificationArtwork<Bitmap> mArtwork = new NotificationArtwork<>();
    // Held so it can be cleared from Glide on release (avoids the leaked SIZE_ORIGINAL target).
    private CustomTarget<Bitmap> mArtTarget;
    /** The notification's tap: the home screen widget opens the same screen. */
    @Nullable private PendingIntent mContentIntent;

    public class LocalBinder extends Binder {
        public MobilePlaybackService getService() {
            return MobilePlaybackService.this;
        }
    }

    /**
     * Context that forces {@link Context#RECEIVER_NOT_EXPORTED} on any 2-arg
     * {@code registerReceiver} call {@link PlayerNotificationManager} makes internally. media3
     * 1.4 is targetSdk-34 aware on its own, but the wrapper is proven on this codebase and
     * harmless, so it stays as belt-and-braces (see the legacy service for the full history).
     */
    private static class NotificationContextWrapper extends ContextWrapper {
        NotificationContextWrapper(Context base) {
            super(base);
        }

        @Override
        public Context getApplicationContext() {
            Context appContext = super.getApplicationContext();
            return appContext == getBaseContext() ? this : new NotificationContextWrapper(appContext);
        }

        @Override
        public Intent registerReceiver(@Nullable BroadcastReceiver receiver, IntentFilter filter) {
            return ContextCompat.registerReceiver(
                    getBaseContext(), receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
        }
    }

    /**
     * The single-MediaItem player can't advertise a queue, so prev/next would never show.
     * Advertise them unconditionally and forward to the shared suggestions queue.
     */
    private class QueueForwardingPlayer extends ForwardingPlayer {
        QueueForwardingPlayer(Player player) {
            super(player);
        }

        @Override
        public boolean isCommandAvailable(int command) {
            if (command == COMMAND_SEEK_TO_NEXT || command == COMMAND_SEEK_TO_PREVIOUS
                    || command == COMMAND_SEEK_TO_NEXT_MEDIA_ITEM || command == COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) {
                return true;
            }
            if ((command == COMMAND_SEEK_BACK || command == COMMAND_SEEK_FORWARD) && isSong()) {
                return false; // a song has Like and the play mode in their place; a video keeps them
            }
            return super.isCommandAvailable(command);
        }

        @Override
        public Commands getAvailableCommands() {
            Commands.Builder commands = super.getAvailableCommands().buildUpon()
                    .addAll(COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_PREVIOUS,
                            COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM);
            if (isSong()) {
                commands.removeAll(COMMAND_SEEK_BACK, COMMAND_SEEK_FORWARD);
            }
            return commands.build();
        }

        private boolean isSong() {
            return com.newtube.mobile.ui.meetune.MeeTune.isMusic(video());
        }

        @Override
        public void seekToNext() {
            skipToNext();
        }

        @Override
        public void seekToNextMediaItem() {
            skipToNext();
        }

        @Override
        public void seekToPrevious() {
            skipToPrevious();
        }

        @Override
        public void seekToPreviousMediaItem() {
            skipToPrevious();
        }

        @Override
        public void play() {
            super.play();
            notifyPlayClicked();
        }

        @Override
        public void pause() {
            com.newtube.mobile.player.Media3PlayerController.pause(getWrappedPlayer());
            notifyPauseClicked();
        }

        /**
         * media3's play action calls {@code prepare()} first when the player is IDLE, which after a
         * fatal error would replay the very media source that just died (stale signed URLs, and on
         * the offline path an immediate re-error). The app owns error recovery - {@link
         * #notifyPlayClicked} reaches ErrorFixerController, which remints the URLs and reloads - so
         * hand IDLE over to it instead. A non-IDLE prepare is a normal one and passes through.
         */
        @Override
        public void prepare() {
            if (getPlaybackState() == Player.STATE_IDLE && mPresenter != null) {
                notifyPlayClicked();
                return;
            }
            super.prepare();
        }
    }

    /**
     * Route a transport-control play into the presenter, not just the player. The player itself is
     * IDLE after a fatal error (a lost connection in a tunnel, a lift, the metro), so
     * {@code setPlayWhenReady(true)} is a no-op there and the notification's play button used to be
     * dead - the only recovery was opening the app and tapping the in-player button.
     * ErrorFixerController turns this into a manual retry; it is a no-op during healthy playback.
     */
    private void notifyPlayClicked() {
        restartStall();
        if (mClosed != null) {
            mClosed.play();
        }
        if (mPresenter != null) {
            Utils.post(() -> mPresenter.onPlayClicked());
        }
        Runnable onExternalPlay = mOnExternalPlay;
        if (onExternalPlay != null) {
            Utils.post(onExternalPlay);
        }
    }

    /** MEETUBE(issue #121): the activity shows its controls on a headset, lock screen or notification play. */
    public void setOnExternalPlay(@Nullable Runnable onExternalPlay) {
        mOnExternalPlay = onExternalPlay;
    }

    private void notifyPauseClicked() {
        if (mPresenter != null) {
            Utils.post(() -> mPresenter.onPauseClicked());
        }
    }

    private void skipToNext() {
        if (mClosed != null) {
            mClosed.next();
        }
        if (mPresenter != null) {
            Utils.post(() -> mPresenter.onNextClicked());
        }
    }

    private void skipToPrevious() {
        if (mClosed != null) {
            mClosed.previous();
        }
        if (mPresenter != null) {
            Utils.post(() -> mPresenter.onPreviousClicked());
        }
    }

    /** MEETUBE(profiles): each added profile has its own settings files. */
    @Override
    public android.content.SharedPreferences getSharedPreferences(String name, int mode) {
        return super.getSharedPreferences(com.liskovsoft.smartyoutubetv2.common.misc.ProfileSettings.file(name), mode);
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return mBinder;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // The Activity keeps the service bound; nothing to do on plain start.
        return START_NOT_STICKY;
    }

    /**
     * Attach the reused player. Sets up the media session + notification. Safe to call once per
     * player instance; a second call re-attaches (used when the engine is restarted).
     */
    public void attachPlayer(ExoPlayer player, PlaybackPresenter presenter, PendingIntent contentIntent) {
        attach(player, presenter, null, contentIntent);
    }

    private void attach(ExoPlayer player, @Nullable PlaybackPresenter presenter, @Nullable ClosedPlayback closed,
                        PendingIntent contentIntent) {
        if (player == null) {
            return;
        }

        // Re-attach cleanly if something was already wired. mReattaching keeps the foreground
        // grant alive across the swap: setPlayer(null) inside releaseInternal synchronously fires
        // onNotificationCancelled, whose usual stopForeground+stopSelf would demote the service
        // right before the new player re-posts the (same-id) notification.
        mReattaching = true;
        try {
            releaseInternal(false);
        } finally {
            mReattaching = false;
        }

        mPresenter = presenter;
        mClosed = closed;
        mPlayer = player;
        mNotificationPlayer = new QueueForwardingPlayer(player);

        mMediaSession = new MediaSessionCompat(getApplicationContext(), getPackageName());
        mMetadataKey = null;
        mMediaSession.setCallback(new MediaSessionCompat.Callback() {
            /**
             * MEETUBE(issue #235): some Bluetooth headsets keep their own idea of the play state
             * and send PAUSE, not a toggle, when their one button is pressed. Believing the video
             * still plays, they paused it, then sent PAUSE again to resume - a no-op. A PAUSE on a
             * video a media key paused now plays it. Only then: a car sending PAUSE as it
             * disconnects (the video already paused by the lost route) must not start the speaker.
             */
            @Override
            public boolean onMediaButtonEvent(Intent intent) {
                android.view.KeyEvent key = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
                if (key != null && key.getAction() == android.view.KeyEvent.ACTION_DOWN
                        && key.getRepeatCount() == 0 && mPlayer != null) {
                    int code = key.getKeyCode();
                    boolean playing = mPlayer.getPlayWhenReady();
                    Log.d(TAG, "media-key %s playing=%s state=%s keyPaused=%s",
                            android.view.KeyEvent.keyCodeToString(code), playing,
                            mPlayer.getPlaybackState(), mKeyPaused);
                    if (code == android.view.KeyEvent.KEYCODE_MEDIA_PAUSE && !playing && mKeyPaused) {
                        onPlay();
                        return true;
                    }
                    if (playing && (code == android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
                            || code == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                            || code == android.view.KeyEvent.KEYCODE_HEADSETHOOK)) {
                        // The pause it leads to marks mKeyPaused (mSessionSyncListener). Not set
                        // here: a double press skips to the next video instead of pausing.
                        mPauseKeyAtMs = android.os.SystemClock.elapsedRealtime();
                    }
                }
                return super.onMediaButtonEvent(intent);
            }

            @Override
            public void onPlay() {
                if (mPlayer != null) {
                    // A song that ended with Autoplay off starts again, as the notification's own Play does.
                    if (mPlayer.getPlaybackState() == Player.STATE_ENDED && !mPlayer.getPlayWhenReady()
                            && (mClosed != null || com.newtube.mobile.ui.meetune.MeeTune.isMusic(video()))) {
                        mPlayer.seekTo(0);
                    }
                    mPlayer.setPlayWhenReady(true);
                }
                // Lock screen / headset / Android Auto reach the session, not the notification's
                // own player wrapper - both need the dead-state retry (see notifyPlayClicked).
                notifyPlayClicked();
            }

            @Override
            public void onPause() {
                if (mPlayer != null) {
                    com.newtube.mobile.player.Media3PlayerController.pause(mPlayer);
                }
                notifyPauseClicked();
            }

            @Override
            public void onSeekTo(long pos) {
                if (mPlayer != null) {
                    mPlayer.seekTo(pos);
                }
            }

            @Override
            public void onSkipToNext() {
                skipToNext();
            }

            @Override
            public void onSkipToPrevious() {
                skipToPrevious();
            }

            @Override
            public void onStop() {
                if (mPlayer != null) {
                    mPlayer.setPlayWhenReady(false);
                }
            }

            @Override
            public void onCustomAction(String action, android.os.Bundle extras) {
                Video video = video();
                if ((ACTION_MEETUNE_LIKE.equals(action) || ACTION_MEETUNE_UNLIKE.equals(action))
                        && video != null && com.newtube.mobile.ui.meetune.MeeTune.isMusic(video)) {
                    com.newtube.mobile.ui.meetune.MeeTune.toggleLikeFromService(
                            getApplicationContext(), video, MobilePlaybackService.this::syncMetadataNow);
                } else if (ACTION_MEETUNE_REPEAT.equals(action)
                        || ACTION_MEETUNE_MODE_AUTOPLAY.equals(action)
                        || ACTION_MEETUNE_MODE_SHUFFLE.equals(action)
                        || ACTION_MEETUNE_MODE_ONE.equals(action)
                        || ACTION_MEETUNE_MODE_OFF.equals(action)) {
                    cycleRepeatMode();
                }
            }
        });
        // vivo's lock screen music card follows the app with a media button receiver (it showed
        // nothing for a session without one); the session activity is what tapping the card opens.
        mMediaSession.setMediaButtonReceiver(PendingIntent.getBroadcast(this, 0,
                new Intent(Intent.ACTION_MEDIA_BUTTON).setClass(this, MediaButtons.class),
                PendingIntent.FLAG_IMMUTABLE));
        if (contentIntent != null) {
            mMediaSession.setSessionActivity(contentIntent);
        }
        mMediaSession.setActive(true);
        mContentIntent = contentIntent;
        NowPlayingWidget.sSession = mMediaSession; // MEETUBE(widget)
        sLive = this;

        // Media3 batches callbacks into one event set. Sync once for that set, rather than rebuilding
        // and sending identical metadata/album-art parcels for each callback during an open or seek.
        mMediaVideoId = player.getCurrentTimeline().isEmpty() ? null : currentVideoId();
        mSessionSyncListener = new Player.Listener() {
            @Override
            public void onTimelineChanged(@NonNull Timeline timeline, int reason) {
                // Not a SOURCE_UPDATE: the last video's media can send one after the next was picked.
                if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                    mMediaVideoId = timeline.isEmpty() ? null : currentVideoId();
                }
            }

            @Override
            public void onMediaItemTransition(@Nullable androidx.media3.common.MediaItem item, int reason) {
                if (mClosed != null) { // its next song: the activity's player holds one item at a time
                    mMediaVideoId = currentVideoId();
                    mContentIntent = closedTap();
                    if (mMediaSession != null) mMediaSession.setSessionActivity(mContentIntent);
                }
            }

            @Override
            public void onEvents(Player player, Player.Events events) {
                if (player.getPlaybackState() == Player.STATE_READY) {
                    mStalledSinceMs = 0;
                }
                if (events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED)) {
                    restartStall();
                    // The mini player's and MeeTune's Play only set the player; a stuck video needs the retry.
                    PlaybackPresenter presenter = mPresenter;
                    if (presenter != null && player.getPlayWhenReady()
                            && player.getPlaybackState() == Player.STATE_IDLE) {
                        Utils.post(presenter::onPlayClicked);
                    }
                    // Back after a dismissed one (onNotificationCancelled); otherwise already set, a no-op.
                    if (mPlayer != null && mPlayer.getPlayWhenReady() && mNotificationManager != null) {
                        mNotificationManager.setPlayer(mNotificationPlayer);
                    }
                    // A headset's single press lands after the double-press window (~300 ms).
                    mKeyPaused = !player.getPlayWhenReady()
                            && android.os.SystemClock.elapsedRealtime() - mPauseKeyAtMs < 1000;
                }
                if (events.containsAny(Player.EVENT_PLAYBACK_STATE_CHANGED,
                        Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_POSITION_DISCONTINUITY,
                        Player.EVENT_PLAYBACK_PARAMETERS_CHANGED, Player.EVENT_TIMELINE_CHANGED)) {
                    postSyncSession();
                }
            }
        };
        player.addListener(mSessionSyncListener);
        syncSession();

        mNotificationManager = new PlayerNotificationManager.Builder(
                new NotificationContextWrapper(this), NOTIFICATION_ID, CHANNEL_ID)
                .setChannelNameResourceId(R.string.mobile_playback_channel_name)
                .setChannelDescriptionResourceId(R.string.mobile_playback_channel_desc)
                // The picked app icon's mark, as the new-uploads notifications show it; the default keeps its play glyph.
                .setSmallIconResourceId(com.newtube.mobile.ui.common.AppIcon.DEFAULT.equals(
                        com.newtube.mobile.ui.common.AppIcon.current(this)) ? R.drawable.ic_notification_play
                        : com.newtube.mobile.ui.common.AppIcon.mark(this))
                .setMediaDescriptionAdapter(new PlayerNotificationManager.MediaDescriptionAdapter() {
                    @Override
                    public CharSequence getCurrentContentTitle(Player player) {
                        Video video = video();
                        return video != null ? Helpers.toString(video.getTitleFull()) : "";
                    }

                    @Nullable
                    @Override
                    public PendingIntent createCurrentContentIntent(Player player) {
                        // MEETUBE(issue #432): while Discover's reel plays, this (paused) song's tap opens the reel
                        PendingIntent reel = com.newtube.mobile.ui.meetune.MeeTuneDiscoverService.reelActivity();
                        return reel != null ? reel : mContentIntent;
                    }

                    @Nullable
                    @Override
                    public CharSequence getCurrentContentText(Player player) {
                        Video video = video();
                        return video != null ? video.getAuthor() : null;
                    }

                    @Nullable
                    @Override
                    public Bitmap getCurrentLargeIcon(Player player, PlayerNotificationManager.BitmapCallback callback) {
                        return loadArt(callback);
                    }
                })
                .setCustomActionReceiver(new PlayerNotificationManager.CustomActionReceiver() {
                    @Override
                    public java.util.Map<String, androidx.core.app.NotificationCompat.Action> createCustomActions(
                            android.content.Context context, int instanceId) {
                        java.util.Map<String, androidx.core.app.NotificationCompat.Action> map = new java.util.HashMap<>();
                        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
                        map.put(ACTION_MEETUNE_LIKE, new androidx.core.app.NotificationCompat.Action.Builder(
                                R.drawable.ic_meetune_heart, getString(R.string.meetune_like),
                                PendingIntent.getBroadcast(context, instanceId + 1,
                                        new Intent(ACTION_MEETUNE_LIKE).setPackage(context.getPackageName()), flags)).build());
                        map.put(ACTION_MEETUNE_UNLIKE, new androidx.core.app.NotificationCompat.Action.Builder(
                                R.drawable.ic_meetune_heart_filled, getString(R.string.meetune_car_unlike),
                                PendingIntent.getBroadcast(context, instanceId + 2,
                                        new Intent(ACTION_MEETUNE_UNLIKE).setPackage(context.getPackageName()), flags)).build());
                        map.put(ACTION_MEETUNE_MODE_AUTOPLAY, new androidx.core.app.NotificationCompat.Action.Builder(
                                R.drawable.ic_meetune_autoplay, getString(R.string.meetune_mode_autoplay),
                                PendingIntent.getBroadcast(context, instanceId + 3,
                                        new Intent(ACTION_MEETUNE_MODE_AUTOPLAY).setPackage(context.getPackageName()), flags)).build());
                        map.put(ACTION_MEETUNE_MODE_SHUFFLE, new androidx.core.app.NotificationCompat.Action.Builder(
                                R.drawable.ic_meetune_shuffle, getString(R.string.meetune_mode_shuffle),
                                PendingIntent.getBroadcast(context, instanceId + 4,
                                        new Intent(ACTION_MEETUNE_MODE_SHUFFLE).setPackage(context.getPackageName()), flags)).build());
                        map.put(ACTION_MEETUNE_MODE_ONE, new androidx.core.app.NotificationCompat.Action.Builder(
                                R.drawable.ic_meetune_repeat_one, getString(R.string.meetune_mode_repeat_one),
                                PendingIntent.getBroadcast(context, instanceId + 5,
                                        new Intent(ACTION_MEETUNE_MODE_ONE).setPackage(context.getPackageName()), flags)).build());
                        map.put(ACTION_MEETUNE_MODE_OFF, new androidx.core.app.NotificationCompat.Action.Builder(
                                R.drawable.ic_meetune_repeat_off, getString(R.string.meetune_mode_off),
                                PendingIntent.getBroadcast(context, instanceId + 6,
                                        new Intent(ACTION_MEETUNE_MODE_OFF).setPackage(context.getPackageName()), flags)).build());
                        return map;
                    }

                    @Override
                    public java.util.List<String> getCustomActions(Player player) {
                        Video video = video();
                        if (video == null || !com.newtube.mobile.ui.meetune.MeeTune.isMusic(video)) {
                            return java.util.Collections.emptyList();
                        }
                        java.util.List<String> actions = new java.util.ArrayList<>(2);
                        actions.add(com.newtube.mobile.ui.meetune.MeeTune.liked(video.videoId)
                                ? ACTION_MEETUNE_UNLIKE : ACTION_MEETUNE_LIKE);
                        actions.add(modeActionKey(com.newtube.mobile.ui.meetune.MeeTune.playMode(getApplicationContext())));
                        return actions;
                    }

                    @Override
                    public void onCustomAction(Player player, String action, Intent intent) {
                        Video video = video();
                        if ((ACTION_MEETUNE_LIKE.equals(action) || ACTION_MEETUNE_UNLIKE.equals(action))
                                && video != null && com.newtube.mobile.ui.meetune.MeeTune.isMusic(video)) {
                            com.newtube.mobile.ui.meetune.MeeTune.toggleLikeFromService(
                                    getApplicationContext(), video, MobilePlaybackService.this::syncMetadataNow);
                        } else if (ACTION_MEETUNE_MODE_AUTOPLAY.equals(action)
                                || ACTION_MEETUNE_MODE_SHUFFLE.equals(action)
                                || ACTION_MEETUNE_MODE_ONE.equals(action)
                                || ACTION_MEETUNE_MODE_OFF.equals(action)) {
                            cycleRepeatMode();
                        }
                    }
                })
                .setNotificationListener(new PlayerNotificationManager.NotificationListener() {
                    @Override
                    public void onNotificationPosted(int notificationId, Notification notification, boolean ongoing) {
                        if (ongoing) {
                            cancelDemote();
                            mPausedUntilMs = 0;
                            // Promote to foreground so audio keeps playing when backgrounded / screen off.
                            try {
                                startForeground(notificationId, notification);
                                mIsForeground = true;
                            } catch (IllegalStateException e) {
                                // API 31+ ForegroundServiceStartNotAllowedException (an ISE subclass;
                                // catching the parent keeps this API-level agnostic): the foreground
                                // grant is gone and we're in the background. Continue un-promoted -
                                // the Activity binding keeps the service alive and playback + the
                                // notification still work; ensureForeground() re-promotes on the
                                // next Activity resume.
                                Log.e(TAG, "startForeground rejected, continuing un-promoted: " + e);
                                mIsForeground = false;
                            }
                        } else if (mIsForeground) {
                            // Paused: keep the notification but drop foreground state (dismissible), after a
                            // grace. MEETUBE(issue #285): a song change stops the player for a moment, and a
                            // service promoted again from the background has no while-in-use grant, so
                            // Android 17 silenced the next song until the app was opened. A paused live
                            // stream posts again at every refresh: only a song change starts the grace over.
                            if (!mDemoting || mPlayer != null && mPlayer.getPlayWhenReady()) {
                                demoteLater();
                            }
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            long now = android.os.SystemClock.elapsedRealtime();
                            if (mPausedUntilMs == 0) mPausedUntilMs = now + PAUSED_TIMEOUT_MS;
                            getSystemService(android.app.NotificationManager.class).notify(notificationId,
                                    expiring(MobilePlaybackService.this, notification, mPausedUntilMs - now));
                        }
                    }

                    @Override
                    public void onNotificationCancelled(int notificationId, boolean dismissedByUser) {
                        if (mReattaching) {
                            // Old player detaching as part of attachPlayer()'s re-attach; the new
                            // player's notification replaces this one immediately. Keep the
                            // foreground grant and the service alive (see attachPlayer).
                            return;
                        }
                        if (!dismissedByUser && mPlayer != null && mPlayer.getPlayWhenReady()
                                && mPlayer.getPlaybackState() == Player.STATE_IDLE) {
                            // MEETUBE(issue #285): a song change empties the player for a moment and media3
                            // cancels the notification. Dropping foreground here lost the while-in-use grant,
                            // the next song's startForeground was refused, and Android 17 silenced it. Keep
                            // the grant; the next song's notification arrives within the grace.
                            demoteLater();
                            return;
                        }
                        // Swiped away, or its time was up: a paused live stream's next refresh would post it
                        // again. mSessionSyncListener brings it back on play.
                        if (dismissedByUser && mNotificationManager != null && mPlayer != null
                                && !mPlayer.getPlayWhenReady()) {
                            mNotificationManager.setPlayer(null);
                        }
                        cancelDemote();
                        ServiceCompat.stopForeground(MobilePlaybackService.this, ServiceCompat.STOP_FOREGROUND_REMOVE);
                        mIsForeground = false;
                        stopSelf();
                    }
                })
                .build();

        mNotificationManager.setUseNextAction(true);
        mNotificationManager.setUsePreviousAction(true);
        mNotificationManager.setUsePlayPauseActions(true);
        mNotificationManager.setUseStopAction(false);
        // media3 1.5+ dropped the MediaSessionCompat.Token overload; unwrap the platform token
        // (MediaSessionCompat.Token.getToken() returns the framework MediaSession.Token).
        mNotificationManager.setMediaSessionToken(
                (android.media.session.MediaSession.Token) mMediaSession.getSessionToken().getToken());

        // Posts the notification now (if media already loaded) and on every subsequent player event.
        mNotificationManager.setPlayer(mNotificationPlayer);
    }

    /**
     * The paused notification, taken down by Android after a while: left up for good, a Motorola kept an
     * empty media card in its shade. Android's timeout, not a timer here: a paused app is frozen. Playing
     * again posts it anew, and the session stays for a headset's play.
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
    static Notification expiring(Context context, Notification paused, long leftMs) {
        // 0 would mean no timeout at all.
        return Notification.Builder.recoverBuilder(context, paused).setTimeoutAfter(Math.max(1, leftMs)).build();
    }

    private void demoteLater() {
        cancelDemote();
        mDemoting = true;
        mDemoteHandler.postDelayed(mDemote, DEMOTE_GRACE_MS);
        if (mPlayer == null || !recovering(mPlayer.getPlayWhenReady(), mPlayer.getPlaybackState(), 0)) return;
        if (mStalledSinceMs == 0) mStalledSinceMs = android.os.SystemClock.elapsedRealtime();
        if (recovering()) holdRecoverLock();
    }

    private void cancelDemote() {
        mDemoting = false;
        mDemoteHandler.removeCallbacks(mDemote);
        if (mRecoverLock != null && mRecoverLock.isHeld()) mRecoverLock.release();
        mRecoverLock = null;
    }

    private boolean recovering() {
        return mPlayer != null && recovering(mPlayer.getPlayWhenReady(), mPlayer.getPlaybackState(),
                android.os.SystemClock.elapsedRealtime() - mStalledSinceMs);
    }

    /** Stopped by an error or a slow next video, not by the user (a pause) or the end of the video. */
    static boolean recovering(boolean playWhenReady, int playbackState, long stalledMs) {
        return playWhenReady && playbackState == Player.STATE_IDLE && stalledMs < RECOVER_KEEP_MS;
    }

    /** The user pressed play or pause on a stuck video: its time starts over. */
    private void restartStall() {
        if (mStalledSinceMs != 0) mStalledSinceMs = android.os.SystemClock.elapsedRealtime();
    }

    private void holdRecoverLock() {
        try {
            mRecoverLock = getSystemService(android.os.PowerManager.class).newWakeLock(
                    android.os.PowerManager.PARTIAL_WAKE_LOCK, "MeeTube:recover");
            mRecoverLock.setReferenceCounted(false);
            mRecoverLock.acquire(RECOVER_KEEP_MS);
        } catch (RuntimeException e) {
            Log.e(TAG, "recover wake lock unavailable: " + e);
        }
    }

    /** Detach + tear down media session and notification. Called before the player is released. */
    @Nullable private static MobilePlaybackService sLive;

    /** MEETUBE(issue #432): the notification asks again where its tap goes (Discover's reel came or went). */
    public static void refreshNotification() {
        MobilePlaybackService service = sLive;
        if (service != null && service.mNotificationManager != null) service.mNotificationManager.invalidate();
    }

    private static String modeActionKey(int pm) {
        if (pm == com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants.PLAYBACK_MODE_SHUFFLE) {
            return ACTION_MEETUNE_MODE_SHUFFLE;
        }
        if (pm == com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants.PLAYBACK_MODE_ONE) {
            return ACTION_MEETUNE_MODE_ONE;
        }
        if (pm == com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants.PLAYBACK_MODE_PAUSE) {
            return ACTION_MEETUNE_MODE_OFF;
        }
        return ACTION_MEETUNE_MODE_AUTOPLAY;
    }

    /** Cycles through MeeTune's exact 4 modes: Autoplay -> Shuffle -> Repeat one -> Off. */
    private void cycleRepeatMode() {
        com.liskovsoft.smartyoutubetv2.common.app.models.playback.QueuePlaybackMode.clear();
        com.newtube.mobile.ui.meetune.MeeTune.nextPlayMode(getApplicationContext());
        if (mPlayer != null) {
            mPlayer.setRepeatMode(Player.REPEAT_MODE_OFF);
        }
        if (mClosed != null) {
            mClosed.applyMode();
        }
        syncMetadataNow();
    }

    /** Refreshes MediaSession + QS notification actions immediately (e.g. after liking a song in-app). */
    public static void refreshSessionNow() {
        MobilePlaybackService service = sLive;
        if (service != null) service.mDemoteHandler.post(service::syncMetadataNow);
    }

    /** Push current video metadata + notification immediately (song change or metadata update). */
    public void syncMetadataNow() {
        mDemoteHandler.removeCallbacks(mSyncSession);
        mSyncPosted = false;
        syncSession();
        if (mNotificationManager != null) {
            mNotificationManager.invalidate();
        }
    }

    public static void syncNow() {
        MobilePlaybackService service = sLive;
        if (service == null) {
            return;
        }
        Video video = service.video();
        if (video != null && video.belongsToShorts()) {
            service.postSyncSession(); // a swipe: still one sync per burst (see SYNC_COALESCE_MS)
        } else {
            service.syncMetadataNow();
        }
    }

    /** What plays: the open player's video, or once the app is closed, {@link #mClosed}'s. */
    @Nullable
    private Video video() {
        return mClosed != null ? mClosed.current() : mPresenter != null ? mPresenter.getVideo() : null;
    }

    /** Where {@link #video} is: 0 while the player still holds the one before it. */
    long positionMs() {
        return mPlayer == null || holdsPrevious() ? 0 : Math.max(0, mPlayer.getCurrentPosition());
    }

    /**
     * The app was closed from Recents while {@code video} plays: its screen and player are gone, and
     * the sound goes on here. Never let go of the foreground between the two (see {@link #attachPlayer}).
     */
    void playOn(Video video, java.util.List<Video> next, long positionMs,
                androidx.media3.common.PlaybackParameters speed, boolean incognito) {
        try {
            startService(new Intent(this, MobilePlaybackService.class)); // outlives the screen's binding
        } catch (IllegalStateException e) {
            Log.e(TAG, "startService rejected on close: " + e);
        }
        com.liskovsoft.smartyoutubetv2.common.misc.NetPath.log("closed playback video=" + video.videoId
                + " at=" + positionMs + " next=" + next.size());
        ClosedPlayback closed = new ClosedPlayback(this, video, next, positionMs, speed, incognito);
        attach(closed.player, null, closed, closedTap(this, video));
    }

    private PendingIntent closedTap() {
        return closedTap(this, mClosed.current());
    }

    /** No screen to bring back: the tap opens the app on what plays, from where it is. */
    private static PendingIntent closedTap(Context context, Video video) {
        if (com.newtube.mobile.ui.meetune.MeeTune.isMusic(video)) {
            return com.newtube.mobile.ui.common.AppShortcuts.open(context,
                    com.newtube.mobile.ui.common.AppShortcuts.MEETUNE_RESUME);
        }
        return PendingIntent.getActivity(context, 0, new Intent(Intent.ACTION_VIEW,
                        android.net.Uri.parse("https://www.youtube.com/watch?v=" + video.videoId))
                        .setClassName(context, "com.liskovsoft.smartyoutubetv2.tv.ui.main.IntentRouterActivity")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Whether something plays on from before the app was closed. */
    public static boolean closedPlays() {
        MobilePlaybackService service = sLive;
        return service != null && service.mClosed != null && service.mClosed.player.getPlayWhenReady()
                && service.mClosed.player.getPlaybackState() != Player.STATE_ENDED;
    }

    /** The reopened app's pause, and a new player's start: only one is ever heard. */
    public static void pauseClosed() {
        MobilePlaybackService service = sLive;
        if (service != null && service.mClosed != null) {
            service.mClosed.player.setPlayWhenReady(false);
            service.keepClosedPosition();
        }
    }

    /** The user dismissed the song in the reopened app. */
    public static void endClosed() {
        MobilePlaybackService service = sLive;
        if (service != null && service.mClosed != null) {
            service.releaseInternal(true);
            service.stopSelf();
        }
    }

    /** What plays with the app closed is resumed from here. The widgets ask from other threads: not then. */
    public static void saveClosed() {
        MobilePlaybackService service = sLive;
        if (service != null && android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            service.keepClosedPosition();
        }
    }

    private void keepClosedPosition() {
        ClosedPlayback closed = mClosed;
        if (closed == null) {
            return;
        }
        Video video = closed.current();
        long positionMs = Math.max(0, closed.player.getCurrentPosition());
        long durationMs = Math.max(0, closed.player.getDuration());
        if (com.newtube.mobile.ui.meetune.MeeTune.isMusic(video)) {
            com.newtube.mobile.ui.meetune.MeeTune.saveResume(getApplicationContext(), video, positionMs, durationMs, false);
        } else if (!closed.incognito && durationMs > 0) {
            com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.VideoStateService.instance(this).save(
                    new com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.VideoStateService.State(
                            video, positionMs, durationMs, closed.player.getPlaybackParameters().speed));
            com.newtube.mobile.ui.common.LastSession.saveVideo(
                    getApplicationContext(), video.videoId, video.title, video.author, positionMs, false);
        }
    }

    public void detachPlayer() {
        releaseInternal(true);
    }

    /**
     * Foreground-recovery hook (called from the Activity's onResume): if a background
     * {@code startForeground} was rejected (see {@code onNotificationPosted}), re-post the current
     * notification now that the app is in the foreground - the promotion is retried and succeeds.
     */
    public void ensureForeground() {
        if (!mIsForeground && mNotificationManager != null) {
            mNotificationManager.invalidate();
        }
    }

    private void releaseInternal(boolean removeNotification) {
        keepClosedPosition();
        if (mNotificationManager != null) {
            mNotificationManager.setPlayer(null); // triggers onNotificationCancelled -> stopForeground
            mNotificationManager = null;
        }
        if (removeNotification) {
            cancelDemote(); // the cancel above can start it, with nothing left to recover
        }
        if (mPlayer != null && mSessionSyncListener != null) {
            mPlayer.removeListener(mSessionSyncListener);
        }
        mSessionSyncListener = null;
        if (mMediaSession != null) {
            NowPlayingWidget.sSession = null; // MEETUBE(widget)
            NowPlayingWidget.idle(getApplicationContext());
            com.newtube.mobile.ui.meetune.MeeTuneWidget.idle(getApplicationContext()); // the last song, paused
            mMediaSession.setActive(false);
            mMediaSession.release();
            mMediaSession = null;
        }
        if (removeNotification && mIsForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            mIsForeground = false;
        }
        // Invalidate callbacks before cancelling their requests.
        mArtwork.clear();
        // Release the Glide target so the loaded bitmap + its request can be collected.
        if (mArtTarget != null) {
            try {
                Glide.with(getApplicationContext()).clear(mArtTarget);
            } catch (Exception e) {
                // ignore
            }
            mArtTarget = null;
        }
        if (mClosed != null) {
            mClosed.release();
            mClosed = null;
        }
        mPresenter = null;
        mPlayer = null;
        mNotificationPlayer = null;
    }

    /**
     * MEETUBE(issue #398): the app swiped away from Recents. Playing, the sound (and its notification)
     * goes on in the background; paused or stopped, nothing is left to control, so the notification goes.
     */
    @Override
    public void onTaskRemoved(Intent rootIntent) {
        Video video = video();
        if (video != null && video.videoId != null && mPlayer != null && !MiniPlayerBridge.isClosing()) {
            long posMs = Math.max(0L, mPlayer.getCurrentPosition());
            long durMs = Math.max(0L, mPlayer.getDuration());
            if (com.newtube.mobile.ui.meetune.MeeTune.isMusic(video)) {
                com.newtube.mobile.ui.meetune.MeeTune.saveResume(
                        getApplicationContext(), video, posMs, durMs, false);
            } else if (!video.belongsToShorts()
                    && !(mClosed != null ? mClosed.incognito : mPresenter.isIncognito(video))) {
                com.newtube.mobile.ui.common.LastSession.saveVideo(
                        getApplicationContext(), video.videoId, video.title, video.author, posMs, true);
            }
        }
        // Reset cold-start flags even if background audio keeps the process alive.
        com.newtube.mobile.ui.common.LastSession.markTaskRemoved();
        // Background play off (issue #469): a video stops with the app too; a song by MeeTune's own switch.
        if (mPlayer == null || !mPlayer.getPlayWhenReady() || !ClosedPlayback.allowed(this, video)
                || mPlayer.getPlaybackState() == Player.STATE_ENDED) {
            cancelDemote();
            releaseInternal(true);
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            stopSelf();
        }
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        if (sLive == this) sLive = null;
        cancelDemote();
        mDemoteHandler.removeCallbacks(mSyncSession);
        mSyncPosted = false;
        releaseInternal(true);
        super.onDestroy();
    }

    private void postSyncSession() {
        if (!mSyncPosted) {
            mSyncPosted = true;
            mDemoteHandler.postDelayed(mSyncSession, SYNC_COALESCE_MS);
        }
    }

    @Nullable
    private String currentVideoId() {
        Video video = video();
        return video != null ? video.videoId : null;
    }

    /**
     * The player still holds the video before this one: a new one's title is set at once, its media only
     * when it opens, and a MeeTune song first fades out. Its position and length aren't the new video's.
     */
    private boolean holdsPrevious() {
        return holdsPrevious(mMediaVideoId, currentVideoId());
    }

    static boolean holdsPrevious(@Nullable String mediaVideoId, @Nullable String videoId) {
        return mediaVideoId != null && !mediaVideoId.equals(videoId);
    }

    /** This video's length, or 0 until it is known. */
    private long durationMs() {
        return mPlayer == null || holdsPrevious() ? 0 : Math.max(0, mPlayer.getDuration());
    }

    /** Push the current player state + metadata into the (lock-screen) media session. */
    private void syncSession() {
        if (mMediaSession == null || mPlayer == null) {
            return;
        }

        int sessionState;
        switch (mPlayer.getPlaybackState()) {
            case Player.STATE_BUFFERING:
                sessionState = PlaybackStateCompat.STATE_BUFFERING;
                break;
            case Player.STATE_READY:
                sessionState = mPlayer.getPlayWhenReady()
                        ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_PAUSED;
                break;
            case Player.STATE_ENDED:
                sessionState = PlaybackStateCompat.STATE_STOPPED;
                break;
            case Player.STATE_IDLE:
            default:
                sessionState = PlaybackStateCompat.STATE_NONE;
                break;
        }
        boolean previous = holdsPrevious();
        if (previous) { // the new video is on its way: at its start, not where the last one was
            sessionState = mPlayer.getPlayWhenReady()
                    ? PlaybackStateCompat.STATE_BUFFERING : PlaybackStateCompat.STATE_PAUSED;
        }

        PlaybackStateCompat.Builder stateBuilder = new PlaybackStateCompat.Builder()
                .setActions(SESSION_ACTIONS)
                .setState(sessionState, previous ? 0 : mPlayer.getCurrentPosition(), mPlayer.getPlaybackParameters().speed)
                .setBufferedPosition(previous ? 0 : mPlayer.getBufferedPosition());
        Video currentVideo = video();
        if (currentVideo != null && com.newtube.mobile.ui.meetune.MeeTune.isMusic(currentVideo)) {
            boolean liked = com.newtube.mobile.ui.meetune.MeeTune.liked(currentVideo.videoId);
            stateBuilder.addCustomAction(new PlaybackStateCompat.CustomAction.Builder(
                    ACTION_MEETUNE_LIKE,
                    getString(liked ? R.string.meetune_car_unlike : R.string.meetune_like),
                    liked ? R.drawable.ic_meetune_heart_filled : R.drawable.ic_meetune_heart)
                    .build());
            int pm = com.newtube.mobile.ui.meetune.MeeTune.playMode(getApplicationContext());
            int modeLabel = pm == com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants.PLAYBACK_MODE_SHUFFLE ? R.string.meetune_mode_shuffle
                    : pm == com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants.PLAYBACK_MODE_ONE ? R.string.meetune_mode_repeat_one
                    : pm == com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants.PLAYBACK_MODE_PAUSE ? R.string.meetune_mode_off
                    : R.string.meetune_mode_autoplay;
            int modeIcon = pm == com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants.PLAYBACK_MODE_SHUFFLE ? R.drawable.ic_meetune_shuffle
                    : pm == com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants.PLAYBACK_MODE_ONE ? R.drawable.ic_meetune_repeat_one
                    : pm == com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants.PLAYBACK_MODE_PAUSE ? R.drawable.ic_meetune_repeat_off
                    : R.drawable.ic_meetune_autoplay;
            stateBuilder.addCustomAction(new PlaybackStateCompat.CustomAction.Builder(
                    ACTION_MEETUNE_REPEAT, getString(modeLabel), modeIcon)
                    .build());
        }
        mMediaSession.setPlaybackState(stateBuilder.build());
        String key = metadataKey();
        if (!key.equals(mMetadataKey)) {
            mMetadataKey = key;
            mMediaSession.setMetadata(buildMetadata());
            if (mNotificationManager != null) {
                mNotificationManager.invalidate();
            }
        }
        syncWidget(sessionState == PlaybackStateCompat.STATE_PLAYING
                || sessionState == PlaybackStateCompat.STATE_BUFFERING && mPlayer.getPlayWhenReady());
    }

    /** MEETUBE(widget): the home screen's Now playing follows the lock screen's. */
    private void syncWidget(boolean playing) {
        Video video = video();
        if (video == null) {
            return;
        }
        NowPlayingWidget.show(getApplicationContext(), Helpers.toString(video.getTitleFull()), video.getAuthor(),
                art(artworkUrl(video)), playing, mContentIntent);
        // MEETUNE(resume, widgets): a MeeTune song is kept with where it is, for after the app closes.
        if (com.newtube.mobile.ui.meetune.MeeTune.isMusic(video)) {
            // Only once the player holds this song: before, its position is the last song's, or 0.
            if (video.videoId != null && video.videoId.equals(mMediaVideoId)) {
                com.newtube.mobile.ui.meetune.MeeTune.saveResume(getApplicationContext(), video,
                        mPlayer.getCurrentPosition(), mPlayer.getDuration(), playing);
            }
            com.newtube.mobile.ui.meetune.MeeTuneWidget.show(getApplicationContext(), Helpers.toString(video.getTitleFull()),
                    video.getAuthor(), art(artworkUrl(video)), playing, mContentIntent);
        } else {
            com.newtube.mobile.ui.meetune.MeeTuneWidget.idle(getApplicationContext());
        }
    }

    private String metadataKey() {
        Video video = video();
        return video == null ? "" : video.videoId + '|' + video.getTitleFull() + '|' + video.getAuthor() + '|'
                + video.getSecondTitleFull() + '|' + video.getCardImageUrl() + '|'
                + System.identityHashCode(art(artworkUrl(video))) + '|' + durationMs();
    }

    private MediaMetadataCompat buildMetadata() {
        Video video = video();
        if (video == null) {
            return null;
        }

        MediaMetadataCompat.Builder builder = new MediaMetadataCompat.Builder();
        builder.putString(MediaMetadataCompat.METADATA_KEY_TITLE, video.getTitleFull());
        builder.putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, video.getTitleFull());
        builder.putString(MediaMetadataCompat.METADATA_KEY_ARTIST, video.getAuthor());
        builder.putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE,
                Helpers.toString(video.getSecondTitleFull()));
        String artUri = video.getCardImageUrl();
        if (artUri != null && !artUri.startsWith("http://") && !artUri.startsWith("https://")) {
            builder.putString(MediaMetadataCompat.METADATA_KEY_ALBUM_ART_URI, artUri);
        }
        Bitmap art = art(artworkUrl(video));
        if (art != null) {
            builder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art);
        }
        // Duration for the lock-screen / media-control scrubber. The player returns C.TIME_UNSET
        // (negative) until the timeline is known, so only publish a real positive duration.
        long durationMs = durationMs();
        if (durationMs > 0) {
            builder.putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durationMs);
        }
        return builder.build();
    }

    /** The cover loaded for url, or null. A recycled one is dropped, so it loads again (#660). */
    @Nullable
    private Bitmap art(String url) {
        Bitmap art = mArtwork.get(url);
        if (art != null && art.isRecycled()) {
            mArtwork.clear();
            return null;
        }
        return art;
    }

    /** Load the current video thumbnail as the notification/lock-screen large icon (async, cached). */
    @Nullable
    private Bitmap loadArt(PlayerNotificationManager.BitmapCallback callback) {
        Video video = video();
        String url = artworkUrl(video);

        if (TextUtils.isEmpty(url)) {
            mArtwork.clear();
            if (mArtTarget != null) {
                Glide.with(getApplicationContext()).clear(mArtTarget);
                mArtTarget = null;
            }
            return null;
        }

        // Serve the cached bitmap synchronously for the same video.
        Bitmap art = art(url);
        if (art != null) {
            return art;
        }

        // Each notification update supplies a new callback (older ones can be ignored by Media3).
        // Keep the latest callback while the same URL is loading instead of restarting its request.
        // MEETUBE(issue #660): not callback.onBitmap. Media3 builds from that bitmap later, in a posted
        // message, and some phones crashed there on a recycled one ("Can't copy a recycled bitmap").
        // A rebuild asks getCurrentLargeIcon again, and art() checks the cover at that very moment.
        final long request = mArtwork.request(url, bitmap -> {
            if (mNotificationManager != null) mNotificationManager.invalidate();
        });
        if (request == 0) {
            return null;
        }

        // Cancel any in-flight art load before starting a new one (avoids leaking the target).
        if (mArtTarget != null) {
            Glide.with(getApplicationContext()).clear(mArtTarget);
            mArtTarget = null;
        }

        // Bounded target size + .override() so Glide decodes a downscaled bitmap, not SIZE_ORIGINAL.
        mArtTarget = new CustomTarget<Bitmap>(ART_SIZE_PX, ART_SIZE_PX) {
            @Override
            public void onResourceReady(Bitmap resource, @Nullable Transition<? super Bitmap> transition) {
                // MEETUBE(issue #275): our own copy. Glide recycles `resource` once this target is
                // cleared (the next video's load), while the notification and session still hold it:
                // "Can't copy a recycled bitmap" in NotificationCompat.build, on every video.
                Bitmap own = resource.copy(Bitmap.Config.ARGB_8888, false);
                if (own == null) {
                    mArtwork.fail(request);
                    return;
                }
                Video selectedVideo = video();
                if (mArtwork.complete(request, artworkUrl(selectedVideo), own)) {
                    // Artwork can arrive after the last player event. Publish it to the lock screen
                    // now, with the same video identity check used by the notification cache.
                    if (mMediaSession != null) {
                        postSyncSession();
                    }
                }
            }

            @Override
            public void onLoadFailed(@Nullable android.graphics.drawable.Drawable errorDrawable) {
                mArtwork.fail(request);
            }

            @Override
            public void onLoadCleared(@Nullable android.graphics.drawable.Drawable placeholder) {
                // no-op
            }
        };

        Glide.with(getApplicationContext())
                .asBitmap()
                .load(url)
                .override(ART_SIZE_PX, ART_SIZE_PX)
                // MEETUBE: a hardware bitmap's copy below is a GPU readback, ~250 ms of the main thread.
                .disallowHardwareConfig()
                .into(mArtTarget);

        return null;
    }

    private static String artworkUrl(Video video) {
        return ClickbaitRemover.fitThumbnail(video != null ? video.getCardImageUrl() : null,
                ART_SIZE_PX);
    }

    /** Media keys sent to the session's receiver go to the live session; with none playing, nothing. */
    public static class MediaButtons extends android.content.BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            android.view.KeyEvent key = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
            MediaSessionCompat session = NowPlayingWidget.sSession;
            if (key != null && session != null) {
                session.getController().dispatchMediaButtonEvent(key);
            }
        }
    }
}
