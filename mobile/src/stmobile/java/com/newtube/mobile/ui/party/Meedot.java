package com.newtube.mobile.ui.party;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.newtube.mobile.ui.common.Accent;
import com.newtube.mobile.ui.common.BatterySaver;
import com.newtube.mobile.ui.common.Haptics;

/**
 * MEETUBE(party): Meedot, the character of MeeTube and MeeTune: a pearl ball with two eyes and slim
 * headphones that floats over the party's stage. The ball has a radius of 1; every part has a place in
 * space around it, is turned with it, and is drawn back to front. So there is no model, no picture and
 * no library behind it: only this file.
 */
public final class Meedot extends View {
    /** Waiting and looking around, moving to the music, or down that something failed. */
    static final int IDLE = 0, DANCE = 1, SAD = 2;
    private static final long HOP_MS = 1_000, SAD_MS = 2_600;
    private static final int INK = 0xFF241533;
    /** Light, own and dark of one colour. */
    private static final int[] PEARL = {0xFFFFFFFF, 0xFFF4F1F7, 0xFFAFA6BC};

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG), mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final Path mPath = new Path();
    /** The headphones, the glow and the sound wear the app's accent. */
    private final int[] mAccent;
    private final Shader mPearl = shaded(PEARL), mCups, mGlow, mGlowEnd;
    private final Shader mShine = new RadialGradient(0, 0, 1, 0xF2FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
    private final Shader mShade = new RadialGradient(0, 0, 1, 0x59200040, 0x00200040, Shader.TileMode.CLAMP);

    private int mMood = IDLE, mPeople;
    private long mHopAt = -HOP_MS, mSadAt = -SAD_MS;

    /** The turn now, and where the last place asked for came out. */
    private float mSinYaw, mCosYaw, mSinPitch, mCosPitch, mX, mY, mZ;

    public Meedot(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        int accent = Accent.index(context), start = Accent.START[accent], end = Accent.END[accent];
        mAccent = new int[]{ColorUtils.blendARGB(start, 0xFFFFFFFF, 0.5f), start, ColorUtils.blendARGB(start, 0xFF000000, 0.35f)};
        mCups = shaded(mAccent);
        mGlow = glow(start, 0x73);
        mGlowEnd = glow(end, 0x59);
        mLine.setStyle(Paint.Style.STROKE);
        mLine.setStrokeCap(Paint.Cap.ROUND);
        setOnClickListener(v -> {
            Haptics.click(v);
            hop();
        });
    }

    void setMood(int mood) {
        if (mood == SAD) mSadAt = now();
        else if (mood != mMood) {
            if (mood == DANCE) hop();
            mMood = mood;
        }
        invalidate();
    }

    /** Someone more: a hop for them. */
    void setPeople(int count) {
        if (count > mPeople && mPeople > 0) hop();
        mPeople = count;
    }

    private void hop() {
        mHopAt = now();
        invalidate();
    }

    private static long now() {
        return SystemClock.uptimeMillis();
    }

    /** Lit from the upper left, dark towards the far edge, with a little light coming back there. */
    private static Shader shaded(int[] colour) {
        return new RadialGradient(-0.35f, -0.45f, 1.55f, new int[]{colour[0], colour[1], colour[2], colour[1]},
                new float[]{0, 0.45f, 0.92f, 1}, Shader.TileMode.CLAMP);
    }

    private static Shader glow(int colour, int alpha) {
        return new RadialGradient(0, 0, 1, ColorUtils.setAlphaComponent(colour, alpha), ColorUtils.setAlphaComponent(colour, 0), Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        boolean moves = BatterySaver.animationsEnabled(getContext());
        long now = now();
        float t = moves ? now % 3_600_000 / 1000f : 0.4f;
        boolean sad = now - mSadAt < SAD_MS, dance = mMood == DANCE && !sad;
        float hop = moves ? (now - mHopAt) / (float) HOP_MS : 1;
        boolean hopping = hop < 1;

        float swing = (float) Math.sin(t * 3), yaw, pitch, roll = 0, up = (float) Math.sin(t * 1.7f) * 0.04f, squash = 0;
        if (sad) {
            yaw = (float) Math.sin(t * 5) * 0.18f;
            pitch = 0.32f;
        } else if (dance) { // nods along
            yaw = swing * 0.3f;
            pitch = (float) Math.cos(t * 6) * 0.07f;
            roll = swing * 6;
            up += Math.abs(swing) * 0.1f;
        } else {
            yaw = (float) (Math.sin(t * 0.8f) * 0.38f + Math.sin(t * 0.37f) * 0.15f);
            pitch = (float) Math.sin(t * 0.6f) * 0.1f;
        }
        if (hopping) { // up, once around, and a soft landing
            yaw += hop * hop * (3 - 2 * hop) * 2 * (float) Math.PI;
            up += (float) Math.sin(Math.PI * hop) * 0.35f;
            squash = (float) Math.sin(Math.PI * 2 * hop) * 0.05f;
        }
        mSinYaw = (float) Math.sin(yaw);
        mCosYaw = (float) Math.cos(yaw);
        mSinPitch = (float) Math.sin(pitch);
        mCosPitch = (float) Math.cos(pitch);

        float unit = getHeight() * 0.23f;
        canvas.save();
        canvas.translate(getWidth() / 2f, getHeight() * 0.46f);
        canvas.scale(unit, unit);
        float drift = (float) Math.sin(t * 0.5f) * 0.4f;
        ball(canvas, -1.3f + drift, -0.4f, 3.4f, 2.6f, mGlow);
        ball(canvas, 1.5f - drift, 0.5f, 3.2f, 2.4f, mGlowEnd);
        if (dance) { // sound going out from it
            for (int i = 0; i < 3; i++) {
                float out = (t * 0.35f + i / 3f) % 1;
                mLine.setColor(mAccent[1]);
                mLine.setAlpha(Math.round(130 * (1 - out) * Math.min(1, out * 5)));
                mLine.setStrokeWidth(0.03f);
                canvas.drawCircle(0, 0, 1.1f + out * 1.9f, mLine);
            }
        }
        float shadow = 1 - up * 0.6f;
        ball(canvas, 0, 1.45f, 0.75f * shadow, 0.1f * shadow, mShade);
        canvas.translate(0, -up);
        canvas.rotate(roll);
        canvas.scale(1 - squash, 1 + squash);
        behindOrBefore(canvas, false);
        ball(canvas, 0, 0, 1, 1, mPearl);
        ball(canvas, -0.36f, -0.52f, 0.34f, 0.22f, mShine);
        eyes(canvas, t, sad, hopping || dance && t % 7 > 5.6f);
        behindOrBefore(canvas, true);
        canvas.restore();
        if (moves) postInvalidateOnAnimation(); // stops by itself with the sheet
        else if (sad) postInvalidateDelayed(SAD_MS);
    }

    /** Turns a place around the ball: mX and mY on the screen, mZ towards the eye. */
    private void turn(float x, float y, float z) {
        mX = x * mCosYaw + z * mSinYaw;
        float deep = -x * mSinYaw + z * mCosYaw;
        mY = y * mCosPitch + deep * mSinPitch;
        mZ = -y * mSinPitch + deep * mCosPitch;
    }

    private void ball(Canvas canvas, float x, float y, float rx, float ry, Shader shader) {
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(rx, ry);
        mPaint.setColor(0xFFFFFFFF);
        mPaint.setShader(shader);
        canvas.drawCircle(0, 0, 1, mPaint);
        mPaint.setShader(null);
        canvas.restore();
    }

    /** The half of the headphones on that side of the ball. */
    private void behindOrBefore(Canvas canvas, boolean before) {
        for (int side = -1; side <= 1; side += 2) {
            turn(side, 0, 0);
            if (mZ >= 0 != before) continue;
            mPath.rewind();
            for (int i = 0; i <= 12; i++) { // from the top of the head to the ear
                double angle = Math.PI / 2 * i / 12;
                turn(side * (float) Math.sin(angle) * 1.09f, -(float) Math.cos(angle) * 1.09f, 0);
                if (i == 0) mPath.moveTo(mX, mY);
                else mPath.lineTo(mX, mY);
            }
            mLine.setStrokeWidth(0.085f);
            mLine.setColor(mAccent[2]);
            canvas.drawPath(mPath, mLine);
            mLine.setStrokeWidth(0.05f);
            mLine.setColor(mAccent[1]);
            canvas.drawPath(mPath, mLine);
            turn(side * 1.06f, 0, 0);
            float near = 1 + mZ * 0.1f;
            ball(canvas, mX, mY, (float) Math.hypot(0.12f * mCosYaw, 0.29f * mSinYaw) * near, 0.29f * near, mCups);
        }
    }

    private void eyes(Canvas canvas, float t, boolean sad, boolean smiling) {
        float blink = t % 3.7f, open = blink < 0.16f ? Math.max(0.1f, Math.abs(blink - 0.08f) / 0.08f) : 1;
        for (int side = -1; side <= 1; side += 2) {
            float x = side * 0.27f, y = 0.04f;
            turn(x, y, (float) Math.sqrt(1 - x * x - y * y));
            if (mZ < 0.06f) continue; // round the back
            canvas.save(); // flat on the ball there, and turned with it
            canvas.translate(mX, mY);
            float lean = (float) Math.toDegrees(Math.atan2(mY, mX));
            canvas.rotate(lean);
            canvas.scale(mZ, 1);
            canvas.rotate(-lean);
            if (smiling) {
                mLine.setColor(INK);
                mLine.setStrokeWidth(0.075f);
                mRect.set(-0.12f, -0.07f, 0.12f, 0.17f);
                canvas.drawArc(mRect, 205, 130, false, mLine);
            } else {
                if (sad) canvas.rotate(side * 24);
                canvas.scale(1, sad ? 0.6f : open);
                mPaint.setColor(INK);
                canvas.drawRoundRect(-0.1f, -0.19f, 0.1f, 0.19f, 0.1f, 0.1f, mPaint);
                mPaint.setColor(0xFFFFFFFF);
                canvas.drawCircle(-0.025f, -0.095f, 0.042f, mPaint);
            }
            canvas.restore();
        }
    }
}
