package com.newtube.mobile.ui.playback;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Motion;

/**
 * MEETUBE(speed mode): the panel over the video that slides through the speeds: the speed with two
 * pulsing chevrons, and a track with a stop per speed. A held finger anywhere on the video moves it
 * ({@link #start}) and, pulled down, asks to keep the speed ({@link #isLocking}), or, opened from
 * the player's menu, a finger on the panel ({@link #open}). It only draws and keeps the finger's
 * place; its owner sets the player's speed and the frosted glass.
 */
public final class SpeedModeView extends View {
    interface Listener {
        /** A finger on the opened panel: {@code picked} when it reached another speed, {@code up} when it left. */
        void onTouch(boolean picked, boolean up);
    }

    private static final float[] SPEEDS = {0.25f, 0.5f, 0.75f, 1f, 1.5f, 2f, 2.5f, 3f, 4f, 5f};
    private static final String[] LABELS = {"0.25", "0.5", "0.75", "1", "1.5", "2", "2.5", "3", "4", "5"};
    /** How far past the first and last stop the thumb gives, in stops. */
    private static final float GIVE = 0.25f;
    private static final float SIDE_DP = 32.5f;
    private static final float HEIGHT_DP = 96f;
    private static final float STOP_DP = 31f; // all ten fit a 360 dp wide phone
    private static final float GLOW_DP = 18f;
    private static final long ROLL_MS = 200;
    private static final long PULSE_MS = 900;
    /** How far down a held finger pulls to lock the speed, and how far back up lets go of it. */
    private static final float LOCK_DP = 64f;
    private static final float UNLOCK_DP = 40f;
    /** The small "2x" pill the panel grows out of. */
    private static final float PILL_WIDTH_DP = 64f;
    private static final float PILL_HEIGHT_DP = 32f;
    private static final float CORNER_DP = 22f;

    private final float mDp = getResources().getDisplayMetrics().density;
    private final int mBlue = ContextCompat.getColor(getContext(), R.color.meetube_speed_mode);
    private final Paint mTitle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLabel = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mChevron = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mChevronPath = new Path();

    /** Between two stops, in pixels: closer together in a window too narrow for all of them. */
    private float mStopPx = STOP_DP * mDp;
    /** The thumb, in stops. */
    private float mPlace;
    private int mStop;
    private int mOldStop;
    /** The speed the panel opened at when no stop has it (1.25), until a stop is picked. */
    @Nullable private String mBetween;
    @Nullable private Listener mListener;
    private long mRollAt;
    private float mFingerX;
    private float mFingerY;
    private float mPull;
    private boolean mLocking;
    /** 0: the small pill's size, 1: open. */
    private float mOpen = 1f;
    @Nullable private ValueAnimator mExpand;

