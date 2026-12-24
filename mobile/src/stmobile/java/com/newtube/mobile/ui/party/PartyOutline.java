package com.newtube.mobile.ui.party;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.newtube.mobile.ui.common.Accent;
import com.newtube.mobile.ui.common.BatterySaver;

/**
 * MEETUBE(party): the outline that goes round the player's time pill, the logo pill and the like while a
 * party is on (WatchLook.lightParty). Google's four colours, the app's accent or one of the viewer's own (Settings > Player buttons).
 */
public final class PartyOutline extends Drawable {
    public static final int RAINBOW = 0, ACCENT = 1, CUSTOM = 2;
    // ponytail: 30 frames a second, not the screen's own rate: the turn is slow.
    private static final long FRAME_MS = 33, TURN_MS = 4_000;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final Matrix mTurn = new Matrix();
    private final Runnable mNext = this::invalidateSelf;
    private final Context mContext;
    private final int[] mColors;
    private final float mCorner;
    @Nullable private SweepGradient mSweep;

    /** On {@code pill} while a party is on, off it otherwise. {@code corner}: in px, 0 for round ends. */
    public static void apply(@Nullable View pill, float corner) {
        if (pill != null) pill.setForeground(Party.isOn() ? new PartyOutline(pill.getContext(), corner) : null);
    }

    private PartyOutline(Context context, float corner) {
        mContext = context;
        mCorner = corner;
        mColors = colors(context);
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(2 * context.getResources().getDisplayMetrics().density);
    }

    /** All the way round: the first is the last. */
    private static int[] colors(Context context) {
        int mode = color(context);
        if (mode == RAINBOW) return new int[]{0xFF4285F4, 0xFF34A853, 0xFFFBBC04, 0xFFEA4335, 0xFF4285F4};
        int accent = Accent.index(context), own = mode == CUSTOM ? custom(context) : Accent.START[accent];
        int light = ColorUtils.blendARGB(own, 0xFFFFFFFF, 0.65f); // so that one colour is seen to turn too
        return new int[]{own, light, own, mode == CUSTOM ? own : Accent.END[accent], own};
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        float half = mPaint.getStrokeWidth() / 2;
        mRect.set(bounds);
        mRect.inset(half, half);
        mSweep = new SweepGradient(bounds.exactCenterX(), bounds.exactCenterY(), mColors, null);
        mPaint.setShader(mSweep);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (mSweep == null) return;
        boolean moves = BatterySaver.animationsEnabled(mContext);
        long now = SystemClock.uptimeMillis();
        mTurn.setRotate(moves ? now % TURN_MS * 360f / TURN_MS : 0, getBounds().exactCenterX(), getBounds().exactCenterY());
        mSweep.setLocalMatrix(mTurn);
        float corner = mCorner > 0 ? mCorner : mRect.height() / 2;
        canvas.drawRoundRect(mRect, corner, corner, mPaint);
        unscheduleSelf(mNext);
        if (moves) scheduleSelf(mNext, now + FRAME_MS); // hidden controls are not drawn, so it rests with them
    }

    @Override
    public void setAlpha(int alpha) {
        mPaint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter filter) {
        mPaint.setColorFilter(filter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    // ------------------------------------------------------------------ Settings > Player buttons

    public static int color(Context context) {
        return prefs(context).getInt("party_outline", RAINBOW);
    }

    public static void setColor(Context context, int mode) {
        prefs(context).edit().putInt("party_outline", mode).apply();
    }

    public static int custom(Context context) {
        return prefs(context).getInt("party_outline_custom", Accent.START[Accent.index(context)]);
    }

    public static void setCustom(Context context, int color) {
        prefs(context).edit().putInt("party_outline_custom", color | 0xFF000000).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("meetube_ui", Context.MODE_PRIVATE); // WatchLook's
    }
}
