package com.newtube.mobile.ui.meetune;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.View;

import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * MEETUNE: a Spatial sound mode as a small moving picture, from the numbers it is tuned with: you from above, the
 * left and right sound as far apart as the mode pushes them (in front of you when it has the head model),
 * its room as rings around you and its deeper bass as a beat under you. 8D is one sound going round you.
 */
final class MeeTuneSpatialPicture extends View {
    private static final long PERIOD_MS = 1800;
    private static final long ORBIT_MS = 4000;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int mLevel;
    private final int mInk;
    private final int mAccent;

    MeeTuneSpatialPicture(Context context, int level) {
        super(context);
        mLevel = level;
        mInk = context.getColor(R.color.mobile_color_on_surface);
        TypedValue accent = new TypedValue();
        mAccent = context.getTheme().resolveAttribute(R.attr.meetubeAccent, accent, true) ? accent.data : mInk;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); // the row's words say it
    }

    @Override
    protected void onDraw(Canvas canvas) {
        boolean moving = ValueAnimator.areAnimatorsEnabled();
        float time = moving ? SystemClock.uptimeMillis() % PERIOD_MS / (float) PERIOD_MS : 0.4f;
        float dp = getResources().getDisplayMetrics().density;
        float x = getWidth() / 2f;
        float y = getHeight() * 0.6f;
        float room = MeeTuneSpatial.room(mLevel);
        float bass = MeeTuneSpatial.bass(mLevel);
        boolean orbit = mLevel == MeeTuneSpatial.ORBIT;
        if (orbit) y = getHeight() / 2f;

        if (bass > 0f) {
            float beat = (float) Math.pow(1f - time * 2f % 1f, 2);
            mPaint.setStyle(Paint.Style.FILL);
            ink(mAccent, 0.12f + 0.3f * bass * beat);
            canvas.drawCircle(x, y, (11 + 5 * beat) * dp, mPaint);
        }
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(dp);
        for (int i = 0; room > 0f && i < 2; i++) {
            float f = (time + i / 2f) % 1f;
            ink(mInk, 0.35f * room * (1f - f));
            canvas.drawCircle(x, y, (10 + 22 * f) * dp, mPaint);
        }

        float reach = 15 * dp * MeeTuneSpatial.width(mLevel);
        float front = room > 0f ? y - 13 * dp : y;
        mPaint.setStrokeCap(Paint.Cap.ROUND);
        if (orbit) {
            float path = 21 * dp;
            ink(mInk, 0.25f);
            canvas.drawCircle(x, y, path, mPaint);
            double angle = moving ? 2 * Math.PI * (SystemClock.uptimeMillis() % ORBIT_MS) / ORBIT_MS : Math.PI / 4;
            source(canvas, x + path * (float) Math.sin(angle), y - path * (float) Math.cos(angle), x, y, time, dp);
        } else {
            source(canvas, x - reach, front, x, y, time, dp);
            source(canvas, x + reach, front, x, y, time, dp);
        }

        mPaint.setStyle(Paint.Style.FILL);
        ink(mInk, 1f);
        canvas.drawCircle(x, y, 5.5f * dp, mPaint);
        canvas.drawCircle(x, y - 5.5f * dp, 1.5f * dp, mPaint); // the nose: which way is front
        if (moving) postInvalidateOnAnimation();
    }

    /** A sound at {@code sx, sy}, its waves running towards you at {@code x, y}. */
    private void source(Canvas canvas, float sx, float sy, float x, float y, float time, float dp) {
        mPaint.setStyle(Paint.Style.FILL);
        ink(mAccent, 1f);
        canvas.drawCircle(sx, sy, 2.5f * dp, mPaint);
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(1.5f * dp);
        float aim = (float) Math.toDegrees(Math.atan2(y - sy, x - sx));
        for (int i = 0; i < 2; i++) {
            float f = (time + i / 2f) % 1f;
            float r = (4 + 7 * f) * dp;
            ink(mAccent, 0.9f * (1f - f));
            canvas.drawArc(sx - r, sy - r, sx + r, sy + r, aim - 40, 80, false, mPaint);
        }
    }

    private void ink(int color, float alpha) {
        mPaint.setColor(color & 0xFFFFFF | Math.round(255 * Math.max(0f, Math.min(1f, alpha))) << 24);
    }
}