    public SpeedModeView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        mTitle.setColor(Color.WHITE);
        mTitle.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        mTitle.setTextSize(19 * mDp); // dp: the panel is a fixed size
        mLabel.setTextSize(12.5f * mDp);
        mLabel.setTextAlign(Paint.Align.CENTER);
        mTrack.setStrokeWidth(4.5f * mDp);
        mTrack.setStrokeCap(Paint.Cap.ROUND);
        mGlow.setShader(new RadialGradient(0, 0, GLOW_DP * mDp, ColorUtils.setAlphaComponent(mBlue, 0x99),
                ColorUtils.setAlphaComponent(mBlue, 0), Shader.TileMode.CLAMP));
        mChevron.setColor(Color.WHITE);
        mChevron.setStyle(Paint.Style.STROKE);
        mChevron.setStrokeWidth(2.8f * mDp);
        mChevron.setStrokeCap(Paint.Cap.ROUND);
        mChevron.setStrokeJoin(Paint.Join.ROUND);
        mChevronPath.moveTo(0, -6 * mDp);
        mChevronPath.lineTo(6 * mDp, 0);
        mChevronPath.lineTo(0, 6 * mDp);
    }

    /** A hold begins with the finger there, on the stop nearest {@code speed}. */
    float start(float speed, float x, float y) {
        mListener = null;
        mFingerX = x;
        mFingerY = y;
        mPull = 0;
        mLocking = false;
        begin(speed);
        mBetween = null; // the hold plays at the stop
        return SPEEDS[mStop];
    }

    /** Opened from the menu at {@code speed}: the panel takes the touches itself. */
    void open(float speed, Listener listener) {
        mListener = listener;
        begin(speed);
    }

    /** Grows from the small pill's size to its own, the stops spreading out from the middle. */
    void expand() {
        if (mExpand != null) {
            mExpand.cancel();
        }
        setOutlineProvider(new ViewOutlineProvider() { // the glass card clips to it
            @Override
            public void getOutline(View view, Outline outline) {
                float width = grown(PILL_WIDTH_DP * mDp, view.getWidth());
                float height = grown(PILL_HEIGHT_DP * mDp, view.getHeight());
                int left = Math.round((view.getWidth() - width) / 2f);
                outline.setRoundRect(left, 0, view.getWidth() - left, Math.round(height),
                        Math.min(height / 2f, CORNER_DP * mDp));
            }
        });
        mExpand = ValueAnimator.ofFloat(0f, 1f).setDuration(Motion.FROST_MS);
        mExpand.setInterpolator(Motion.EMPHASIZED_DECELERATE);
        mExpand.addUpdateListener(animation -> {
            mOpen = (float) animation.getAnimatedValue();
            invalidateOutline();
            invalidate();
        });
        mOpen = 0f;
        mExpand.start();
    }

    private float grown(float from, float to) {
        return from + (to - from) * mOpen;
    }

    private void begin(float speed) {
        mStop = 0;
        for (int i = 1; i < SPEEDS.length; i++) {
            if (Math.abs(SPEEDS[i] - speed) < Math.abs(SPEEDS[mStop] - speed)) {
                mStop = i;
            }
        }
        mOldStop = mStop;
        mPlace = mStop;
        mBetween = Math.abs(SPEEDS[mStop] - speed) < 0.005f ? null
                : new java.text.DecimalFormat("0.##", java.text.DecimalFormatSymbols.getInstance(java.util.Locale.US)).format(speed);
        mRollAt = 0;
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (mListener == null) {
            return false;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            getParent().requestDisallowInterceptTouchEvent(true); // not a swipe on the video or the page
        }
        boolean up = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
        boolean picked = action != MotionEvent.ACTION_CANCEL
                && moveTo((event.getX() - SIDE_DP * mDp) / mStopPx);
        if (up) {
            mPlace = mStop;
            invalidate();
        }
        mListener.onTouch(picked, up);
        return true;
    }

    /**
     * The finger is there now: the thumb follows it sideways, and turns back with it at once from
     * past an end. A move more up or down than sideways is the pull that locks, and leaves the thumb
     * alone, so neither gesture does the other's by the way. True when it reached another speed.
     */
    boolean slideTo(float x, float y) {
        float dx = x - mFingerX;
        float dy = y - mFingerY;
        mFingerX = x;
        mFingerY = y;
        if (Math.abs(dy) > Math.abs(dx)) {
            // a little past the lock at most, so coming back up unlocks soon
            mPull = Math.max(0, Math.min((LOCK_DP + 12) * mDp, mPull + dy));
            mLocking = mPull >= (mLocking ? UNLOCK_DP : LOCK_DP) * mDp;
            return false;
        }
        return moveTo(mPlace + dx / mStopPx);
    }

    /** The held finger is pulled down far enough: lifting it now keeps the speed. */
    boolean isLocking() {
        return mLocking;
    }

    private boolean moveTo(float place) {
        mPlace = Math.max(-GIVE, Math.min(SPEEDS.length - 1 + GIVE, place));
        invalidate();
        int stop = Math.max(0, Math.min(SPEEDS.length - 1, Math.round(mPlace)));
        if (stop == mStop && mBetween == null) {
            return false;
        }
        mBetween = null;
        mOldStop = mStop;
        mStop = stop;
        mRollAt = SystemClock.uptimeMillis();
        return true;
    }

    float speed() {
        return SPEEDS[mStop];
    }

    /** The speed for the small pill a hold starts with: "2x". */
    String label() {
        return LABELS[mStop] + "x";
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = resolveSize(Math.round((2 * SIDE_DP + (SPEEDS.length - 1) * STOP_DP) * mDp), widthMeasureSpec);
        mStopPx = Math.max(1f, (width - 2 * SIDE_DP * mDp) / (SPEEDS.length - 1));
        setMeasuredDimension(width, Math.round(HEIGHT_DP * mDp));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        canvas.save();
        canvas.translate(0, -12 * mDp * (1 - mOpen)); // the title starts in the middle of the small pill
        drawTitle(canvas, now);
        canvas.restore();

        float stopPx = mStopPx * mOpen;
        float last = (getWidth() + stopPx * (SPEEDS.length - 1)) / 2f;
        float first = getWidth() - last;
        float y = 60 * mDp;
        float thumb = first + mPlace * stopPx;
        mTrack.setColor(0x33FFFFFF);
        canvas.drawLine(first, y, Math.max(last, thumb), y, mTrack);
        mTrack.setColor(mBlue);
        canvas.drawLine(Math.min(first, thumb), y, thumb, y, mTrack);
        for (int i = 0; i < SPEEDS.length; i++) {
            float x = first + i * stopPx;
            mFill.setColor(i <= mPlace ? Color.WHITE : 0x99FFFFFF);
            canvas.drawCircle(x, y, 2 * mDp, mFill);
            mLabel.setColor(i == mStop ? Color.WHITE : 0x99FFFFFF);
            mLabel.setTypeface(i == mStop ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            canvas.drawText(LABELS[i], x, 85 * mDp, mLabel);
        }
        canvas.save();
        canvas.translate(thumb, y);
        canvas.drawCircle(0, 0, GLOW_DP * mDp, mGlow);
        mFill.setColor(Color.WHITE);
        canvas.drawCircle(0, 0, 8.5f * mDp, mFill);
        mFill.setColor(mBlue);
        canvas.drawCircle(0, 0, 3.3f * mDp, mFill);
        canvas.restore();

        postInvalidateOnAnimation(); // the chevrons pulse for as long as the panel shows
    }

    /** "2× SPEED »": a new speed rolls in from below when it is faster, from above when slower. */
    private void drawTitle(Canvas canvas, long now) {
        String title = title(mStop);
        float width = mTitle.measureText(title);
        float chevrons = 25 * mDp; // 10 dp away, 15 dp wide
        float x = (getWidth() - width - chevrons) / 2f;
        float baseline = 34 * mDp;
        float roll = Motion.STANDARD.getInterpolation(Math.min(1f, (now - mRollAt) / (float) ROLL_MS));
        float way = (mStop > mOldStop ? 1 : -1) * 16 * mDp;
        if (roll < 1f) {
            String old = title(mOldStop);
            mTitle.setAlpha(Math.round(255 * (1 - roll)));
            canvas.drawText(old, (getWidth() - mTitle.measureText(old) - chevrons) / 2f, baseline - way * roll, mTitle);
        }
        mTitle.setAlpha(Math.round(255 * roll));
        canvas.drawText(title, x, baseline + way * (1 - roll), mTitle);

        float bright = (float) (0.5 + 0.5 * Math.cos(2 * Math.PI * (now % PULSE_MS) / PULSE_MS));
        canvas.save();
        canvas.translate(x + width + 11 * mDp, 27.5f * mDp);
        mChevron.setAlpha(Math.round(90 + 165 * bright));
        canvas.drawPath(mChevronPath, mChevron);
        canvas.translate(8.5f * mDp, 0);
        mChevron.setAlpha(Math.round(90 + 165 * (1 - bright)));
        canvas.drawPath(mChevronPath, mChevron);
        canvas.restore();
    }

    private String title(int stop) {
        return getContext().getString(R.string.mobile_player_speed_mode_title,
                mBetween != null ? mBetween : LABELS[stop]);
    }
}
