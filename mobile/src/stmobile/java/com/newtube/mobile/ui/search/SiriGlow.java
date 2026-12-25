package com.newtube.mobile.ui.search;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.os.Build;
import android.view.RoundedCorner;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.animation.LinearInterpolator;

/**
 * MEETUBE(search glow): opening Search lights the screen's edges in Siri's colours - a glow that
 * turns once around the display and fades, the way Apple Intelligence's Siri wakes. Drawn over the
 * whole window (the decor, not the inset content) and removed when it is done. Kept on (issue #611,
 * off by default), it goes on turning until the search has its results.
 */
public final class SiriGlow extends View {
    private static final String PREFS = "meetube_app";
    private static final String KEY_ON = "search_glow";
    private static final int[] SIRI = {0xFFFF6A88, 0xFFFFB86B, 0xFFB45CFF, 0xFF5E9BFF, 0xFF4FD8FF, 0xFFFF6A88};
    private static final String KEY_KEEP = "search_glow_keep";
    private static final long DURATION_MS = 1400, HELD_TURN_MS = 4000;
    private static int sOn = -1;

    private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHalo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix mRotation = new Matrix();
    private final RectF mBounds = new RectF();
    private final float mDensity;
    private SweepGradient mSweep;
    private float mCorner;
    private float mTurn;
    /** Turns a glow that is kept on; null for one that plays once. */
    private ValueAnimator mHeld;
    private long mDrawnAt;

    public static boolean enabled(Context context) {
        if (sOn < 0) {
            sOn = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, true) ? 1 : 0;
        }
        return sOn == 1;
    }

    public static void setEnabled(Context context, boolean on) {
        sOn = on ? 1 : 0;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply();
    }

    public static boolean keeps(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_KEEP, false);
    }

    public static void setKeeps(Context context, boolean on) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_KEEP, on).apply();
    }

    /** Search opens over {@code activity}'s window: once around, or until {@link #end}. {@code blank}: no results there yet. */
    public static void play(Activity activity, boolean blank) {
        if (!enabled(activity)) {
            return;
        }
        if (blank && keeps(activity)) {
            hold(activity);
            return;
        }
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        SiriGlow glow = new SiriGlow(activity);
        decor.addView(glow, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ValueAnimator run = ValueAnimator.ofFloat(0f, 1f);
        run.setDuration(DURATION_MS);
        run.setInterpolator(new LinearInterpolator());
        run.addUpdateListener(a -> {
            float t = a.getAnimatedFraction();
            glow.mTurn = t * 360f;
            // In fast, a held glow, out slowly.
            glow.setAlpha(t < 0.15f ? t / 0.15f : t > 0.55f ? (1f - t) / 0.45f : 1f);
            glow.invalidate();
        });
        run.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                decor.removeView(glow);
            }
        });
        run.start();
    }

    /** A search is on its way: lit until {@link #end}, if the viewer wants that. */
    public static void hold(Activity activity) {
        if (!enabled(activity) || !keeps(activity)) {
            return;
        }
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        SiriGlow glow = decor.findViewWithTag(SiriGlow.class);
        if (glow == null) {
            glow = new SiriGlow(activity);
            glow.setTag(SiriGlow.class);
            glow.setAlpha(0f);
            decor.addView(glow, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            glow.turn();
        }
        glow.animate().cancel(); // it may be on its way out
        glow.animate().alpha(1f).setDuration(210);
    }

    /** The results are in, or Search was left: a glow that was kept on fades. */
    public static void end(Activity activity) {
        SiriGlow glow = activity.getWindow().getDecorView().findViewWithTag(SiriGlow.class);
        if (glow != null) {
            glow.animate().cancel();
            glow.animate().alpha(0f).setDuration(630).withEndAction(glow::remove);
        }
    }

    private void turn() {
        mHeld = ValueAnimator.ofFloat(0f, 360f);
        mHeld.setDuration(HELD_TURN_MS);
        mHeld.setRepeatCount(ValueAnimator.INFINITE);
        mHeld.setInterpolator(new LinearInterpolator());
        mHeld.addUpdateListener(a -> {
            long now = android.os.SystemClock.uptimeMillis();
            if (now - mDrawnAt < 30) {
                return; // some 30 frames a second: the halo covers the screen, and one types meanwhile
            }
            mDrawnAt = now;
            mTurn = (float) a.getAnimatedValue();
            invalidate();
        });
        mHeld.start();
    }

    private void remove() {
        if (getParent() instanceof ViewGroup) {
            ((ViewGroup) getParent()).removeView(this);
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == GONE && mHeld != null) {
            post(this::remove); // another screen, or another app: not lit behind it
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (mHeld != null) {
            mHeld.cancel();
        }
    }

    private SiriGlow(Context context) {
        super(context);
        mDensity = context.getResources().getDisplayMetrics().density;
        mLine.setStyle(Paint.Style.STROKE);
        mLine.setStrokeWidth(3f * mDensity);
        mHalo.setStyle(Paint.Style.STROKE);
        mHalo.setStrokeWidth(14f * mDensity);
        mHalo.setAlpha(170);
        mHalo.setMaskFilter(new BlurMaskFilter(12f * mDensity, BlurMaskFilter.Blur.NORMAL));
        setClickable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        mSweep = new SweepGradient(w / 2f, h / 2f, SIRI, null);
        mLine.setShader(mSweep);
        mHalo.setShader(mSweep);
        mCorner = 28f * mDensity; // the display's own corner radius where Android reports it (12+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            WindowInsets insets = getRootWindowInsets();
            RoundedCorner corner = insets != null ? insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT) : null;
            if (corner != null && corner.getRadius() > 0) {
                mCorner = corner.getRadius();
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (mSweep == null) {
            return;
        }
        mRotation.setRotate(mTurn, getWidth() / 2f, getHeight() / 2f);
        mSweep.setLocalMatrix(mRotation);
        float inset = mLine.getStrokeWidth() / 2f;
        mBounds.set(inset, inset, getWidth() - inset, getHeight() - inset);
        canvas.drawRoundRect(mBounds, mCorner, mCorner, mHalo);
        canvas.drawRoundRect(mBounds, mCorner, mCorner, mLine);
    }
}
