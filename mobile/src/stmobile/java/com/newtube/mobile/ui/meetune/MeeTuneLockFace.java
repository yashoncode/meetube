package com.newtube.mobile.ui.meetune;

import android.animation.ValueAnimator;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.media.ExifInterface;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewOutlineProvider;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.AppFont;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.common.Motion;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import com.newtube.mobile.ui.playback.MeeTunePlayerSkin;
import com.newtube.mobile.ui.playback.MeeTuneSeekTail;

import java.io.File;
import java.text.DecimalFormatSymbols;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * MEETUNE(lock screen music): everything seen on the lock screen: the picture (a moving clip or a still), its blur
 * at the foot, the clock, the player card, the two round buttons and the lyrics. It holds no player: it is told the
 * song and the time ({@link #update}) and answers through {@link Host}. Its looks come from {@link MeeTuneLock}.
 * With no host it is the small preview of the settings page: no touch, no clip.
 *
 * <p>The blur is made in software from a copy about 36 pixels wide, a clip's 8 times a second, and drawn stretched.
 * Its see-through part is baked into that same small copy, so it costs one bitmap per frame.</p>
 */
public final class MeeTuneLockFace extends FrameLayout {
    /** The blurred copy's short side, in pixels. */
    private static final int SMALL = 36;
    /** One step of the drift and of the blur's melting; a clip is copied every {@link #SAMPLE_STEPS} of them. */
    private static final long STEP_MS = 33;
    private static final int SAMPLE_STEPS = 4;
    private static final long LYRICS_MS = 420;
    private static final int DARK_ICON = 0xFF26211E;
    private static final int NO_COLOUR = 0xFFF2F2F2;
    /** A liked song's heart, as in MeeTune's player. */
    private static final int HEART = 0xFFE8336B;

    public interface Host {
        void playPause();

        void previous();

        void next();

        void seek(long ms);

        void like();

        /** A round button tapped: MeeTuneLock.ACT_* (ACT_LYRICS is the face's own, never sent). */
        void shortcut(int action);

        /** The finger swiped up from the foot, or the hint was tapped. */
        void unlock();

        /** Whether a swipe up opens without a question first. */
        boolean opensAtOnce();

        /** The face is this far off the player behind it: 0 at rest, 1 gone. */
        void lifted(float part);

        /** A swipe up clears it off the player: 0 at rest, 1 all clear. */
        void cleared(float part);

        /** Held, off the card and the buttons: its settings. */
        void customize();
    }

    @Nullable private final Host mHost;
    private final float mDensity;
    private final int mSlop;

    private final MeeTuneLockGlass.Frost mFrost = new MeeTuneLockGlass.Frost(this);
    private final Picture mPicture;
    private final TextureView mVideo;
    private final Veil mVeil;
    private final MeeTuneLockLyrics mLyrics;
    private final LinearLayout mBlock; // date, clock, battery, message
    private final TextView mDate, mBattery, mMessage;
    private final Clock mClock;
    private final Card mCard;
    private final LinearLayout mHead, mProgressRow;
    private final ImageView mCardCover;
    private final TextView mTitle, mArtist, mPassed, mLeft;
    private final Bar mBar;
    private final Key mLike, mRewind, mPlay, mForward, mLyricsKey, mStart, mEnd;
    private final TextView mHint;
    /** What moves with the finger on a swipe up. */
    private final View[] mFront;

    // the song
    /** The cover as it was handed over, and as it is used. */
    @Nullable private Bitmap mGiven, mCover;
    private int mAccent = NO_COLOUR;
    private long mPosition = -1, mDuration = -1, mShownSecond = -1, mShownLeft = -1;
    private boolean mPlaying, mLiked, mStateKnown;

    // the wallpaper
    private int mWallpaper;
    private boolean mMotion = true, mDrift, mVideoShown, mVideoWanted;
    private int mVideoWidth, mVideoHeight;
    @Nullable private Bitmap mStill; // what shows without the clip
    @Nullable private Bitmap mColours, mPhoto;
    private String mPhotoKey = "";
    private int mColoursFrom;
    private float mDriftPhase;
    private int mStep;
    private boolean mTicking;
    @Nullable private Bitmap mGrab;

    // lyrics
    private boolean mLyricsOn;
    private float mLyric; // 0 clock, 1 lyrics
    @Nullable private ValueAnimator mLyricAnimator;

    // clock
    private Locale mLocale = Locale.getDefault();
    private SimpleDateFormat mTimeFormat;
    @Nullable private SimpleDateFormat mDateFormat;
    private boolean mSeconds;
    private long mSpokenMinute = -1;
    private boolean mReceiving, mSeen;

    private final boolean[] mOn = new boolean[MeeTuneLock.ACT_REPEAT + 1];
    private int mStartAct, mEndAct;
    private int mInsetTop, mInsetBottom;

    // swipe up
    private float mDownX, mDownY;
    private boolean mFromFoot, mLifting;
    /** The swipe up: how far the face is (0 to -height), its speed when let go, and whether it goes without a question. */
    private static final int SHEET_CORNER = 36, GLIDE_MS = 420;
    private static final float LOW = 0.8f;
    private float mLift, mGrabbed, mFling, mCornerNow, mLow;
    @Nullable private android.animation.TimeAnimator mGlide;
    private boolean mFree, mLeaving, mRising, mRounded, mWouldOpen, mHeld;
    private final Runnable mHold = () -> {
        mHeld = true;
        Haptics.longPress(this);
        customize();
    };
    private final android.graphics.drawable.Drawable mRim;
    private final SpringAnimation mFall = new SpringAnimation(new FloatValueHolder(0f))
            .setSpring(new SpringForce(0f).setStiffness(260f).setDampingRatio(1f)).setMaxValue(0f);
    @Nullable private VelocityTracker mVelocity;

    public MeeTuneLockFace(Context c, @Nullable Host host) {
        super(c);
        mHost = host;
        mDensity = getResources().getDisplayMetrics().density;
        mSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        setBackgroundColor(Color.BLACK);
        setMotionEventSplittingEnabled(false);

        mRim = com.newtube.mobile.ui.common.GlassView.rim(dp(SHEET_CORNER), mDensity);
        mFall.setMinimumVisibleChange(1f);
        mFall.addUpdateListener((animation, value, velocity) -> lift(value));
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), mCornerNow);
            }
        });
        mPicture = new Picture(c);
        mVideo = new TextureView(c);
        mVideo.setAlpha(0f);
        mVeil = new Veil(c);
        mLyrics = new MeeTuneLockLyrics(c, host == null ? null : ms -> host.seek(ms));
        mLyrics.setPadding(dp(28), 0, dp(28), 0);
        mLyrics.setVisibility(INVISIBLE);
        mLyrics.setAlpha(0f);

        mBlock = new LinearLayout(c);
        mBlock.setOrientation(LinearLayout.VERTICAL);
        mBlock.setClipChildren(false); // a handwritten digit may lean out of the clock
        mDate = text(20, 1);
        mClock = new Clock(c);
        mBattery = text(15, 1);
        mMessage = text(16, 2);
        mBattery.setPadding(0, dp(4), 0, 0);
        mMessage.setPadding(0, dp(4), 0, 0);
        for (TextView line : new TextView[]{mDate, mBattery, mMessage}) {
            line.setShadowLayer(dp(8), 0, dp(1), 0x52000000);
        }
        mBlock.addView(mDate);
        mBlock.addView(mClock);
        mBlock.addView(mBattery);
        mBlock.addView(mMessage);

        mCard = new Card(c);
        mHead = new LinearLayout(c);
        mHead.setGravity(Gravity.CENTER_VERTICAL);
        mHead.setPadding(dp(20), 0, dp(20), 0);
        mCardCover = new ImageView(c);
        mCardCover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mCardCover.setClipToOutline(true);
        mCardCover.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(8));
            }
        });
        LinearLayout.LayoutParams coverParams = new LinearLayout.LayoutParams(dp(46), dp(46));
        coverParams.setMarginEnd(dp(12));
        mHead.addView(mCardCover, coverParams);
        LinearLayout names = new LinearLayout(c);
        names.setOrientation(LinearLayout.VERTICAL);
        mTitle = text(18, 1);
        mTitle.setSingleLine(true); // a long one runs by, as on the player
        mTitle.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        mTitle.setMarqueeRepeatLimit(-1);
        mTitle.setHorizontalFadingEdgeEnabled(true);
        mTitle.setSelected(true);
        mArtist = text(17, 1);
        mArtist.setTextColor(0xA6FFFFFF);
        mArtist.setPadding(0, dp(3), 0, 0);
        names.addView(mTitle, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        names.addView(mArtist, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        mHead.addView(names, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        mCard.addView(mHead, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // Song time and transport run left to right in every language, like the player's.
        mProgressRow = new LinearLayout(c);
        mProgressRow.setLayoutDirection(LAYOUT_DIRECTION_LTR);
        mProgressRow.setGravity(Gravity.CENTER_VERTICAL);
        mProgressRow.setPadding(dp(19), 0, dp(19), 0);
        mPassed = text(14, 1);
        mLeft = text(14, 1);
        for (TextView time : new TextView[]{mPassed, mLeft}) {
            time.setTextDirection(TEXT_DIRECTION_LTR);
            time.setFontFeatureSettings("tnum");
            time.setTextColor(0xD9FFFFFF);
            time.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); // the bar says both
        }
        mPassed.setGravity(Gravity.START); // of a row that is always left to right
        mLeft.setGravity(Gravity.END);
        mBar = new Bar(c);
        mProgressRow.addView(mPassed, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT));
        mProgressRow.addView(mBar, new LinearLayout.LayoutParams(0, dp(48), 1f));
        mProgressRow.addView(mLeft, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        progressParams.topMargin = dp(8);
        mCard.addView(mProgressRow, progressParams);

        LinearLayout keys = new LinearLayout(c);
        keys.setLayoutDirection(LAYOUT_DIRECTION_LTR);
        keys.setPadding(dp(10), 0, dp(10), 0);
        mLike = new Key(c, Key.PLAIN);
        mRewind = new Key(c, Key.PLAIN);
        mPlay = new Key(c, Key.DISC);
        mForward = new Key(c, Key.PLAIN);
        mLyricsKey = new Key(c, Key.SQUARE);
        mRewind.icon(R.drawable.ic_meetune_rewind, 40);
        mForward.icon(R.drawable.ic_meetune_forward, 40);
        mLyricsKey.icon(R.drawable.ic_lock_lyrics, 27);
        mPlay.icon(R.drawable.ic_meetune_play, 34);
        mPlay.setContentDescription(c.getString(R.string.mobile_player_play));
        mRewind.setContentDescription(c.getString(R.string.mobile_player_previous));
        mForward.setContentDescription(c.getString(R.string.mobile_player_next));
        mLyricsKey.setContentDescription(c.getString(R.string.meetune_lyrics));
        Key[] row = {mLike, mRewind, mPlay, mForward, mLyricsKey};
        float[] weights = {58, 70, 80, 70, 58};
        for (int i = 0; i < row.length; i++) {
            keys.addView(row[i], new LinearLayout.LayoutParams(0, dp(56), weights[i]));
        }
        mCard.addView(keys, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        mStart = new Key(c, Key.ROUND);
        mEnd = new Key(c, Key.ROUND);
        mHint = text(12, 1);
        mHint.setText(R.string.meetune_lock_face_unlock);
        mHint.setTextColor(0x99FFFFFF);
        mHint.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);

        addView(mPicture);
        addView(mVideo);
        addView(mVeil);
        addView(mLyrics);
        addView(mBlock);
        addView(mCard);
        addView(mStart);
        addView(mEnd);
        addView(mHint);
        mFront = new View[]{mLyrics, mBlock, mCard, mStart, mEnd, mHint};

        if (host == null) {
            mVideo.setVisibility(GONE);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        } else {
            mLike.setOnClickListener(v -> host.like());
            mRewind.setOnClickListener(v -> host.previous());
            mPlay.setOnClickListener(v -> host.playPause());
            mForward.setOnClickListener(v -> host.next());
            mLyricsKey.setOnClickListener(v -> showLyrics(!mLyricsOn, true));
            mStart.setOnClickListener(v -> act(mStartAct));
            mEnd.setOnClickListener(v -> act(mEndAct));
            mHint.setOnClickListener(v -> host.unlock());
        }
        applyPrefs();
        if (host != null && MeeTuneLock.on(c, MeeTuneLock.LYRICS_FIRST)) {
            showLyrics(true, false);
        }
    }

    private void act(int action) {
        if (action == MeeTuneLock.ACT_LYRICS) {
            showLyrics(!mLyricsOn, true);
        } else if (mHost != null && action != MeeTuneLock.ACT_NONE) {
            mHost.shortcut(action);
        }
    }

    // ------------------------------------------------------------ the song

    public void setSong(@Nullable String title, @Nullable String artist, @Nullable Bitmap cover) {
        setText(mTitle, title != null ? title : "");
        setText(mArtist, artist != null ? artist : "");
        mArtist.setVisibility(TextUtils.isEmpty(artist) ? GONE : VISIBLE);
        if (cover == mGiven && cover != null) {
            return;
        }
        mGiven = cover;
        if (cover != null && Build.VERSION.SDK_INT >= 26 && cover.getConfig() == Bitmap.Config.HARDWARE) {
            cover = cover.copy(Bitmap.Config.ARGB_8888, false); // the blur reads its pixels
        }
        mCover = cover;
        mAccent = cover != null ? MeeTunePlayerSkin.accent(new BitmapDrawable(getResources(), cover)) : NO_COLOUR;
        mFrost.light = cover != null ? mAccent : 0;
        mCard.invalidate();
        mCardCover.setImageBitmap(cover);
        applyCardCover();
        mBar.style();
        mClock.style();
        showStill();
    }

    public void setWords(@Nullable MeeTuneLock.Words words, boolean loading) {
        mLyrics.setWords(words, loading);
    }

    /** Called about 4 times a second: only what changed is touched. */
    public void update(long positionMs, long durationMs, boolean playing, boolean liked) {
        if (!mStateKnown || playing != mPlaying) {
            mPlaying = playing;
            mPlay.icon(playing ? R.drawable.ic_meetune_pause : R.drawable.ic_meetune_play, 34);
            mPlay.setContentDescription(getContext().getString(playing ? R.string.mobile_player_pause : R.string.mobile_player_play));
            retick();
        }
        if (!mStateKnown || liked != mLiked) {
            mLiked = liked;
            applyLike();
        }
        mStateKnown = true;
        mPosition = Math.max(0, positionMs);
        if (durationMs != mDuration) {
            mDuration = durationMs;
            mShownSecond = mShownLeft = -1;
            sizeTimes();
        }
        showTime(mBar.held() ? mBar.heldMs() : mPosition);
        mBar.moved();
        if (mLyric > 0f) {
            mLyrics.setPosition(mPosition, playing);
        }
    }

    private boolean timed() {
        return mDuration > 0;
    }

    private void showTime(long ms) {
        if (!timed()) {
            if (mShownSecond != -2) {
                mShownSecond = mShownLeft = -2;
                mPassed.setText("");
                mLeft.setText("");
            }
            return;
        }
        long second = Math.min(ms, mDuration) / 1000;
        long left = Math.max(0, mDuration / 1000 - second);
        if (second != mShownSecond || left != mShownLeft) {
            mShownSecond = second;
            mShownLeft = left;
            mPassed.setText(clockTime(second));
            mLeft.setText("-" + clockTime(left));
        }
    }

    private String clockTime(long seconds) {
        return seconds >= 3600
                ? String.format(mLocale, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                : String.format(mLocale, "%d:%02d", seconds / 60, seconds % 60);
    }

    /** Both times keep one width, so the bar never moves and a new second needs no layout. */
    private void sizeTimes() {
        String widest = mDuration >= 3600_000 ? "-0:00:00" : mDuration >= 600_000 ? "-00:00" : "-0:00";
        int width = (int) Math.ceil(mPassed.getPaint().measureText(widest)) + dp(2);
        if (mPassed.getLayoutParams().width != width) {
            mPassed.getLayoutParams().width = width;
            mLeft.getLayoutParams().width = width;
            mPassed.requestLayout();
            mLeft.requestLayout();
        }
    }

    private void applyLike() {
        boolean heart = MeeTuneLock.get(getContext(), MeeTuneLock.FAVOURITE) == 1;
        mLike.icon(heart ? (mLiked ? R.drawable.ic_meetune_heart_filled : R.drawable.ic_meetune_heart)
                : mLiked ? R.drawable.ic_meetune_star_filled : R.drawable.ic_meetune_star, 26);
        mLike.tint(heart && mLiked ? HEART : Color.WHITE);
        mLike.setContentDescription(getContext().getString(mLiked ? R.string.meetune_car_unlike : R.string.meetune_like));
    }

    // --------------------------------------------------------- the moving picture

    /** The owner plays a muted looping clip into it, while {@link #wantsVideo()}. */
    public TextureView video() {
        return mVideo;
    }

    /** True while the wallpaper is the moving picture and motion is on. */
    public boolean wantsVideo() {
        return mHost != null && mWallpaper == 0 && mMotion;
    }

    /** Stops or resumes everything that moves behind the card. The owner reads {@link #wantsVideo()} after it. */
    public void setMotion(boolean on) {
        if (on != mMotion) {
            mMotion = on;
            applyVideo();
        }
    }

    public void setVideoShape(int width, int height) {
        if (width != mVideoWidth || height != mVideoHeight) {
            mVideoWidth = width;
            mVideoHeight = height;
            requestLayout(); // the clip's view itself is made larger than the screen: a crop with no matrix
        }
    }

    public void setVideoShown(boolean shown) {
        if (shown != mVideoWanted) {
            mVideoWanted = shown;
            applyVideo();
        }
    }

    private void applyVideo() {
        boolean shown = mVideoWanted && wantsVideo();
        if (shown != mVideoShown) {
            mVideoShown = shown;
            mVideo.animate().alpha(shown ? 1f : 0f).setDuration(LYRICS_MS).setInterpolator(Motion.STANDARD).start();
            if (!shown || !sampleVideo(true)) {
                sampleStill(true);
            }
        }
        retick();
    }

    /** Copies the clip's frame on screen into the blur; false when there is none. */
    private boolean sampleVideo(boolean melt) {
        int w = mVeil.smallWidth(), h = mVeil.smallHeight();
        if (w == 0 || !mVideo.isAvailable()) {
            return false;
        }
        float fw = mVideoWidth > 0 ? mVideoWidth : w, fh = mVideoHeight > 0 ? mVideoHeight : h;
        float scale = Math.max(w / fw, h / fh);
        int gw = Math.max(w, Math.round(fw * scale)), gh = Math.max(h, Math.round(fh * scale));
        if (mGrab == null || mGrab.getWidth() != gw || mGrab.getHeight() != gh) {
            mGrab = Bitmap.createBitmap(gw, gh, Bitmap.Config.ARGB_8888);
        }
        mVideo.getBitmap(mGrab);
        mVeil.load(mGrab, (gw - w) / 2, (gh - h) / 2, melt);
        return true;
    }

    private void sampleStill(boolean melt) {
        int w = mVeil.smallWidth(), h = mVeil.smallHeight();
        if (w == 0) {
            return;
        }
        Bitmap small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(small);
        canvas.drawColor(Color.BLACK);
        if (mStill != null) {
            Matrix matrix = new Matrix();
            crop(matrix, mStill, w, h);
            canvas.drawBitmap(mStill, matrix, new Paint(Paint.FILTER_BITMAP_FLAG));
        }
        mVeil.load(small, 0, 0, melt);
        small.recycle();
    }

    private static void crop(Matrix matrix, Bitmap bitmap, int w, int h) {
        float scale = Math.max(w / (float) bitmap.getWidth(), h / (float) bitmap.getHeight());
        matrix.setScale(scale, scale);
        matrix.postTranslate((w - bitmap.getWidth() * scale) / 2f, (h - bitmap.getHeight() * scale) / 2f);
    }

    // ------------------------------------------------------------- the still picture

    /** Puts up what the wallpaper setting asks for, behind the clip too. */
    private void showStill() {
        Bitmap still = mCover;
        if (mWallpaper == 4) {
            still = null;
        } else if (mWallpaper == 5) {
            loadPhoto();
            still = mPhoto != null ? mPhoto : mCover;
        }
        if (mWallpaper == 3 || (still == null && mWallpaper != 4)) {
            if (mColours == null || mColoursFrom != mAccent) {
                mColours = colours(mAccent);
                mColoursFrom = mAccent;
            }
            still = mColours;
        }
        if (still != mStill || !mPicture.mAny) {
            boolean first = !mPicture.mAny;
            mStill = still;
            mPicture.show(still, !first);
            if (!mVideoShown) {
                sampleStill(!first);
            }
        }
    }

    /** Soft blobs of the cover's colour and its neighbours; small, as it is stretched over the screen. */
    private static Bitmap colours(int accent) {
        float[] hsv = new float[3];
        Color.colorToHSV(accent, hsv);
        float hue = hsv[0], sat = hsv[1] < 0.05f ? hsv[1] : Math.min(0.8f, hsv[1] + 0.1f);
        int w = 90, h = 160;
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Color.HSVToColor(new float[]{hue, sat, 0.26f}));
        Paint paint = new Paint(Paint.DITHER_FLAG);
        float[][] blobs = {{0.1f, 0.12f, 1.1f, 0f, 0.62f}, {1f, 0.42f, 1f, 28f, 0.5f}, {0f, 0.75f, 1f, -32f, 0.42f}, {0.8f, 1f, 0.8f, 10f, 0.2f}};
        for (float[] blob : blobs) {
            int colour = Color.HSVToColor(new float[]{(hue + blob[3] + 360f) % 360f, sat, blob[4]});
            paint.setShader(new RadialGradient(blob[0] * w, blob[1] * h, blob[2] * w, colour, colour & 0xFFFFFF, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
        }
        return bitmap;
    }

    /** Reads one's own photo off the main thread, once per file; the cover stands in until then. */
    private void loadPhoto() {
        int need = Math.max(getWidth(), getHeight());
        String path = MeeTuneLock.text(getContext(), MeeTuneLock.PHOTO);
        if (need == 0 && !path.isEmpty()) {
            return; // onSizeChanged asks again
        }
        String key = path.isEmpty() ? "" : path + new File(path).lastModified();
        if (key.equals(mPhotoKey)) {
            return;
        }
        mPhotoKey = key;
        if (path.isEmpty()) {
            mPhoto = null;
            return;
        }
        new Thread(() -> {
            Bitmap photo = decode(path, need);
            post(() -> {
                if (key.equals(mPhotoKey)) {
                    mPhoto = photo;
                    if (mWallpaper == 5) {
                        showStill();
                    }
                }
            });
        }, "lock-photo").start();
    }

    @Nullable
    private static Bitmap decode(String path, int need) {
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, options);
            int sample = 1;
            // Neither side of a crop needs more than the screen's long one; no photo is held larger than 3200.
            while (Math.min(options.outWidth, options.outHeight) / (sample * 2) >= need
                    || Math.max(options.outWidth, options.outHeight) / sample > 3200) {
                sample *= 2;
            }
            options.inJustDecodeBounds = false;
            options.inSampleSize = sample;
            Bitmap photo = BitmapFactory.decodeFile(path, options);
            if (photo == null) {
                return null;
            }
            int turned = new ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            int degrees = turned == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : turned == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                    : turned == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
            if (degrees == 0) {
                return photo;
            }
            Matrix matrix = new Matrix();
            matrix.setRotate(degrees);
            return Bitmap.createBitmap(photo, 0, 0, photo.getWidth(), photo.getHeight(), matrix, true);
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    // --------------------------------------------------------------- what moves

    private final Runnable mTick = new Runnable() {
        @Override
        public void run() {
            boolean drifting = drifting(), sampling = sampling();
            if (!drifting && !sampling) {
                mTicking = false;
                return;
            }
            if (drifting) {
                mDriftPhase += STEP_MS / 1000f;
                mPicture.drift(mDriftPhase);
            }
            if (sampling) {
                mStep = (mStep + 1) % SAMPLE_STEPS;
                if (mStep == 0) {
                    sampleVideo(false);
                }
                if (!mVeil.melting()) {
                    mVeil.melt((mStep + 1) / (float) SAMPLE_STEPS);
                }
            }
            postDelayed(this, STEP_MS);
        }
    };

    /** Starts the ticking if something should move; it ends by itself once nothing should. */
    private void retick() {
        if (!mTicking && (drifting() || sampling())) {
            mTicking = true;
            postDelayed(mTick, STEP_MS);
        }
    }

    private boolean drifting() {
        return mSeen && mPlaying && mMotion && mDrift && !mVideoShown && mStill != null && mWallpaper != 2 && mLyric < 1f && animates();
    }

    private boolean sampling() {
        return mSeen && mPlaying && mVideoShown && mHost != null && mVeil.shows()
                && !mLifting && !mLeaving && !mRising; // reading the picture back would cost the swipe its frames
    }

    private static boolean animates() {
        return Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled();
    }

    // ----------------------------------------------------------------- lyrics

    public boolean lyricsShown() {
        return mLyricsOn;
    }

    /** The clock fades away, the whole picture blurs and the lyrics come in over it; or back. */
    public void showLyrics(boolean on, boolean animate) {
        if (on == mLyricsOn && mLyricAnimator == null) {
            return;
        }
        mLyricsOn = on;
        mLyricsKey.on(on, animate);
        setShortcutOn(MeeTuneLock.ACT_LYRICS, on);
        if (mLyricAnimator != null) {
            mLyricAnimator.cancel();
            mLyricAnimator = null;
        }
        if (on) {
            mLyrics.setPosition(Math.max(0, mPosition), mPlaying);
            if (mVideoShown && !mVeil.shows()) {
                sampleVideo(false); // nothing was copied while no blur showed
            }
        }
        if (!animate || !animates()) {
            lyric(on ? 1f : 0f);
            return;
        }
        ValueAnimator animator = ValueAnimator.ofFloat(mLyric, on ? 1f : 0f);
        animator.setDuration(LYRICS_MS);
        animator.setInterpolator(Motion.STANDARD);
        animator.addUpdateListener(a -> {
            float now = (float) a.getAnimatedValue();
            lyric(now);
            if (a.getAnimatedFraction() >= 1f && mLyricAnimator == a) {
                mLyricAnimator = null;
            }
        });
        mLyricAnimator = animator;
        animator.start();
    }

    private void lyric(float now) {
        mLyric = now;
        mVeil.cover(now);
        float clock = Math.max(0f, 1f - now * 1.8f);
        mBlock.setAlpha(clock);
        mBlock.setScaleX(0.96f + 0.04f * clock);
        mBlock.setScaleY(0.96f + 0.04f * clock);
        mBlock.setVisibility(clock > 0f ? VISIBLE : INVISIBLE);
        float words = Math.max(0f, (now - 0.25f) / 0.75f);
        mLyrics.setAlpha(words);
        mLyrics.setVisibility(words > 0f ? VISIBLE : INVISIBLE);
        retick();
    }

    // ----------------------------------------------------------------- choices

    public void setShortcutOn(int action, boolean on) {
        if (action <= MeeTuneLock.ACT_NONE || action >= mOn.length) {
            return;
        }
        mOn[action] = on;
        if (action == mStartAct) {
            mStart.on(on, true);
        }
        if (action == mEndAct) {
            mEnd.on(on, true);
        }
    }

    /** Reads {@link MeeTuneLock} again and puts every choice on; also called live while a setting changes. */
    public void applyPrefs() {
        Context c = getContext();
        mLocale = getResources().getConfiguration().locale;
        Typeface medium = AppFont.medium(c);
        Typeface regular = AppFont.regular(c);
        mDate.setTypeface(medium);
        mBattery.setTypeface(medium);
        mMessage.setTypeface(regular);
        mTitle.setTypeface(medium);
        mArtist.setTypeface(regular);
        mPassed.setTypeface(regular);
        mLeft.setTypeface(regular);
        mHint.setTypeface(regular);

        mClock.setVisibility(MeeTuneLock.on(c, MeeTuneLock.CLOCK) ? VISIBLE : GONE);
        mClock.style();
        int align = MeeTuneLock.get(c, MeeTuneLock.CLOCK_ALIGN);
        int gravity = align == 1 ? Gravity.START : align == 2 ? Gravity.END : Gravity.CENTER_HORIZONTAL;
        mBlock.setGravity(gravity);
        for (TextView line : new TextView[]{mDate, mBattery, mMessage}) {
            line.setGravity(gravity);
        }
        mSeconds = MeeTuneLock.on(c, MeeTuneLock.CLOCK_SECONDS);
        int date = MeeTuneLock.get(c, MeeTuneLock.DATE);
        mDate.setVisibility(date == 0 ? GONE : VISIBLE);
        mDateFormat = date == 0 ? null : new SimpleDateFormat(DateFormat.getBestDateTimePattern(mLocale,
                date == 2 ? "EEEEdMMMM" : date == 3 ? "ddMMyyyy" : "EEEdMMM"), mLocale);
        mBattery.setVisibility(MeeTuneLock.on(c, MeeTuneLock.BATTERY) ? VISIBLE : GONE);
        String message = MeeTuneLock.text(c, MeeTuneLock.MESSAGE).trim();
        setText(mMessage, message);
        mMessage.setVisibility(message.isEmpty() ? GONE : VISIBLE);
        mTimeFormat = null;
        mSpokenMinute = -1;
        if (mReceiving) {
            stopClock(); // the battery may have to be listened to now
            startClock();
        } else {
            showClock();
        }

        mCard.style();
        applyCardCover();
        int centre = MeeTuneLock.get(c, MeeTuneLock.CARD_ALIGN) == 0 ? Gravity.CENTER_HORIZONTAL : Gravity.START;
        mTitle.setGravity(centre);
        mArtist.setGravity(centre);
        boolean times = MeeTuneLock.on(c, MeeTuneLock.TIMES);
        mPassed.setVisibility(times ? VISIBLE : GONE);
        mLeft.setVisibility(times ? VISIBLE : GONE);
        mProgressRow.setVisibility(MeeTuneLock.get(c, MeeTuneLock.PROGRESS) == 3 ? GONE : VISIBLE);
        mBar.style();
        sizeTimes();
        mShownSecond = mShownLeft = -1;
        showTime(Math.max(0, mPosition));
        applyLike();
        boolean favourite = MeeTuneLock.get(c, MeeTuneLock.FAVOURITE) != 2, words = MeeTuneLock.on(c, MeeTuneLock.LYRICS_BUTTON);
        int gone = favourite || words ? INVISIBLE : GONE; // one alone leaves the other's place, so pause stays in the middle
        mLike.setVisibility(favourite ? VISIBLE : gone);
        mLyricsKey.setVisibility(words ? VISIBLE : gone);
        int skip = MeeTuneLock.on(c, MeeTuneLock.SKIP) ? VISIBLE : GONE;
        mRewind.setVisibility(skip);
        mForward.setVisibility(skip);

        mStartAct = shortcut(mStart, MeeTuneLock.get(c, MeeTuneLock.LEFT), MeeTuneLock.get(c, MeeTuneLock.LEFT_ICON));
        mEndAct = shortcut(mEnd, MeeTuneLock.get(c, MeeTuneLock.RIGHT), MeeTuneLock.get(c, MeeTuneLock.RIGHT_ICON));

        mLyrics.applyPrefs();
        mWallpaper = MeeTuneLock.get(c, MeeTuneLock.WALLPAPER);
        mDrift = MeeTuneLock.on(c, MeeTuneLock.DRIFT);
        if (!mDrift || !mMotion) {
            mPicture.rest();
            mDriftPhase = 0f;
        }
        showStill();
        mVeil.style();
        applyVideo();
        requestLayout();
    }

    private void applyCardCover() {
        mCardCover.setVisibility(mCover != null && MeeTuneLock.on(getContext(), MeeTuneLock.CARD_COVER) ? VISIBLE : GONE);
    }

    /** The icons a round button can wear, by {@link MeeTuneLock#LEFT_ICON}; the first is the action's own. */
    static final int[] ICONS = {0, R.drawable.ic_meetune_mark, R.drawable.ic_badge_music, R.drawable.ic_lock_bells,
            R.drawable.ic_lock_snowflake, R.drawable.ic_lock_tree, R.drawable.ic_meetune_star_filled,
            R.drawable.ic_effects_sparkle, R.drawable.ic_meetune_heart_filled};

    /** The icon of what a round button does (ACT_*), 0 for none. */
    static int actionIcon(int action) {
        switch (action) {
            case MeeTuneLock.ACT_TORCH: return R.drawable.ic_lock_torch;
            case MeeTuneLock.ACT_MOTION: return R.drawable.ic_meetune_mark;
            case MeeTuneLock.ACT_LYRICS: return R.drawable.ic_lock_lyrics;
            case MeeTuneLock.ACT_CAMERA: return R.drawable.ic_lock_camera;
            case MeeTuneLock.ACT_SLEEP: return R.drawable.ic_player_sleep_timer;
            case MeeTuneLock.ACT_REPEAT: return R.drawable.ic_player_repeat;
            default: return 0;
        }
    }

    private static int actionName(int action) {
        switch (action) {
            case MeeTuneLock.ACT_TORCH: return R.string.meetune_lock_face_torch;
            case MeeTuneLock.ACT_MOTION: return R.string.meetune_lock_face_motion;
            case MeeTuneLock.ACT_LYRICS: return R.string.meetune_lyrics;
            case MeeTuneLock.ACT_CAMERA: return R.string.meetune_lock_face_camera;
            case MeeTuneLock.ACT_SLEEP: return R.string.mobile_player_sleep_timer;
            default: return R.string.meetune_car_repeat;
        }
    }

    private int shortcut(Key key, int action, int look) {
        int icon = actionIcon(action);
        if (icon == 0) {
            key.setVisibility(GONE);
            return MeeTuneLock.ACT_NONE;
        }
        if (look > 0 && look < ICONS.length) {
            icon = ICONS[look];
        }
        key.icon(icon, icon == R.drawable.ic_player_sleep_timer ? 25 : 28);
        key.setContentDescription(getContext().getString(actionName(action)));
        key.on(mOn[action], false);
        key.setVisibility(VISIBLE);
        return action;
    }

    // ------------------------------------------------------------------- clock

    private final BroadcastReceiver mTimeChanged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
                showBattery(intent);
                return;
            }
            if (!Intent.ACTION_TIME_TICK.equals(intent.getAction())) {
                mTimeFormat = null; // the zone, or the phone's 12 or 24 hours, may be another
                mSpokenMinute = -1;
            }
            showClock();
        }
    };

    private final Runnable mSecond = new Runnable() {
        @Override
        public void run() {
            showClock();
            postDelayed(this, 1000 - System.currentTimeMillis() % 1000);
        }
    };

    private void startClock() {
        if (!mReceiving) {
            mReceiving = true;
            IntentFilter filter = new IntentFilter(Intent.ACTION_TIME_TICK);
            filter.addAction(Intent.ACTION_TIME_CHANGED);
            filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            if (mHost != null && mBattery.getVisibility() == VISIBLE) {
                filter.addAction(Intent.ACTION_BATTERY_CHANGED);
            }
            getContext().getApplicationContext().registerReceiver(mTimeChanged, filter);
            mTimeFormat = null;
            mSpokenMinute = -1;
        }
        removeCallbacks(mSecond);
        if (mSeconds) {
            mSecond.run();
        } else {
            showClock();
        }
    }

    private void stopClock() {
        removeCallbacks(mSecond);
        if (mReceiving) {
            mReceiving = false;
            getContext().getApplicationContext().unregisterReceiver(mTimeChanged);
        }
    }

    private void showClock() {
        long now = System.currentTimeMillis();
        long minute = now / 60_000;
        if (mTimeFormat == null) {
            int hours = MeeTuneLock.get(getContext(), MeeTuneLock.CLOCK_HOURS);
            boolean day = hours == 2 || (hours == 0 && DateFormat.is24HourFormat(getContext()));
            mTimeFormat = new SimpleDateFormat((day ? "HH:mm" : "h:mm") + (mSeconds ? ":ss" : ""), mLocale);
            mTimeFormat.setTimeZone(TimeZone.getDefault());
            if (mDateFormat != null) {
                mDateFormat.setTimeZone(TimeZone.getDefault());
            }
        }
        Date date = new Date(now);
        mClock.show(mTimeFormat.format(date));
        if (minute != mSpokenMinute) {
            mSpokenMinute = minute;
            mClock.setContentDescription(DateUtils.formatDateTime(getContext(), now, DateUtils.FORMAT_SHOW_TIME));
            if (mDateFormat != null) {
                setText(mDate, mDateFormat.format(date));
            }
            if (mBattery.getVisibility() == VISIBLE) {
                showBattery(getContext().getApplicationContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)));
            }
        }
    }

    private void showBattery(@Nullable Intent battery) {
        if (battery == null) {
            return;
        }
        int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (level < 0 || scale <= 0) {
            return;
        }
        String percent = NumberFormat.getPercentInstance(mLocale).format(level / (double) scale);
        boolean charging = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        setText(mBattery, charging ? getContext().getString(R.string.meetune_lock_face_charging, percent) : percent);
    }

    // ------------------------------------------------------------ on and off screen

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        seen();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        seen();
        if (mVeil.melting()) {
            mVeil.stop();
            mVeil.melt(1f);
        }
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        mShown = isVisible;
        seen();
    }

    private boolean mShown;

    private void seen() {
        boolean seen = mShown && isAttachedToWindow();
        if (seen == mSeen) {
            return;
        }
        mSeen = seen;
        if (seen) {
            startClock();
            retick();
        } else {
            stopClock();
            removeCallbacks(mTick);
            mTicking = false;
        }
    }

    // ------------------------------------------------------------------ layout

    /** The system bars, in pixels. */
    public void setInsets(int top, int bottom) {
        if (top != mInsetTop || bottom != mInsetBottom) {
            mInsetTop = top;
            mInsetBottom = bottom;
            requestLayout();
        }
    }

    private static int exactly(int size) {
        return MeasureSpec.makeMeasureSpec(Math.max(0, size), MeasureSpec.EXACTLY);
    }

    private static int atMost(int size) {
        return MeasureSpec.makeMeasureSpec(Math.max(0, size), MeasureSpec.AT_MOST);
    }

    private int cardWidth(int w, int h) {
        return w > h ? Math.min(w / 2 - dp(28), dp(420)) : Math.min(w - dp(28), dp(440));
    }

    private int keysBottom(int h) {
        return h - Math.max(mInsetBottom + dp(6), dp(30));
    }

    private int cardBottom(int w, int h) {
        if (mStartAct == MeeTuneLock.ACT_NONE && mEndAct == MeeTuneLock.ACT_NONE) {
            return h - mInsetBottom - dp(52); // only the hint is under it
        }
        return keysBottom(h) - dp(56) - (w > h ? dp(12) : dp(21));
    }

    private int cardTop(int w, int h) {
        return Math.max(mInsetTop + dp(4), cardBottom(w, h) - mCard.getMeasuredHeight());
    }

    private int blockTop(int h) {
        return Math.max(mInsetTop + dp(8), Math.round(h * 0.1f));
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec), h = MeasureSpec.getSize(heightSpec);
        setMeasuredDimension(w, h);
        boolean wide = w > h;
        mPicture.measure(exactly(w), exactly(h));
        mVeil.measure(exactly(w), exactly(h));
        if (mVideo.getVisibility() != GONE) {
            float scale = mVideoWidth > 0 && mVideoHeight > 0 ? Math.max(w / (float) mVideoWidth, h / (float) mVideoHeight) : 0f;
            mVideo.measure(exactly(scale > 0f ? Math.round(mVideoWidth * scale) : w), exactly(scale > 0f ? Math.round(mVideoHeight * scale) : h));
        }
        int cardWidth = cardWidth(w, h);
        mCard.measure(exactly(cardWidth), atMost(cardBottom(w, h) - mInsetTop - dp(4)));
        mStart.measure(exactly(dp(56)), exactly(dp(56)));
        mEnd.measure(exactly(dp(56)), exactly(dp(56)));
        int cardTop = cardTop(w, h);

        // The clock takes what the other lines leave, and shrinks for it.
        int blockWidth = wide ? w / 2 - dp(40) : w - dp(48);
        int room = wide ? h - mInsetTop - mInsetBottom - dp(24) : cardTop - blockTop(h) - dp(12);
        mClock.room(Math.min(dp(150), Math.min(wide ? w / 2 : w, h) * 0.29f), room);
        mClock.forceLayout();
        mBlock.forceLayout();
        mBlock.measure(exactly(blockWidth), atMost(room));
        int others = 0;
        for (View line : new View[]{mDate, mBattery, mMessage}) {
            if (line.getVisibility() != GONE) {
                line.measure(exactly(blockWidth), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                others += line.getMeasuredHeight();
            }
        }
        if (mClock.getVisibility() != GONE && mClock.getMeasuredHeight() + others > room) {
            mClock.room(mClock.mBase, room - others);
        }
        mClock.forceLayout();
        mBlock.forceLayout();
        mBlock.measure(exactly(blockWidth), atMost(room));

        int lyricsTop = mInsetTop + dp(4);
        int lyricsBottom = wide ? h - mInsetBottom - dp(8) : cardTop - dp(6);
        mLyrics.measure(exactly(wide ? w / 2 - dp(14) : w), exactly(lyricsBottom - lyricsTop));
        mHint.setPadding(0, 0, 0, Math.max(mInsetBottom, dp(6)) - Math.max(mInsetBottom - dp(4), 0));
        mHint.measure(atMost((wide ? cardWidth : w) - 2 * (keysSide(w) + dp(60))), exactly(dp(48)));
    }

    /** From the side to a round button, on the screen or, when wide, on the card's column. */
    private int keysSide(int w) {
        return w > getMeasuredHeight() ? dp(8) : Math.round(w * 0.135f);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int w = right - left, h = bottom - top;
        boolean wide = w > h;
        mPicture.layout(0, 0, w, h);
        mVeil.layout(0, 0, w, h);
        if (mVideo.getVisibility() != GONE) {
            int vx = (w - mVideo.getMeasuredWidth()) / 2, vy = (h - mVideo.getMeasuredHeight()) / 2;
            mVideo.layout(vx, vy, vx + mVideo.getMeasuredWidth(), vy + mVideo.getMeasuredHeight());
        }
        int cardWidth = mCard.getMeasuredWidth();
        int column = wide ? w / 2 : 0, columnWidth = w - column;
        int cardLeft = column + (columnWidth - cardWidth) / 2;
        int cardTop = cardTop(w, h);
        if (wide) { // card and buttons together sit in the middle of the height, when there is room
            cardTop -= Math.max(0, (cardTop - mInsetTop - dp(4)) / 2);
        }
        place(mCard, cardLeft, cardTop);
        int keysTop = wide ? cardTop + mCard.getMeasuredHeight() + dp(12) : keysBottom(h) - dp(56);
        int side = keysSide(w), rowLeft = wide ? cardLeft : 0, rowRight = wide ? cardLeft + cardWidth : w;
        place(mStart, rowLeft + side, keysTop);
        place(mEnd, rowRight - side - dp(56), keysTop);
        place(mHint, (rowLeft + rowRight - mHint.getMeasuredWidth()) / 2, h - Math.max(mInsetBottom - dp(4), 0) - dp(48));
        if (wide) {
            place(mBlock, dp(28), mInsetTop + Math.max(dp(8), (h - mInsetTop - mInsetBottom - mBlock.getMeasuredHeight()) / 2));
        } else {
            place(mBlock, dp(24), blockTop(h));
        }
        place(mLyrics, wide ? dp(14) : 0, mInsetTop + dp(4));
    }

    private static void place(View view, int x, int y) {
        view.layout(x, y, x + view.getMeasuredWidth(), y + view.getMeasuredHeight());
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        setClipBounds(new Rect(0, 0, w, h)); // a drifting picture and a wide clip stay inside, in the preview too
        mVeil.shape(w, h);
        if (!mVideoShown || !sampleVideo(false)) {
            sampleStill(false);
        }
        if (mWallpaper == 5) {
            showStill(); // the photo waits for a size
        }
    }

    // ------------------------------------------------------------------- touch

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        return mHost != null && !mLeaving && !mRising && super.dispatchTouchEvent(event); // a preview is only looked at
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                startSwipe(event);
                return false;
            case MotionEvent.ACTION_MOVE:
                return lifts(event);
            case MotionEvent.ACTION_POINTER_DOWN:
                removeCallbacks(mHold);
                return mLifting || mHeld;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                endSwipe(false);
                return mHeld; // a held line of the lyrics is not tapped too
            default:
                return mLifting;
        }
    }

    private void startSwipe(MotionEvent event) {
        endVelocity();
        mVelocity = VelocityTracker.obtain();
        track(event);
        mDownX = event.getRawX();
        mDownY = event.getRawY();
        mLifting = false;
        mHeld = false;
        mFling = 0f;
        float x = event.getX(), y = event.getY();
        if (!on(mCard, x, y) && !on(mStart, x, y) && !on(mEnd, x, y)) {
            postDelayed(mHold, ViewConfiguration.getLongPressTimeout());
        }
        boolean onLyrics = mLyrics.getVisibility() == VISIBLE && x >= mLyrics.getLeft() && x < mLyrics.getRight()
                && y >= mLyrics.getTop() && y < mLyrics.getBottom();
        mFromFoot = !onLyrics && (y > getHeight() * 0.62f || (getWidth() > getHeight() && x > getWidth() / 2f));
    }

    private void customize() {
        if (mHost != null) {
            mHost.customize();
        }
    }

    private static boolean on(View view, float x, float y) {
        return view.getVisibility() == VISIBLE && x >= view.getLeft() && x < view.getRight()
                && y >= view.getTop() && y < view.getBottom();
    }

    /** The face moves under the finger, so its own coordinates move too: the speed is the screen's. */
    private void track(MotionEvent event) {
        if (mVelocity != null) {
            MotionEvent onScreen = MotionEvent.obtain(event);
            onScreen.offsetLocation(event.getRawX() - event.getX(), event.getRawY() - event.getY());
            mVelocity.addMovement(onScreen);
            onScreen.recycle();
        }
    }

    /** True once the finger clearly goes up from the foot. */
    private boolean lifts(MotionEvent event) {
        track(event);
        float up = mDownY - event.getRawY();
        if (mHeld) {
            return true;
        }
        if (Math.hypot(up, event.getRawX() - mDownX) > mSlop) {
            removeCallbacks(mHold);
        }
        if (!mLifting && mFromFoot && up > mSlop && up > 1.5f * Math.abs(event.getRawX() - mDownX)) {
            mLifting = true;
            mFree = mHost != null && mHost.opensAtOnce();
            mWouldOpen = false;
            mFall.cancel();
            mGrabbed = mLift; // caught on its way back down
        }
        return mLifting;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                return true; // the empty places too: a swipe up may begin there
            case MotionEvent.ACTION_MOVE:
                if (lifts(event) && !mHeld) {
                    float up = Math.max(0f, mDownY - event.getRawY() - mSlop);
                    if (!mFree) { // a question comes first: it gives, but only so far
                        float reach = dp(150);
                        up = reach * (1f - 1f / (1f + up / (reach * 1.6f)));
                    }
                    lift(Math.min(0f, mGrabbed - up));
                    boolean would = mDownY - event.getRawY() > dp(110);
                    if (would != mWouldOpen) {
                        mWouldOpen = would;
                        Haptics.threshold(this, would);
                    }
                }
                return true;
            case MotionEvent.ACTION_UP:
                float up = mDownY - event.getRawY();
                boolean unlock = false;
                if (mLifting && mVelocity != null) {
                    track(event);
                    mVelocity.computeCurrentVelocity(1000);
                    mFling = mVelocity.getYVelocity();
                    unlock = -mFling > dp(700) || (up > dp(110) && -mFling > -dp(100));
                }
                endSwipe(unlock);
                return true;
            case MotionEvent.ACTION_CANCEL:
                endSwipe(false);
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                removeCallbacks(mHold);
                return true;
            default:
                return true;
        }
    }

    /**
     * The swipe, {@code y} up from rest (below 0): what is on the glass goes up with the finger, the clock behind
     * the card, and thins out; then the wallpaper clears and the player comes to rest behind it. With a question
     * still to come the pieces only move.
     */
    private void lift(float y) {
        mLift = y;
        float gone = (mFree || mLeaving) && getHeight() > 0 ? Math.min(1f, -y / reach()) : 0f;
        for (View view : mFront) {
            view.setTranslationY(view == mBlock || view == mLyrics ? 0.55f * y : 0.9f * y);
            if (Build.VERSION.SDK_INT >= 29) { // apart from the scale and alpha the lyrics and the wobble set
                Matrix smaller = null;
                if (gone > 0f) {
                    smaller = new Matrix();
                    float scale = 1f - 0.1f * gone;
                    smaller.setScale(scale, scale, view.getWidth() / 2f, view.getHeight() / 2f);
                }
                view.setAnimationMatrix(smaller);
                view.setTransitionAlpha(1f - ease(gone / 0.5f));
            }
        }
        setAlpha(1f - ease((gone - 0.35f) / 0.57f)); // the pieces first: two sets of buttons showed through each other
        if (mHost != null) {
            mHost.cleared(gone);
        }
    }

    /** How far up the finger has it all gone. */
    private float reach() {
        return 0.42f * getHeight();
    }

    private static float ease(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t * t * (3f - 2f * t);
    }

    /**
     * One frame of the way in or out, as a short's (MobilePlaybackActivity.poseShort): a rounded card,
     * {@code low} (0 to {@link #LOW}) of the screen below its place.
     */
    private void pose(float low) {
        mLow = low;
        int w = getWidth(), h = getHeight();
        float scale = 1f - 0.55f * low;
        setPivotX(w / 2f);
        setPivotY(0f);
        setScaleX(scale);
        setScaleY(scale);
        setTranslationY(h * low);
        float shown = Math.min(1f, (LOW - low) / (0.2f * LOW)); // in at the very foot
        setAlpha(shown * shown);
        float round = Math.min(1f, low * 8f);
        mCornerNow = dp(SHEET_CORNER) * round;
        boolean moving = low > 0f;
        if (moving != mRounded) {
            mRounded = moving;
            setClipToOutline(moving);
        }
        invalidateOutline();
        mRim.setAlpha(Math.round(200 * round));
        invalidate();
        if (mHost != null) {
            mHost.lifted(low / LOW);
        }
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (mRounded) {
            mRim.setBounds(0, 0, getWidth(), getHeight());
            mRim.draw(canvas);
        }
    }

    /** Up from the foot of the screen, once it has drawn and its frames come on time (the first ones build it). */
    public void rise() {
        setAlpha(0f);
        mRising = true;
        postOnAnimation(new Runnable() {
            private long mFirst, mLast;
            private int mCalm;

            @Override
            public void run() {
                if (!isAttachedToWindow() || mLeaving) {
                    return;
                }
                long now = android.os.SystemClock.uptimeMillis();
                mCalm = now - mLast < 20 ? mCalm + 1 : 0;
                mLast = now;
                if (getHeight() > 0) {
                    pose(LOW);
                    // Whole and all but clear meanwhile: with nothing of it drawn, the glass was first built on the way
                    // up, and most of the way was not seen.
                    setTranslationY(0f);
                    setAlpha(0.01f);
                    mFirst = mFirst == 0 ? now : mFirst;
                }
                if (mFirst == 0 || mCalm < 3 && now - mFirst < 800) {
                    postOnAnimation(this);
                    return;
                }
                glide(LOW, 0f, () -> {
                    mRising = false;
                    retick();
                });
            }
        });
    }

    /** The short's own move: a spring that never overshoots, and a late frame is not skipped over. */
    private void glide(float from, float to, Runnable done) {
        if (mGlide != null) {
            mGlide.cancel(); // Back on its way up
        }
        float[] t = {animates() ? 0f : 1f};
        android.animation.TimeAnimator move = mGlide = new android.animation.TimeAnimator();
        move.setTimeListener((a, total, delta) -> {
            t[0] = Math.min(1f, t[0] + Math.min(delta, 20) / (float) GLIDE_MS);
            float x = t[0] * 9.2f;
            pose(t[0] == 1f ? to : to + (from - to) * (1f + x) * (float) Math.exp(-x));
            if (t[0] == 1f) {
                a.cancel();
                done.run();
            }
        });
        move.start();
    }

    private void endSwipe(boolean unlock) {
        removeCallbacks(mHold);
        endVelocity();
        boolean lifted = mLifting;
        mLifting = false;
        if (unlock && mHost != null) {
            Haptics.click(this);
            mHost.unlock();
            if (!mLeaving) { // the keypad comes over it first; then it settles, unseen
                postDelayed(this::fall, 350);
            }
        } else if (lifted) {
            fall();
        }
    }

    private void fall() {
        if (!mLeaving && !mLifting && mLift != 0f) {
            mFall.setStartValue(mLift);
            mFall.setStartVelocity(mFling);
            mFall.animateToFinalPosition(0f);
        }
    }

    /** Unlocked: {@code down} to the foot it came from (Back, a tap), else on up and away as it was thrown. Then {@code gone}. */
    public void leave(boolean down, Runnable gone) {
        if (mLeaving) {
            return;
        }
        mFall.cancel();
        mLeaving = true;
        if (down && mLift == 0f || mRising) {
            glide(mRising ? mLow : 0f, LOW, gone);
            return;
        }
        if (!animates()) {
            gone.run();
            return;
        }
        SpringAnimation fly = new SpringAnimation(new FloatValueHolder(mLift));
        fly.setSpring(new SpringForce(-reach()).setStiffness(160f).setDampingRatio(1f)).setMinimumVisibleChange(1f);
        fly.setStartVelocity(Math.max(-dp(3000), Math.min(mFling, 0f)));
        fly.addUpdateListener((animation, value, velocity) -> {
            lift(value);
            if (value <= -0.92f * reach()) { // all clear: the spring's last crawl would only hold the touches
                animation.cancel();
            }
        });
        fly.addEndListener((animation, cancelled, value, velocity) -> gone.run());
        fly.start();
    }

    private void endVelocity() {
        if (mVelocity != null) {
            mVelocity.recycle();
            mVelocity = null;
        }
    }

    // ------------------------------------------------------------------ helpers

    private int dp(float value) {
        return Math.round(value * mDensity);
    }

    private TextView text(float sp, int lines) {
        TextView view = new TextView(getContext());
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(Color.WHITE);
        view.setMaxLines(lines);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setIncludeFontPadding(false);
        return view;
    }

    private static void setText(TextView view, CharSequence text) {
        if (!TextUtils.equals(view.getText(), text)) {
            view.setText(text);
        }
    }

    // ----------------------------------------------------------- the still picture

    /** The still picture, cropped to fill; a new one melts over the old. */
    private static final class Picture extends View {
        private final Paint mPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Matrix mMatrix = new Matrix();
        @Nullable private Bitmap mOld, mNow;
        private float mFade = 1f;
        @Nullable private ValueAnimator mAnimator;
        boolean mAny;

        Picture(Context c) {
            super(c);
        }

        void show(@Nullable Bitmap bitmap, boolean animate) {
            mAny = true;
            if (mAnimator != null) {
                mAnimator.cancel();
                mAnimator = null;
            }
            mOld = animate ? mNow : null;
            mNow = bitmap;
            mFade = animate ? 0f : 1f;
            if (animate) {
                mAnimator = ValueAnimator.ofFloat(0f, 1f);
                mAnimator.setDuration(LYRICS_MS);
                mAnimator.addUpdateListener(a -> {
                    mFade = (float) a.getAnimatedValue();
                    if (mFade >= 1f) {
                        mOld = null;
                    }
                    invalidate();
                });
                mAnimator.start();
            }
            invalidate();
        }

        /** The view itself moves, so nothing is drawn again. Its edges stay outside the screen. */
        void drift(float seconds) {
            float in = Math.min(1f, seconds / 4f); // from rest, without a jump
            float scale = 1f + in * (0.10f - 0.05f * (float) Math.cos(seconds * 0.17f));
            float spare = (scale - 1f) / 2f * 0.8f;
            setScaleX(scale);
            setScaleY(scale);
            setTranslationX(getWidth() * spare * (float) Math.sin(seconds * 0.11f));
            setTranslationY(getHeight() * spare * (float) Math.sin(seconds * 0.073f));
        }

        void rest() {
            if (getScaleX() != 1f) {
                animate().scaleX(1f).scaleY(1f).translationX(0f).translationY(0f).setDuration(LYRICS_MS).start();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (mOld != null) {
                draw(canvas, mOld, 1f);
            }
            if (mNow != null) {
                draw(canvas, mNow, mFade);
            } else if (mFade < 1f) {
                canvas.drawColor(Math.round(255 * mFade) << 24);
            }
        }

        private void draw(Canvas canvas, Bitmap bitmap, float alpha) {
            crop(mMatrix, bitmap, getWidth(), getHeight());
            mPaint.setAlpha(Math.round(255 * alpha));
            canvas.drawBitmap(bitmap, mMatrix, mPaint);
        }
    }

    // ------------------------------------------------------------------ the blur

    /** The blurred copy over the picture's foot, and its top when chosen (over all of it with the lyrics), and what darkens the picture. */
    private final class Veil extends View {
        private final Paint mPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Paint mTopShade = new Paint(Paint.DITHER_FLAG), mFootShade = new Paint(Paint.DITHER_FLAG);
        private final Rect mAll = new Rect();
        @Nullable private Bitmap mSmall;
        /** The copy before, the newest, and what shows between the two. */
        private int[] mFrom = new int[0], mTo = mFrom, mMix = mFrom, mLine = mFrom;
        private int mW, mH;
        private int[] mMask = mFrom; // per row, 0 clear to 255 blurred
        private float mCover, mMelt = 1f;
        private int mDim;
        private boolean mEdges; // some of the picture's top or foot is blurred
        @Nullable private ValueAnimator mAnimator;

        Veil(Context c) {
            super(c);
        }

        int smallWidth() {
            return mW;
        }

        int smallHeight() {
            return mH;
        }

        /** Whether any blur is seen now, the glass's too. */
        boolean shows() {
            return mEdges || mCover > 0f || mLyricsOn || mStartAct != MeeTuneLock.ACT_NONE || mEndAct != MeeTuneLock.ACT_NONE
                    || MeeTuneLock.get(getContext(), MeeTuneLock.CARD) != MeeTuneLockGlass.NONE;
        }

        void shape(int w, int h) {
            mAll.set(0, 0, w, h);
            if (w == 0 || h == 0) {
                return;
            }
            int sw = w <= h ? SMALL : Math.min(120, Math.round(SMALL * w / (float) h));
            int sh = w <= h ? Math.min(120, Math.round(SMALL * h / (float) w)) : SMALL;
            if (sw != mW || sh != mH) {
                mW = sw;
                mH = sh;
                mFrom = new int[sw * sh];
                mTo = new int[sw * sh];
                mMix = new int[sw * sh];
                mLine = new int[Math.max(sw, sh)];
                mMask = new int[sh];
                mSmall = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
                mFrost.picture = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
                mFrost.picture.setHasAlpha(false); // the same pixels, without the see-through part
            }
            boolean wide = w > h;
            mTopShade.setShader(new LinearGradient(0, 0, 0, h * (wide ? 1f : 0.36f), 0x47000000, wide ? 0x47000000 : 0, Shader.TileMode.CLAMP));
            mFootShade.setShader(new LinearGradient(0, h * 0.55f, 0, h, 0, 0x4D000000, Shader.TileMode.CLAMP));
            style();
        }

        void style() {
            mDim = Math.max(0, Math.min(80, MeeTuneLock.get(getContext(), MeeTuneLock.DIM))) * 255 / 100;
            mFrost.dim = mDim;
            float foot = Math.max(0, Math.min(100, MeeTuneLock.get(getContext(), MeeTuneLock.BLUR))) / 100f;
            float top = Math.max(0, Math.min(100, MeeTuneLock.get(getContext(), MeeTuneLock.BLUR_TOP))) / 100f;
            boolean all = mWallpaper == 2;
            mEdges = all || foot > 0f || top > 0f;
            for (int y = 0; y < mH; y++) {
                float at = (y + 0.5f) / mH;
                mMask[y] = all ? 255 : Math.round(255 * Math.max(edge(at, foot), edge(1f - at, top)));
            }
            mix();
        }

        /** How blurred the picture is {@code at} (1: the edge itself) for a blur that reaches {@code reach} in from it. */
        private float edge(float at, float reach) {
            float full = 1f - 0.5f * reach, start = full - 0.1f - 0.22f * reach;
            float t = Math.max(0f, Math.min(1f, (at - start) / (full - start)));
            return Math.min(1f, reach / 0.15f) * t * t * (3 - 2 * t);
        }

        /** Takes a new small picture (its part from x, y) and melts to it, by itself or by {@link #melt}. */
        void load(Bitmap source, int x, int y, boolean animate) {
            stop();
            int[] from = mFrom;
            mFrom = mMix; // from what shows now, so a melt cut short never jumps
            mMix = from;
            source.getPixels(mTo, 0, mW, x, y, mW, mH);
            for (int pass = 0; pass < 3; pass++) {
                for (int row = 0; row < mH; row++) {
                    blur(mTo, row * mW, 1, mW, mLine);
                }
                for (int column = 0; column < mW; column++) {
                    blur(mTo, column, mW, mH, mLine);
                }
            }
            for (int i = 0; i < mTo.length; i++) { // the brighter, the more it is darkened: white text lies on it
                int p = mTo[i], red = (p >> 16) & 0xFF, green = (p >> 8) & 0xFF, blue = p & 0xFF;
                int keep = 256 - (red * 77 + green * 150 + blue * 29 >> 8) * 2 / 5;
                mTo[i] = (red * keep >> 8) << 16 | (green * keep >> 8) << 8 | (blue * keep >> 8);
            }
            if (animate) {
                mMelt = 0f;
                mAnimator = ValueAnimator.ofFloat(0f, 1f);
                mAnimator.setDuration(LYRICS_MS);
                mAnimator.addUpdateListener(a -> melt((float) a.getAnimatedValue()));
                mAnimator.start();
            } else {
                melt(1f);
            }
        }

        void melt(float melt) {
            mMelt = melt;
            mix();
        }

        void cover(float cover) {
            mCover = cover;
            mix();
        }

        /** True while it melts by itself. */
        boolean melting() {
            return mAnimator != null && mAnimator.isRunning();
        }

        void stop() {
            if (mAnimator != null) {
                mAnimator.cancel();
                mAnimator = null;
            }
        }

        /** Old and new pixels together, with each row's see-through part. A few thousand of them: nothing. */
        private void mix() {
            if (mSmall == null) {
                return;
            }
            int t = Math.round(256 * mMelt);
            for (int y = 0, i = 0; y < mH; y++) {
                int alpha = Math.round(mMask[y] + (255 - mMask[y]) * mCover) << 24;
                for (int x = 0; x < mW; x++, i++) {
                    int a = mFrom[i], b = mTo[i];
                    int red = (a >> 16) & 0xFF, green = (a >> 8) & 0xFF, blue = a & 0xFF;
                    red += (((b >> 16) & 0xFF) - red) * t >> 8;
                    green += (((b >> 8) & 0xFF) - green) * t >> 8;
                    blue += ((b & 0xFF) - blue) * t >> 8;
                    mMix[i] = alpha | red << 16 | green << 8 | blue;
                }
            }
            mSmall.setPixels(mMix, 0, mW, 0, 0, mW, mH);
            for (int i = 0; i < mMix.length; i++) {
                mMix[i] |= 0xFF000000;
            }
            mFrost.picture.setPixels(mMix, 0, mW, 0, 0, mW, mH);
            invalidate();
            mCard.invalidate();
            mStart.invalidate();
            mEnd.invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (mSmall != null && (mEdges || mCover > 0f)) {
                canvas.drawBitmap(mSmall, null, mAll, mPaint);
            }
            canvas.drawRect(mAll, mTopShade);
            canvas.drawRect(mAll, mFootShade);
            // The picture at (1 - dim) and, with the lyrics, a fifth darker again.
            int dark = Math.round(255 - (255 - mDim) * (1f - 0.2f * mCover));
            if (dark > 0) {
                canvas.drawColor(dark << 24);
            }
        }
    }

    /** One line of a box blur (radius 4), in place; three of them look like a real one. */
    private static void blur(int[] pixels, int start, int step, int count, int[] line) {
        final int radius = 4, size = radius * 2 + 1;
        for (int i = 0; i < count; i++) {
            line[i] = pixels[start + i * step];
        }
        int red = 0, green = 0, blue = 0;
        for (int i = -radius; i <= radius; i++) {
            int p = line[Math.max(0, Math.min(count - 1, i))];
            red += (p >> 16) & 0xFF;
            green += (p >> 8) & 0xFF;
            blue += p & 0xFF;
        }
        for (int i = 0; i < count; i++) {
            pixels[start + i * step] = 0xFF000000 | (red / size) << 16 | (green / size) << 8 | (blue / size);
            int in = line[Math.min(count - 1, i + radius + 1)], out = line[Math.max(0, i - radius)];
            red += ((in >> 16) & 0xFF) - ((out >> 16) & 0xFF);
            green += ((in >> 8) & 0xFF) - ((out >> 8) & 0xFF);
            blue += (in & 0xFF) - (out & 0xFF);
        }
    }

    // ------------------------------------------------------------------ the clock

    /** Android's own fonts for the clock, from {@link MeeTuneLock#CLOCK_FONT} 1 on; the app's (AppFont.IDS) come after them. */
    static final String[] CLOCK_FAMILIES = {"sans-serif-thin", "serif", "sans-serif-condensed", "monospace", "cursive"};

    static Typeface clockFont(Context c, int font) {
        int bundled = font - 1 - CLOCK_FAMILIES.length;
        if (font < 1 || bundled >= AppFont.IDS.length) return AppFont.bold(c);
        return bundled >= 0 ? Typeface.create(AppFont.bundled(c, bundled), Typeface.BOLD)
                : AppFont.system(CLOCK_FAMILIES[font - 1], font == 1 ? Typeface.NORMAL : Typeface.BOLD);
    }

    /** The big digits, each in a place of the same width, drawn as shapes so glass can have its rim. */
    private final class Clock extends View {
        private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG), mFill = new Paint(Paint.ANTI_ALIAS_FLAG), mRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Map<Character, Path> mShapes = new HashMap<>();
        private final Rect mBounds = new Rect();
        private String mTime = "";
        private char[] mDigits = new char[0];
        private int mLook;
        /** Text size before the user's percent, and the most height it may take. */
        float mBase;
        private int mRoom;
        private float mCell, mWidth, mTop, mDigitHeight;

        Clock(Context c) {
            super(c);
            mRim.setStyle(Paint.Style.STROKE);
            mRim.setStrokeJoin(Paint.Join.ROUND);
        }

        void style() {
            Context c = getContext();
            mText.setTypeface(clockFont(c, MeeTuneLock.get(c, MeeTuneLock.CLOCK_FONT)));
            mLook = MeeTuneLock.get(c, MeeTuneLock.CLOCK_LOOK);
            char zero = DecimalFormatSymbols.getInstance(mLocale).getZeroDigit();
            mDigits = new char[10];
            for (int i = 0; i < 10; i++) {
                mDigits[i] = (char) (zero + i);
            }
            requestLayout(); // sized again there
            invalidate();
        }

        void room(float base, int height) {
            height = Math.max(dp(20), height);
            if (base != mBase || height != mRoom) {
                mBase = base;
                mRoom = height;
            }
        }

        void show(String time) {
            if (time.equals(mTime)) {
                return;
            }
            boolean longer = time.length() != mTime.length();
            mTime = time;
            if (longer) {
                requestLayout();
            }
            invalidate();
        }

        private float advance(char c) {
            return Character.isDigit(c) ? mCell : mText.measureText(String.valueOf(c));
        }

        private void size(float textSize) {
            mText.setTextSize(textSize);
            mCell = 0f;
            for (char digit : mDigits) {
                mCell = Math.max(mCell, mText.measureText(String.valueOf(digit)));
            }
            mWidth = 0f;
            for (int i = 0; i < mTime.length(); i++) {
                mWidth += advance(mTime.charAt(i));
            }
            mText.getTextBounds(mDigits, 0, mDigits.length, mBounds);
            mTop = mBounds.top;
            mDigitHeight = mBounds.height();
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int wide = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED ? Integer.MAX_VALUE : MeasureSpec.getSize(widthSpec) - dp(4);
            int padding = dp(24);
            if (mBase > 0f) {
                float wanted = mBase * Math.max(60, Math.min(140, MeeTuneLock.get(getContext(), MeeTuneLock.CLOCK_SIZE))) / 100f;
                size(wanted);
                float fit = Math.min(1f, Math.min(wide / Math.max(1f, mWidth), (mRoom - padding) / Math.max(1f, mDigitHeight)));
                if (fit < 1f) {
                    size(Math.max(dp(8), wanted * fit));
                }
            }
            mShapes.clear();
            int width = (int) Math.ceil(mWidth) + dp(4), height = (int) Math.ceil(mDigitHeight) + padding;
            float top = dp(14), foot = top + mDigitHeight;
            int own = mLook == 3 ? mAccent : mLook == 4 ? MeeTuneLock.get(getContext(), MeeTuneLock.CLOCK_COLOR) | 0xFF000000 : Color.WHITE;
            mFill.setColor(own);
            mFill.setShader(mLook == 0 ? new LinearGradient(0, top, 0, foot, 0x80FFFFFF, 0x61FFFFFF, Shader.TileMode.CLAMP) : null);
            mRim.setColor(Color.WHITE);
            mRim.setShader(mLook == 0 ? new LinearGradient(0, top, 0, foot, 0x80FFFFFF, 0x3DFFFFFF, Shader.TileMode.CLAMP) : null);
            mRim.setStrokeWidth(mLook == 2 ? Math.max(dp(1.5f), mDigitHeight * 0.03f) : mDensity * 1.1f);
            setMeasuredDimension(width, height);
        }

        /** One letter's outline with its strokes joined, as a rim must not cross inside it. */
        private Path shape(char c) {
            Path path = mShapes.get(c);
            if (path == null) {
                Path raw = new Path();
                mText.getTextPath(String.valueOf(c), 0, 1, 0, 0, raw);
                path = new Path();
                if (!path.op(raw, new Path(), Path.Op.UNION)) {
                    path = raw;
                }
                mShapes.put(c, path);
            }
            return path;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            // The letters are moved, not the canvas: the gradients stay where the view is.
            float x = dp(2), baseline = dp(14) - mTop;
            for (int i = 0; i < mTime.length(); i++) {
                char c = mTime.charAt(i);
                float advance = advance(c);
                Path shape = placed(c, x + (Character.isDigit(c) ? (advance - mText.measureText(mTime, i, i + 1)) / 2f : 0f), baseline);
                if (mLook != 2) {
                    canvas.drawPath(shape, mFill);
                }
                if (mLook == 0 || mLook == 2) {
                    canvas.drawPath(shape, mRim);
                }
                x += advance;
            }
        }

        private final Path mPlaced = new Path();

        private Path placed(char c, float x, float y) {
            shape(c).offset(x, y, mPlaced);
            return mPlaced;
        }
    }

    // ------------------------------------------------------------------- the card

    /** The player's card. A sideways swipe on it changes the song, its names going with the finger. */
    private final class Card extends LinearLayout {
        private final MeeTuneLockGlass mGlass = new MeeTuneLockGlass(this, mFrost, MeeTuneLockGlass.GLASS);
        private float mX, mY;
        private boolean mSideways, mPast;
        private final SpringAnimation mWide = jelly(DynamicAnimation.SCALE_X, 1f);
        private final SpringAnimation mTall = jelly(DynamicAnimation.SCALE_Y, 1f);
        private final SpringAnimation mTilt = jelly(DynamicAnimation.ROTATION, 0f);

        private SpringAnimation jelly(DynamicAnimation.ViewProperty what, float rest) {
            return new SpringAnimation(this, what, rest).setSpring(new SpringForce(rest).setStiffness(380f).setDampingRatio(0.22f));
        }

        /** A touch anywhere on it, its buttons too: it dips under the finger, and wobbles like jelly when let go. */
        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            // -1 at its left edge to 1 at its right: it leans to the finger's side
            float side = getWidth() == 0 ? 0f : Math.max(-1f, Math.min(1f, 2f * event.getX() / getWidth() - 1f));
            if (action == MotionEvent.ACTION_DOWN) {
                mWide.animateToFinalPosition(0.975f);
                mTall.animateToFinalPosition(0.955f);
                mTilt.animateToFinalPosition(0.8f * side);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (action == MotionEvent.ACTION_UP) { // a quick tap has barely dipped it: this makes that wobble too
                    mWide.setStartVelocity(0.7f);
                    mTall.setStartVelocity(-0.9f);
                    mTilt.setStartVelocity(side < 0f ? 32f : -32f);
                }
                mWide.animateToFinalPosition(1f);
                mTall.animateToFinalPosition(1f);
                mTilt.animateToFinalPosition(0f);
            }
            return super.dispatchTouchEvent(event);
        }

        Card(Context c) {
            super(c);
            setOrientation(VERTICAL);
            setPadding(0, dp(18), 0, dp(8));
            setBackground(mGlass);
            setClipToOutline(true);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), mGlass.corner());
                }
            });
        }

        void style() {
            mGlass.style(MeeTuneLock.get(getContext(), MeeTuneLock.CARD), dp(Math.max(0, Math.min(44, MeeTuneLock.get(getContext(), MeeTuneLock.CARD_CORNER)))));
            invalidateOutline();
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                mX = event.getX();
                mY = event.getY();
                mSideways = false;
            }
            return event.getActionMasked() == MotionEvent.ACTION_MOVE && goesSideways(event);
        }

        private boolean goesSideways(MotionEvent event) {
            float dx = Math.abs(event.getX() - mX);
            if (!mSideways && dx > mSlop && dx > 1.5f * Math.abs(event.getY() - mY) && MeeTuneLock.on(getContext(), MeeTuneLock.SWIPE_SKIP)) {
                mSideways = true;
                mPast = false;
                mHead.animate().cancel();
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            return mSideways;
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            float dx = event.getX() - mX;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    if (goesSideways(event)) {
                        mHead.setTranslationX(dx * 0.8f);
                        mHead.setAlpha(Math.max(0.2f, 1f - Math.abs(dx) / getWidth()));
                        boolean past = Math.abs(dx) > getWidth() * 0.25f;
                        if (past != mPast) {
                            mPast = past;
                            Haptics.threshold(this, past);
                        }
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (mSideways) {
                        mSideways = false;
                        leave(event.getActionMasked() == MotionEvent.ACTION_UP && mPast, dx < 0);
                    }
                    break;
                default:
                    break;
            }
            return true;
        }

        private void leave(boolean skip, boolean next) {
            if (!skip || mHost == null) {
                mHead.animate().translationX(0f).alpha(1f).setDuration(LYRICS_MS).setInterpolator(Motion.EMPHASIZED_DECELERATE).start();
                return;
            }
            float away = getWidth() * (next ? -0.6f : 0.6f);
            mHead.animate().translationX(away).alpha(0f).setDuration(Motion.FADE_IN_MS).setInterpolator(Motion.STANDARD_ACCELERATE)
                    .withEndAction(() -> {
                        mHead.setTranslationX(-away * 0.5f);
                        mHead.animate().translationX(0f).alpha(1f).setDuration(LYRICS_MS).setInterpolator(Motion.EMPHASIZED_DECELERATE).start();
                    }).start();
            if (next) {
                mHost.next();
            } else {
                mHost.previous();
            }
        }
    }

    // ----------------------------------------------------------------- the song's bar

    /** The song's bar: thicker while held, seeks when let go. TalkBack moves it ten seconds at a time. */
    private final class Bar extends View {
        private static final long STEP = 10_000;
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int mColour = Color.WHITE;
        private float mThick = 6, mHeld; // mHeld: 0 at rest to 1 held
        private boolean mHolding;
        private float mAt; // 0..1 while held
        private int mDrawnX = -1;
        private int mGlow;
        private final MeeTuneSeekTail mTail = new MeeTuneSeekTail(mDensity);
        @Nullable private ValueAnimator mAnimator;

        Bar(Context c) {
            super(c);
            setLayoutDirection(LAYOUT_DIRECTION_LTR);
            setFocusable(true);
            setHapticFeedbackEnabled(true);
            setContentDescription(c.getString(R.string.meetune_lock_face_seek));
        }

        void style() {
            int kind = MeeTuneLock.get(getContext(), MeeTuneLock.PROGRESS);
            mThick = kind == 1 ? 12 : 6;
            mGlow = MeeTuneLock.get(getContext(), MeeTuneLock.GLOW);
            mColour = kind == 2 ? mAccent : Color.WHITE;
            invalidate();
        }

        boolean held() {
            return mHolding;
        }

        long heldMs() {
            return (long) (mAt * mDuration);
        }

        private float inset() {
            return dp(5);
        }

        private float part() {
            return !timed() ? 0f : mHolding ? mAt : Math.min(1f, mPosition / (float) mDuration);
        }

        private int fillEnd() {
            return Math.round(inset() + part() * (getWidth() - 2 * inset()));
        }

        /** The song moved on: drawn again only when that is a pixel. */
        void moved() {
            if (fillEnd() != mDrawnX) {
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float half = dp(mThick) / 2f * (1f + 0.7f * mHeld);
            float left = inset(), right = getWidth() - inset(), middle = getHeight() / 2f;
            mDrawnX = fillEnd();
            mPaint.setColor(0x61FFFFFF);
            canvas.drawRoundRect(left, middle - half, right, middle + half, half, half, mPaint);
            if (mDrawnX > left) {
                mPaint.setColor(mColour);
                if (mGlow != MeeTuneSeekTail.OFF) {
                    int light = MeeTuneSeekTail.color(mGlow, mAccent);
                    mTail.draw(canvas, left, mDrawnX, middle, half, light);
                    mPaint.setColor(Color.WHITE);
                    mPaint.setShader(mTail.shader(left, mDrawnX, light));
                }
                int save = canvas.save();
                canvas.clipRect(left, 0, mDrawnX, getHeight());
                canvas.drawRoundRect(left, middle - half, right, middle + half, half, half, mPaint);
                canvas.restoreToCount(save);
                mPaint.setShader(null);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (!timed()) {
                hold(false);
                return false;
            }
            float width = Math.max(1f, getWidth() - 2 * inset());
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true); // neither a skip nor an unlock
                    mAt = Math.max(0f, Math.min(1f, (event.getX() - inset()) / width));
                    hold(true);
                    Haptics.tick(this);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!mHolding) {
                        return true;
                    }
                    mAt = Math.max(0f, Math.min(1f, (event.getX() - inset()) / width));
                    break;
                case MotionEvent.ACTION_UP:
                    if (mHolding && mHost != null) {
                        long to = heldMs();
                        mPosition = to; // it stays there until the player says so too
                        hold(false);
                        Haptics.click(this);
                        mHost.seek(to);
                    }
                    break;
                case MotionEvent.ACTION_CANCEL:
                    hold(false);
                    break;
                default:
                    break;
            }
            showTime(mHolding ? heldMs() : Math.max(0, mPosition));
            invalidate();
            return true;
        }

        private void hold(boolean hold) {
            if (hold == mHolding) {
                return;
            }
            mHolding = hold;
            if (mAnimator != null) {
                mAnimator.cancel();
            }
            mAnimator = ValueAnimator.ofFloat(mHeld, hold ? 1f : 0f);
            mAnimator.setDuration(Motion.EXIT_MS);
            mAnimator.setInterpolator(Motion.STANDARD);
            mAnimator.addUpdateListener(a -> {
                mHeld = (float) a.getAnimatedValue();
                invalidate();
            });
            mAnimator.start();
        }

        @Override
        public CharSequence getAccessibilityClassName() {
            return "android.widget.SeekBar";
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            if (!timed()) {
                return;
            }
            long now = Math.max(0, Math.min(mPosition, mDuration)) / 1000;
            info.setContentDescription(getContentDescription() + ", " + getContext().getString(R.string.meetune_lock_face_seek_state,
                    clockTime(now), clockTime(mDuration / 1000)));
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        }

        @Override
        public boolean performAccessibilityAction(int action, Bundle arguments) {
            boolean on = action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD;
            if ((on || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) && timed() && mHost != null) {
                mPosition = Math.max(0, Math.min(mDuration, mPosition + (on ? STEP : -STEP)));
                showTime(mPosition);
                invalidate();
                mHost.seek(mPosition);
                return true;
            }
            return super.performAccessibilityAction(action, arguments);
        }
    }

    // ------------------------------------------------------------------ the buttons

    /** A button: only its icon, or on a round glass or a square that turns solid white when on. */
    private final class Key extends View {
        static final int PLAIN = 0, SQUARE = 1, ROUND = 2, DISC = 3;
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int mShape;
        private int mTint = Color.WHITE;
        @Nullable private Drawable mIcon;
        private int mIconId;
        private float mIconSize;
        private boolean mIsOn;
        private float mLit;
        @Nullable private ValueAnimator mAnimator;

        Key(Context c, int shape) {
            super(c);
            mShape = shape;
            setBackground(new MeeTuneLockGlass(this, mFrost, shape == ROUND ? MeeTuneLockGlass.GLASS
                    : shape == DISC ? MeeTuneLockGlass.THIN : MeeTuneLockGlass.ON_PRESS));
        }

        void tint(int tint) {
            mTint = tint;
            invalidate();
        }

        void icon(int id, float size) {
            if (id != mIconId) {
                mIconId = id;
                mIconSize = size;
                Drawable icon = getContext().getDrawable(id);
                mIcon = icon != null ? icon.mutate() : null;
                invalidate();
            }
        }

        void on(boolean on, boolean animate) {
            setSelected(on); // TalkBack says it
            if (on == mIsOn) {
                return;
            }
            mIsOn = on;
            if (mAnimator != null) {
                mAnimator.cancel();
                mAnimator = null;
            }
            if (!animate) {
                mLit = on ? 1f : 0f;
                invalidate();
                return;
            }
            mAnimator = ValueAnimator.ofFloat(mLit, on ? 1f : 0f);
            mAnimator.setDuration(Motion.ENTER_MS);
            mAnimator.setInterpolator(Motion.STANDARD);
            mAnimator.addUpdateListener(a -> {
                mLit = (float) a.getAnimatedValue();
                invalidate();
            });
            mAnimator.start();
        }

        @Override
        public void setPressed(boolean pressed) {
            if (pressed != isPressed()) {
                float scale = pressed ? 0.86f : 1f;
                animate().scaleX(scale).scaleY(scale).setDuration(pressed ? 90 : 220)
                        .setInterpolator(pressed ? Motion.STANDARD : Motion.EMPHASIZED_DECELERATE).start();
            }
            super.setPressed(pressed);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float x = getWidth() / 2f, y = getHeight() / 2f;
            if (mShape == ROUND && mLit > 0f) {
                mPaint.setColor(Math.round(255 * mLit) << 24 | 0xFFFFFF);
                canvas.drawCircle(x, y, Math.min(x, y) - mDensity / 2f, mPaint);
            } else if (mShape == SQUARE && mLit > 0f) {
                float half = dp(19.5f) * (0.8f + 0.2f * mLit);
                mPaint.setColor(Math.round(255 * mLit) << 24 | 0xFFFFFF);
                canvas.drawRoundRect(x - half, y - half, x + half, y + half, dp(9), dp(9), mPaint);
            }
            if (mIcon != null) {
                int half = dp(mIconSize) / 2;
                mIcon.setBounds(Math.round(x) - half, Math.round(y) - half, Math.round(x) + half, Math.round(y) + half);
                mIcon.setTint(ColorUtils.blendARGB(mTint, DARK_ICON, mLit));
                mIcon.draw(canvas);
            }
        }

        @Override
        public CharSequence getAccessibilityClassName() {
            return "android.widget.Button";
        }
    }
}
