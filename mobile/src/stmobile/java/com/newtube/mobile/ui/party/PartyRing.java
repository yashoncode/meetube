package com.newtube.mobile.ui.party;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.DisplayCutout;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.newtube.mobile.ui.common.Accent;
import com.newtube.mobile.ui.common.BatterySaver;
import com.newtube.mobile.ui.common.MobileSnackbar;

/**
 * MEETUBE(party): shows at the top of every screen of the app that a party is on. Around a camera hole
 * the word PARTY goes round and round; a screen without one, or with a wide notch, gets a little badge
 * with Meedot's face instead. It takes no touches and goes by itself when the party is over.
 */
final class PartyRing extends View {
    // ponytail: drawn 30 times a second, not at the screen's own rate: slow enough a turn, and it is always on.
    private static final long FRAME_MS = 33, REST_MS = 500, TURN_MS = 12_000, IN_MS = 500;
    private static final String WORD = "PARTY • ";
    private static boolean sWatching;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG), mText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path(), mCutoutPath = new Path();
    private final RectF mRect = new RectF(), mHole = new RectF();
    private final float mDp;
    private final int mAccent;
    private final long mCameAt = SystemClock.uptimeMillis();

    /** On the screen in front now, and on each one that comes to the front while the party is on. */
    static void show(Context context) {
        if (!sWatching) {
            sWatching = true;
            ((Application) context.getApplicationContext()).registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityResumed(@NonNull Activity activity) {
                    if (Party.isOn()) attach(MobileSnackbar.front());
                }
                @Override public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) { }
                @Override public void onActivityStarted(@NonNull Activity activity) { }
                @Override public void onActivityPaused(@NonNull Activity activity) { }
                @Override public void onActivityStopped(@NonNull Activity activity) { }
                @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) { }
                @Override public void onActivityDestroyed(@NonNull Activity activity) { }
            });
        }
        attach(MobileSnackbar.front());
    }

    private static void attach(@Nullable Activity activity) {
        if (activity == null || activity.getWindow() == null) return;
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        for (int i = 0; i < decor.getChildCount(); i++) {
            if (decor.getChildAt(i) instanceof PartyRing) return;
        }
        PartyRing ring = new PartyRing(activity);
        decor.addView(ring, new FrameLayout.LayoutParams(-1, Math.round(110 * ring.mDp)));
    }

    private PartyRing(Context context) {
        super(context);
        mDp = getResources().getDisplayMetrics().density;
        setElevation(100 * mDp);
        setOutlineProvider(null);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); // the party's own page says it
        mAccent = ColorUtils.blendARGB(Accent.START[Accent.index(context)], 0xFFFFFFFF, 0.25f); // it is read on black
        mText.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        Party party = Party.current();
        if (party == null) {
            post(() -> {
                if (!Party.isOn() && getParent() != null) ((ViewGroup) getParent()).removeView(this);
            });
            return;
        }
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(this);
        // Not over a full screen video, nor in the small floating player.
        if (insets == null || !insets.isVisible(WindowInsetsCompat.Type.statusBars()) || getWidth() < 240 * mDp) {
            postInvalidateDelayed(REST_MS);
            return;
        }
        boolean moves = BatterySaver.animationsEnabled(getContext());
        long now = SystemClock.uptimeMillis();
        float in = moves ? Math.min(1, (now - mCameAt) / (float) IN_MS) : 1, left = 1 - in;
        float grow = 1 - left * left * left;
        int alpha = Math.round(255 * grow * (party.mConnected ? 1 : 0.5f));
        float turn = moves ? now % TURN_MS / (float) TURN_MS : 0;
        float bar = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top;
        if (findHole()) ring(canvas, turn, grow, alpha, Math.max(bar, mHole.bottom));
        else badge(canvas, grow, alpha, mHole.isEmpty() ? Math.max(bar / 2, 11 * mDp) : mHole.bottom + 9 * mDp, now / 1000f % 3600);
        postInvalidateDelayed(moves ? FRAME_MS : REST_MS);
    }

    /** mHole: the camera hole, or a wide notch (then false), or empty (false). */
    private boolean findHole() {
        mHole.setEmpty();
        if (Build.VERSION.SDK_INT < 28) return false;
        WindowInsets insets = getRootWindowInsets();
        DisplayCutout cutout = insets != null ? insets.getDisplayCutout() : null;
        if (cutout == null) return false;
        for (Rect rect : cutout.getBoundingRects()) {
            if (rect.top <= 0 && rect.bottom < getHeight() && rect.left > 0 && rect.right < getRootView().getWidth()) mHole.set(rect);
        }
        if (mHole.isEmpty()) return false;
        if (Build.VERSION.SDK_INT >= 31 && cutout.getCutoutPath() != null) { // the hole itself, not all above it too
            mCutoutPath.set(cutout.getCutoutPath());
            mCutoutPath.computeBounds(mRect, true);
            if (!mRect.isEmpty() && mHole.contains(mRect)) mHole.set(mRect);
        }
        float width = mHole.width();
        if (mHole.top <= 0) { // told from the edge of the screen down: the hole is the round end of it
            if (mHole.height() < width * 0.9f) return false;
            mHole.top = mHole.bottom - width;
        }
        return width < 110 * mDp;
    }

    /** The word around the hole, on black as the hole is; a long hole gets a long ring. It ends where the
     *  status bar does, so it is never on the video: a hole can reach right down to that line. */
    private void ring(Canvas canvas, float turn, float grow, int alpha, float bottom) {
        float thick = 4.2f * mDp, x = mHole.centerX(), y = mHole.centerY();
        canvas.save();
        canvas.clipRect(0, 0, getWidth(), bottom);
        canvas.scale(grow, grow, x, y);
        mRect.set(mHole);
        mRect.inset(-thick, -thick);
        float round = Math.min(mRect.width(), mRect.height()) / 2;
        mPaint.setColor(0xFF000000);
        mPaint.setAlpha(alpha);
        canvas.drawRoundRect(mRect, round, round, mPaint);

        mRect.inset(thick / 2, thick / 2);
        round = Math.min(mRect.width(), mRect.height()) / 2;
        // Twice around, so that the word that crosses the start is whole.
        mPath.rewind();
        mPath.addRoundRect(mRect, round, round, Path.Direction.CW);
        float around = (float) (2 * Math.PI * round + 2 * (mRect.width() - 2 * round) + 2 * (mRect.height() - 2 * round));
        text(4, alpha);
        mText.setLetterSpacing(0);
        int words = Math.max(1, Math.round(around / (mText.measureText(WORD) * 1.2f)));
        float each = around / words;
        mText.setLetterSpacing((each - mText.measureText(WORD)) / WORD.length() / mText.getTextSize());
        float down = -(mText.ascent() + mText.descent()) / 2;
        if (Math.abs(mRect.width() - mRect.height()) < 1) { // a circle simply turns
            canvas.rotate(turn * 360, x, y);
            for (int i = 0; i < words; i++) {
                canvas.drawTextOnPath(WORD, mPath, 0, down, mText);
                canvas.rotate(360f / words, x, y);
            }
        } else {
            // ponytail: a word at the end of the path is cut for a moment; only for long holes, which few phones have.
            for (int i = 0; i < words; i++) canvas.drawTextOnPath(WORD, mPath, (i * each + turn * around) % around, down, mText);
        }
        canvas.restore();
    }

    private void text(float size, int alpha) {
        mText.setTextSize(size * mDp);
        mText.setColor(mAccent);
        mText.setAlpha(alpha);
    }

    /** Meedot's face, the word and bars that move with the music. */
    private void badge(Canvas canvas, float grow, int alpha, float y, float t) {
        text(8, alpha);
        mText.setLetterSpacing(0.14f);
        float high = 15 * mDp, wide = mText.measureText("PARTY") + 36 * mDp, x = getWidth() / 2f;
        canvas.save();
        canvas.scale(grow, grow, x, y);
        mPaint.setColor(0xFF000000);
        mPaint.setAlpha(alpha);
        mRect.set(x - wide / 2, y - high / 2, x + wide / 2, y + high / 2);
        canvas.drawRoundRect(mRect, high / 2, high / 2, mPaint);

        float faceX = mRect.left + 8.5f * mDp;
        mPaint.setColor(0xFFF4F1F7);
        mPaint.setAlpha(alpha);
        canvas.drawCircle(faceX, y, 5 * mDp, mPaint);
        mPaint.setColor(0xFF241533);
        mPaint.setAlpha(alpha);
        float look = (float) Math.sin(t * 1.3f) * mDp, eye = t % 3.7f < 0.15f ? 0.3f : 1.4f;
        for (int side = -1; side <= 1; side += 2) {
            float eyeX = faceX + look + side * 1.6f * mDp;
            canvas.drawOval(eyeX - 0.75f * mDp, y - eye * mDp, eyeX + 0.75f * mDp, y + eye * mDp, mPaint);
        }
        canvas.drawText("PARTY", mRect.left + 17 * mDp, y - (mText.ascent() + mText.descent()) / 2, mText);
        mPaint.setColor(mAccent);
        mPaint.setAlpha(alpha);
        for (int i = 0; i < 3; i++) {
            float bar = (1.4f + 2.4f * (float) Math.abs(Math.sin(t * (2.5f + i * 0.7f) + i))) * mDp, at = mRect.right - (15 - i * 3) * mDp;
            canvas.drawRoundRect(at, y - bar, at + 1.6f * mDp, y + bar, mDp, mDp, mPaint);
        }
        canvas.restore();
    }
}
