package com.newtube.mobile.ui.meetune;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Shader;
import android.os.SystemClock;
import android.text.Layout;
import android.text.TextPaint;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * MEETUNE(lyrics): a line of the player's lyrics page. While it is sung its words fill smoothly, drawn over the dim
 * text as on the lock screen (issue #849: a new text for every letter made them jump, some 80 ms apart).
 */
@SuppressLint("AppCompatCustomView")
public final class SungLine extends TextView {
    /** One for every line (one is sung at a time): each new line knows the song's speed already. */
    private static final MeeTuneLockTiming.Clock mClock = new MeeTuneLockTiming.Clock();
    private final Matrix mMatrix = new Matrix();
    private final Runnable mWake = this::invalidate;
    @Nullable private long[][] mWords;
    private boolean mSinging;
    @Nullable private MeeTuneLockLyrics.Box mBox;
    @Nullable private Shader mEdge;

    public SungLine(Context context) {
        super(context);
    }

    /** Its words as {start ms, end ms, first letter, letter after the last}; null: it lights whole. */
    public void setWords(@Nullable long[][] words) {
        mWords = words;
        mBox = null;
    }

    /** The song is at {@code ms}, in this line; false when it has no words to fill. */
    public boolean sing(long ms, boolean playing) {
        if (mWords == null) return false;
        boolean changed = mClock.report(ms, playing, SystemClock.uptimeMillis()) | !mSinging;
        mSinging = true;
        if (changed) invalidate();
        plan();
        return true;
    }

    /** Not being sung (any more): the dim text alone. */
    public void rest() {
        if (!mSinging) return;
        mSinging = false;
        removeCallbacks(mWake);
        invalidate();
    }

    /** The next frame at once while a word fills, else when the next one starts. */
    private void plan() {
        removeCallbacks(mWake);
        if (!mSinging || !mClock.isPlaying() || !isShown()) return;
        long ms = mClock.now(SystemClock.uptimeMillis());
        long next = Long.MAX_VALUE;
        for (long[] word : mWords) {
            if (ms < word[0]) next = Math.min(next, word[0]);
            else if (ms < word[1]) next = ms;
        }
        if (next <= ms) postInvalidateOnAnimation();
        else if (next != Long.MAX_VALUE) postDelayed(mWake, mClock.until(next - ms));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        Layout layout = getLayout();
        if (!mSinging || layout == null) return;
        if (mBox == null || mBox.layout != layout) {
            mBox = new MeeTuneLockLyrics.Box(layout, mWords);
            mEdge = MeeTuneLockLyrics.edge(getTextSize());
        }
        TextPaint paint = getPaint();
        paint.setColor(Color.WHITE);
        paint.clearShadowLayer(); // the Glow animation's: the dim text under this has it already
        canvas.save();
        canvas.translate(getTotalPaddingLeft(), getTotalPaddingTop());
        MeeTuneLockLyrics.drawSung(canvas, mBox, paint, mEdge, mMatrix, getTextSize(), mClock.now(SystemClock.uptimeMillis()));
        canvas.restore();
        if (getShadowRadius() > 0f) paint.setShadowLayer(getShadowRadius(), getShadowDx(), getShadowDy(), getShadowColor());
        plan();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(mWake);
    }
}
