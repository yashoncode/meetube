package com.newtube.mobile.ui.playback;

import android.app.Activity;
import android.app.Dialog;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.activity.ComponentDialog;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.media3.exoplayer.ExoPlayer;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.meetune.MeeTune;
import com.newtube.mobile.ui.meetune.MeeTuneCanvas;
import com.newtube.mobile.ui.meetune.MeeTuneLock;
import com.newtube.mobile.ui.meetune.MeeTuneLockCode;
import com.newtube.mobile.ui.meetune.MeeTuneLockFace;
import com.newtube.mobile.ui.meetune.MeeTuneLockKeypad;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * MEETUNE(lock screen music): the playing song as a lock screen of its own, over the song player: this is the
 * window and its behaviour, {@link MeeTuneLockFace} what it shows. The player under it is left as it is; this
 * only reads it and presses its buttons. With a passcode it opens only with that, and the app's other screens
 * ask for it too while it is on ({@link #guard}): Home and back in would walk around it otherwise.
 */
public final class MeeTuneLockScreen implements MeeTuneLockFace.Host {
    private static final long TICK_MS = 250;

    /** Locked with a passcode, wherever in the app: off again only by the passcode (or the app's end). */
    private static boolean sLocked;
    /** What darkens the player behind the face, less as the face goes up. */
    private final ColorDrawable mBehind = new ColorDrawable(Color.BLACK);
    /** The last cover, 12 px wide: what the keypad's glass shows over MeeTube's other screens. */
    @Nullable private static Bitmap sBackdrop;
    private static final Map<Activity, Dialog> GUARDS = new WeakHashMap<>();

    private final Activity mActivity;
    private final MeeTunePlayerSkin mSkin;
    private final MeeTunePlayerSkin.Controls mControls;
    private final Runnable mSleepTimer;
    private final Runnable mClosed;
    private final ComponentDialog mDialog;
    private final MeeTuneLockFace mFace;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    @Nullable private ExoPlayer mClip;
    @Nullable private Dialog mKeypad;
    @Nullable private String mSong;
    @Nullable private String mTitle;
    @Nullable private Lyrics mWords;
    private boolean mWordsAsked;
    private boolean mRomanized;
    private long mOffset;
    @Nullable private Bitmap mCover;
    @Nullable private CustomTarget<Bitmap> mCoverLoad;
    private int mTicks;
    private boolean mMotion = true;
    private boolean mClipFound;
    private boolean mPinned;
    /** It opened by itself, as the screen turned off. */
    private boolean mAuto;
    /** The player's screen is on show, and this over it. */
    private boolean mVisible = true;
    /** The phone's own lock is being asked to open for this: what comes after is decided already. */
    private boolean mAsking;
    private boolean mWatchesUnlock;
    /** The phone was unlocked (its fingerprint, say): this has nothing left to stand over. */
    private final BroadcastReceiver mPhoneUnlocked = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // Without a secure lock Android says this at every wake, so there it stays until the swipe up.
            if (!isShowing() || mAsking || mCustomizing || !phoneOpen() || MeeTuneLockCode.isSet(mActivity)) return;
            if (mVisible) freed();
            else drop();
        }
    };
    /** Its settings are open over it; and the wallpaper choice they opened with. */
    private boolean mCustomizing;
    private int mWallpaper;
    @Nullable private CameraManager mCameras;
    @Nullable private String mTorch;
    private boolean mTorchOn;
    private final CameraManager.TorchCallback mTorchSeen = new CameraManager.TorchCallback() {
        @Override
        public void onTorchModeChanged(@NonNull String camera, boolean on) {
            if (!camera.equals(mTorch)) return;
            mTorchOn = on;
            mFace.setShortcutOn(MeeTuneLock.ACT_TORCH, on);
        }
    };

    private final Runnable mTick = new Runnable() {
        @Override
        public void run() {
            tick();
            mHandler.postDelayed(this, TICK_MS);
        }
    };

    MeeTuneLockScreen(Activity activity, MeeTunePlayerSkin skin, MeeTunePlayerSkin.Controls controls, Runnable sleepTimer,
                      Runnable closed) {
        mActivity = activity;
        mSkin = skin;
        mControls = controls;
        mSleepTimer = sleepTimer;
        mClosed = closed;
        mFace = new MeeTuneLockFace(activity, this);
        mDialog = new ComponentDialog(activity, R.style.Theme_NewTube_MeeTuneLock);
        mDialog.setContentView(mFace);
        mDialog.setCancelable(false);
        mDialog.getOnBackPressedDispatcher().addCallback(mDialog, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                unlock();
            }
        });
    }

    /** {@code auto}: the screen just turned off, so it is simply there at the next wake. */
    void show(boolean auto) {
        mAuto = auto;
        Window window = mDialog.getWindow();
        if (window == null || mActivity.isFinishing()) return;
        sLocked = MeeTuneLockCode.isSet(mActivity);
        window.setFormat(PixelFormat.TRANSLUCENT); // from the start: changing it as the face lifts costs a frame
        window.setBackgroundDrawable(mBehind);
        mBehind.setAlpha(auto ? 255 : 0);
        if (!auto) mFace.rise();
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams params = window.getAttributes();
            params.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(params);
        }
        WindowCompat.setDecorFitsSystemWindows(window, false);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) window.setNavigationBarContrastEnforced(false);
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(window, mFace);
        bars.setAppearanceLightStatusBars(false);
        bars.setAppearanceLightNavigationBars(false);
        if (MeeTuneLock.on(mActivity, MeeTuneLock.HIDE_BAR)) {
            bars.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            bars.hide(WindowInsetsCompat.Type.statusBars());
        }
        ViewCompat.setOnApplyWindowInsetsListener(mFace, (v, insets) -> {
            Insets in = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars());
            Insets cut = insets.getInsets(WindowInsetsCompat.Type.displayCutout());
            mFace.setInsets(Math.max(in.top, cut.top), Math.max(in.bottom, cut.bottom));
            return insets;
        });
        Haptics.watch(mDialog);
        mDialog.show();
        ViewCompat.requestApplyInsets(mFace);
        mSkin.underLock(true); // its own moving cover rests under this one
        overPhone(auto || MeeTuneLock.on(mActivity, MeeTuneLock.OVER_PHONE));
        ContextCompat.registerReceiver(mActivity, mPhoneUnlocked, new IntentFilter(Intent.ACTION_USER_PRESENT),
                ContextCompat.RECEIVER_NOT_EXPORTED);
        mWatchesUnlock = true;
        if (!auto && MeeTuneLock.on(mActivity, MeeTuneLock.PIN_APP)) { // by itself it would ask at every wake
            try {
                mActivity.startLockTask(); // Android asks, and says how to leave
                mPinned = true;
            } catch (RuntimeException ignored) {
                // pinning turned off by the phone: the screen still shows
            }
        }
        findTorch();
        mFace.setMotion(mMotion);
        mFace.setShortcutOn(MeeTuneLock.ACT_MOTION, !mMotion);
        showRepeat();
        if (MeeTuneLock.on(mActivity, MeeTuneLock.LYRICS_FIRST)) mFace.showLyrics(true, false);
        mHandler.post(mTick);
    }

    boolean isShowing() {
        return mDialog.isShowing();
    }

    /** The player's screen left (Home, the phone's lock) or is back. */
    void setVisible(boolean visible) {
        mVisible = visible;
        mHandler.removeCallbacks(mTick);
        if (visible && mAuto && !mCustomizing && phoneOpen() && !MeeTuneLockCode.isSet(mActivity)) {
            drop(); // woken before the phone locked, or by a quick fingerprint
            return;
        }
        if (visible && mCustomizing) {
            mCustomizing = false;
            sLocked = MeeTuneLockCode.isSet(mActivity);
            mFace.applyPrefs();
            if (mWallpaper != MeeTuneLock.get(mActivity, MeeTuneLock.WALLPAPER)) mSong = null; // the moving cover, on or off
        }
        if (visible) mHandler.post(mTick);
        else if (mClip != null) mClip.setPlayWhenReady(false);
    }

    /** Down without a question: the player closes, or turned to a video. The passcode is still owed. */
    void drop() {
        mHandler.removeCallbacksAndMessages(null);
        if (mKeypad != null) mKeypad.dismiss();
        mKeypad = null;
        if (mCoverLoad != null) Glide.with(mActivity.getApplicationContext()).clear(mCoverLoad);
        mCoverLoad = null;
        if (mClip != null) {
            mClip.release();
            mClip = null;
        }
        if (mCameras != null) mCameras.unregisterTorchCallback(mTorchSeen);
        mCameras = null;
        if (mWatchesUnlock) {
            mWatchesUnlock = false;
            mActivity.unregisterReceiver(mPhoneUnlocked);
        }
        if (mPinned) {
            mPinned = false;
            try {
                mActivity.stopLockTask();
            } catch (RuntimeException ignored) {
                // left by the system's own gesture already
            }
        }
        overPhone(false);
        mSkin.underLock(false);
        lifted(1f); // the player in its place, whatever closed this
        if (mDialog.isShowing()) mDialog.dismiss();
        mClosed.run();
    }

    // ------------------------------------------------------------------------------ the song

    private void tick() {
        Video video = mSkin.song();
        if (video == null) return;
        if (!same(video.videoId, mSong) || !same(video.getTitle(), mTitle)) bind(video);
        Lyrics lyrics = mSkin.lyrics();
        boolean asked = mSkin.lyricsAsked(), romanized = MeeTune.romanizedLyrics(mActivity);
        long offset = mSkin.lyricsOffset();
        if (lyrics != mWords || asked != mWordsAsked || romanized != mRomanized || offset != mOffset) {
            mWords = lyrics;
            mWordsAsked = asked;
            mRomanized = romanized;
            mOffset = offset;
            mFace.setWords(words(lyrics, romanized, offset), !asked);
        }
        boolean playing = mControls.playing();
        mFace.update(mControls.position(), mControls.live() ? 0 : mControls.duration(), playing, mSkin.liked());
        if (mClip != null && mClip.getPlayWhenReady() != (playing && mMotion)) mClip.setPlayWhenReady(playing && mMotion);
        Window window = mDialog.getWindow();
        if (window != null) {
            // Not when it opened by itself: a wake in the pocket would keep the screen lit for the whole song.
            boolean awake = playing && !mAuto && MeeTuneLock.on(mActivity, MeeTuneLock.AWAKE);
            boolean is = (window.getAttributes().flags & WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0;
            if (awake && !is) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else if (!awake && is) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        if (++mTicks % 8 == 0) mSkin.lockTick(); // the player sleeps under a window: the next song still has to be fetched
    }

    private static boolean same(@Nullable String a, @Nullable String b) {
        return android.text.TextUtils.equals(a, b);
    }

    private void bind(Video video) {
        boolean song = !same(video.videoId, mSong);
        mSong = video.videoId;
        mTitle = video.getTitle();
        if (song) mCover = null;
        mFace.setSong(mTitle, artist(video), mCover);
        if (song) loadCover(video);
        String id = video.videoId;
        mFace.setVideoShown(false);
        mClipFound = false;
        if (mClip != null) mClip.stop();
        if (MeeTuneLock.get(mActivity, MeeTuneLock.WALLPAPER) != 0) return;
        MeeTuneCanvas.find(mActivity, video, clip -> {
            if (clip == null || !same(id, mSong) || !isShowing() || video.isLive || mControls.live()) return;
            if (MeeTuneCanvas.mayMove(mActivity)) play(clip);
        });
    }

    private static String artist(Video video) {
        String author = video.getAuthor();
        return author != null ? author.replaceFirst(" - Topic$", "") : null;
    }

    private void loadCover(Video video) {
        String small = "https://i.ytimg.com/vi/" + video.videoId + "/hqdefault.jpg";
        String id = video.videoId;
        com.bumptech.glide.RequestManager images = Glide.with(mActivity.getApplicationContext());
        if (mCoverLoad != null) images.clear(mCoverLoad);
        mCoverLoad = new CustomTarget<Bitmap>(1080, 1080) {
            @Override
            public void onResourceReady(@NonNull Bitmap cover, @Nullable Transition<? super Bitmap> t) {
                if (!same(id, mSong)) return;
                mCover = cover.copy(Bitmap.Config.ARGB_8888, false); // Glide takes its own back with the next song
                sBackdrop = backdrop();
                mFace.setSong(mTitle, artist(video), mCover);
            }

            @Override
            public void onLoadCleared(@Nullable Drawable placeholder) {
            }
        };
        images.asBitmap().disallowHardwareConfig().centerInside().load(MeeTune.art(video))
                .error(images.asBitmap().disallowHardwareConfig().load(small)).into(mCoverLoad);
    }

    private void play(MeeTuneCanvas.Clip clip) {
        if (mClip == null) {
            mClip = MeeTunePlayerSkin.canvasPlayer(mActivity);
            mClip.addListener(new androidx.media3.common.Player.Listener() {
                @Override
                public void onRenderedFirstFrame() {
                    mFace.setVideoShown(mMotion);
                }

                @Override
                public void onVideoSizeChanged(@NonNull androidx.media3.common.VideoSize size) {
                    if (size.width > 0 && size.height > 0) mFace.setVideoShape(size.width, size.height);
                }

                @Override
                public void onPlayerError(@NonNull androidx.media3.common.PlaybackException error) {
                    mClipFound = false;
                    mFace.setVideoShown(false);
                }
            });
            mClip.setVideoTextureView(mFace.video());
        }
        mClipFound = true;
        mClip.setMediaItem(MeeTunePlayerSkin.canvasItem(clip));
        mClip.prepare();
        mClip.setPlayWhenReady(mControls.playing() && mMotion);
    }

    /** The player's lyrics in the lock screen's own form, sooner by the song's Lyrics offset. */
    @Nullable
    static MeeTuneLock.Words words(@Nullable Lyrics lyrics, boolean romanized, long offset) {
        if (lyrics == null || lyrics.lines.isEmpty()) return null;
        int count = lyrics.lines.size();
        CharSequence[] lines = new CharSequence[count];
        long[][][] words = lyrics.words != null ? new long[count][][] : null;
        for (int i = 0; i < count; i++) {
            lines[i] = lyrics.text(i, romanized);
            if (words != null) words[i] = words(lyrics, i, offset);
        }
        long[] times = lyrics.times != null ? lyrics.times.clone() : null;
        for (int i = 0; times != null && i < times.length; i++) times[i] -= offset;
        return new MeeTuneLock.Words(lines, times, words);
    }

    /** One line's words, as {start ms, end ms, first letter, letter after the last}; null when they are not timed. */
    @Nullable
    static long[][] words(Lyrics lyrics, int line, long offset) {
        Lyrics.Word[] in = lyrics.words != null && line < lyrics.words.length ? lyrics.words[line] : null;
        if (in == null || in.length == 0) return null;
        long[][] words = new long[in.length][];
        for (int w = 0; w < in.length; w++) words[w] = new long[] {in[w].at - offset, in[w].end - offset, in[w].from, in[w].to};
        return words;
    }

    // ------------------------------------------------------------------------------ its buttons

    @Override
    public void playPause() {
        mControls.playPause();
        mHandler.postDelayed(this::tick, 60);
    }

    @Override
    public void previous() {
        mControls.previous();
    }

    @Override
    public void next() {
        mControls.next();
    }

    @Override
    public void seek(long ms) {
        mControls.seek(ms);
        mHandler.postDelayed(this::tick, 60);
    }

    @Override
    public void like() {
        mSkin.like();
        mHandler.postDelayed(this::tick, 60);
    }

    @Override
    public void shortcut(int action) {
        switch (action) {
            case MeeTuneLock.ACT_TORCH:
                torch();
                break;
            case MeeTuneLock.ACT_MOTION:
                mMotion = !mMotion;
                mFace.setMotion(mMotion);
                mFace.setShortcutOn(MeeTuneLock.ACT_MOTION, !mMotion);
                mFace.setVideoShown(mMotion && mClipFound);
                tick();
                break;
            case MeeTuneLock.ACT_CAMERA:
                camera();
                break;
            case MeeTuneLock.ACT_SLEEP:
                mSleepTimer.run();
                break;
            case MeeTuneLock.ACT_REPEAT:
                MeeTune.setRepeatOne(mActivity, !repeats());
                showRepeat();
                break;
            default:
                break;
        }
    }

    private boolean repeats() {
        return MeeTune.playMode(mActivity) == PlayerConstants.PLAYBACK_MODE_ONE;
    }

    private void showRepeat() {
        mFace.setShortcutOn(MeeTuneLock.ACT_REPEAT, repeats());
    }

    private void findTorch() {
        CameraManager cameras = (CameraManager) mActivity.getSystemService(Context.CAMERA_SERVICE);
        if (cameras == null) return;
        try {
            for (String id : cameras.getCameraIdList()) {
                if (Boolean.TRUE.equals(cameras.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) {
                    mTorch = id;
                    break;
                }
            }
            if (mTorch == null) return;
            mCameras = cameras;
            cameras.registerTorchCallback(mTorchSeen, mHandler);
        } catch (Exception ignored) {
            mTorch = null; // no camera to ask: the button says so
        }
    }

    private void torch() {
        try {
            if (mCameras == null || mTorch == null) throw new IllegalStateException();
            mCameras.setTorchMode(mTorch, !mTorchOn);
        } catch (Exception e) { // none, or another app holds the camera
            say(R.string.meetune_lock_no_torch);
        }
    }

    private void camera() {
        KeyguardManager keyguard = (KeyguardManager) mActivity.getSystemService(Context.KEYGUARD_SERVICE);
        boolean locked = keyguard != null && keyguard.isKeyguardLocked();
        try {
            mActivity.startActivity(new Intent(locked ? android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE
                    : android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
        } catch (RuntimeException e) {
            say(R.string.meetune_lock_no_camera);
        }
    }

    /** A toast: the app's own messages show in the player's window, under this one. */
    private void say(int text) {
        Toast.makeText(mActivity, text, Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------------------------ out of it

    @Override
    public void unlock() {
        if (!isShowing() || (mKeypad != null && mKeypad.isShowing())) return;
        if (!MeeTuneLockCode.isSet(mActivity)) {
            open();
            return;
        }
        mKeypad = MeeTuneLockKeypad.ask(mActivity, backdrop(), true, this::open, null);
    }

    /** Its settings can turn the passcode off: they ask for it first, and the phone's own lock too. Back from them it is locked again. */
    @Override
    public void customize() {
        if (!isShowing() || (mKeypad != null && mKeypad.isShowing())) return;
        Runnable settings = () -> {
            mKeypad = null;
            pastPhone(() -> {
                if (!isShowing()) return;
                sLocked = false;
                mCustomizing = true;
                mWallpaper = MeeTuneLock.get(mActivity, MeeTuneLock.WALLPAPER);
                com.newtube.mobile.ui.meetune.MeeTuneLockSettings.open(mActivity);
            });
        };
        if (MeeTuneLockCode.isSet(mActivity)) mKeypad = MeeTuneLockKeypad.ask(mActivity, backdrop(), true, settings, null);
        else settings.run();
    }

    /** The cover, tiny: stretched, it is its own blur. */
    @Nullable
    private Bitmap backdrop() {
        return mCover != null ? Bitmap.createScaledBitmap(mCover, 12, 12, true) : null;
    }

    private void open() {
        mKeypad = null;
        pastPhone(this::freed);
    }

    /** Over the phone's own lock that one is asked first: the rest of the app is behind it too. */
    private void pastPhone(Runnable then) {
        KeyguardManager keyguard = (KeyguardManager) mActivity.getSystemService(Context.KEYGUARD_SERVICE);
        if (keyguard == null || !keyguard.isKeyguardLocked() || Build.VERSION.SDK_INT < 26) {
            then.run();
            return;
        }
        mAsking = true;
        keyguard.requestDismissKeyguard(mActivity, new KeyguardManager.KeyguardDismissCallback() {
            @Override
            public void onDismissSucceeded() {
                then.run();
                mAsking = false;
            }

            @Override
            public void onDismissCancelled() {
                mAsking = false;
            }

            @Override
            public void onDismissError() {
                mAsking = false;
            }
        });
    }

    /** The phone has a lock of its own (a code, a fingerprint), and it is open now. */
    private boolean phoneOpen() {
        KeyguardManager keyguard = (KeyguardManager) mActivity.getSystemService(Context.KEYGUARD_SERVICE);
        return keyguard != null && keyguard.isKeyguardSecure() && !keyguard.isKeyguardLocked();
    }

    private void freed() {
        sLocked = false;
        if (!isShowing()) return;
        mHandler.removeCallbacksAndMessages(null);
        mFace.leave(!MeeTuneLockCode.isSet(mActivity), () -> {
            if (isShowing()) drop();
        });
    }

    @Override
    public boolean opensAtOnce() {
        KeyguardManager keyguard = (KeyguardManager) mActivity.getSystemService(Context.KEYGUARD_SERVICE);
        return !MeeTuneLockCode.isSet(mActivity) && (keyguard == null || !keyguard.isKeyguardLocked());
    }

    @Override
    public void lifted(float part) {
        View page = mActivity.findViewById(android.R.id.content);
        if (page == null || !isShowing()) return; // a late frame of the way out leaves the player alone
        mBehind.setAlpha(part <= 0f ? 255 : 0);
        // The player shrinks up and away as the page under a short does (MobileBrowseActivity.pose). Fully covered
        // it rests in its own place, so nothing of it is changed while the lock screen is just up.
        float away = part <= 0f ? 0f : 1f - part;
        // Only its drawing moves: a real scale showed in the player's own measuring, and its cover came back small.
        if (Build.VERSION.SDK_INT < 29) return;
        android.graphics.Matrix pose = null;
        if (away > 0f) {
            pose = new android.graphics.Matrix();
            float scale = 1f - 0.6f * away;
            pose.setScale(scale, scale, page.getWidth() / 2f, -0.55f * page.getHeight());
        }
        page.setAnimationMatrix(pose);
        page.setTransitionAlpha(Math.max(0f, Math.min(1f, (0.85f - away) * 3f)));
    }

    /** Under a swipe the player rests a touch closer and settles into its place, so no edge of it ever shows. */
    @Override
    public void cleared(float part) {
        View page = mActivity.findViewById(android.R.id.content);
        if (page == null || !isShowing()) return;
        mBehind.setAlpha(part <= 0f ? 255 : 0);
        if (Build.VERSION.SDK_INT < 29) return;
        android.graphics.Matrix pose = null;
        if (part > 0f && part < 1f) {
            pose = new android.graphics.Matrix();
            float scale = 1f + 0.08f * (1f - part) * (1f - part);
            pose.setScale(scale, scale, page.getWidth() / 2f, page.getHeight() / 2f);
        }
        page.setAnimationMatrix(pose);
        page.setTransitionAlpha(1f);
    }

    private void overPhone(boolean on) {
        if (Build.VERSION.SDK_INT >= 27) mActivity.setShowWhenLocked(on);
        else if (on) mActivity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        else mActivity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
    }

    // ------------------------------------------------------------------------------ the app's other screens

    /** {@code activity} came to the front: while the lock is on with a passcode, it asks for it first. */
    public static void guard(Activity activity, boolean lockShows) {
        Dialog asking = GUARDS.get(activity);
        if (!sLocked || lockShows) {
            unguard(activity);
            return;
        }
        if (asking != null && asking.isShowing()) return;
        if (!MeeTuneLockCode.isSet(activity)) { // cleared meanwhile (Forgot passcode)
            sLocked = false;
            return;
        }
        GUARDS.put(activity, MeeTuneLockKeypad.ask(activity, sBackdrop, false, () -> {
            sLocked = false;
            unguard(activity);
        }, null));
    }

    /** {@code activity}'s question goes (answered elsewhere, or the screen closes). */
    public static void unguard(Activity activity) {
        Dialog asking = GUARDS.remove(activity);
        if (asking != null && asking.isShowing()) asking.dismiss();
    }
}
