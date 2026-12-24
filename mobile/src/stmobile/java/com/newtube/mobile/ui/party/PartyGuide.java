package com.newtube.mobile.ui.party;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Accent;
import com.newtube.mobile.ui.common.BatterySaver;
import com.newtube.mobile.ui.common.FocusRing;
import com.newtube.mobile.ui.common.Haptics;

/**
 * MEETUBE(party): how a party works, acted out by the host's phone and two friends' phones. Each step
 * plays once and the next one follows; the last one repeats. With animations off it is a picture a step.
 */
public final class PartyGuide extends View {
    private static final int START = 0, SHARE = 1, IN_STEP = 2, UP_NEXT = 3, HANDOVER = 4;
    private static final int[] TEXTS = {R.string.party_guide_start, R.string.party_guide_share, R.string.party_guide_in_step,
            R.string.party_guide_up_next, R.string.party_guide_handover};
    private static final long STEP_MS = 5_500;
    /** The moment of a step that says the most, for when nothing may move. */
    private static final float STILL = 0.72f;
    /** From the middle of the stage, in dp: the friends' phones. */
    private static final float SIDE = 108, LOWER = 8;

    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG), mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final Path mPath = new Path();
    private final int mInk, mAccent;
    /** What plays first, and the two friends' picks. */
    private final int[] mVideos;
    private final boolean mByItself;

    private int mStep;
    private long mSince = SystemClock.uptimeMillis();
    private Runnable mOnStep = () -> { };

    public PartyGuide(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        mInk = ContextCompat.getColor(context, R.color.mobile_color_on_surface);
        int accent = Accent.index(context);
        mAccent = Accent.START[accent];
        mVideos = new int[]{mAccent, 0xFF3D8BFF, 0xFFFFA726};
        AccessibilityManager reader = (AccessibilityManager) context.getSystemService(Context.ACCESSIBILITY_SERVICE);
        mByItself = !reader.isTouchExplorationEnabled(); // a screen reader's user goes on when it has been read
        mLine.setStyle(Paint.Style.STROKE);
        mLine.setStrokeCap(Paint.Cap.ROUND);
    }

    static void show(Context context) {
        BottomSheetDialog sheet = Haptics.watch(new BottomSheetDialog(context));
        View root = LayoutInflater.from(sheet.getContext()).inflate(R.layout.sheet_mobile_party_guide, null);
        PartyGuide guide = root.findViewById(R.id.party_guide_stage);
        TextView text = root.findViewById(R.id.party_guide_text), next = root.findViewById(R.id.party_guide_next);
        guide.mOnStep = () -> {
            text.setText(TEXTS[guide.mStep]);
            next.setText(guide.mStep == HANDOVER ? R.string.party_guide_done : R.string.party_guide_next);
            if (!BatterySaver.animationsEnabled(context)) return;
            text.setAlpha(0);
            text.animate().alpha(1).setDuration(300);
        };
        guide.go(START);
        next.setOnClickListener(v -> {
            if (guide.mStep == HANDOVER) sheet.dismiss();
            else guide.go(guide.mStep + 1);
        });
        sheet.setContentView(root);
        sheet.getBehavior().setSkipCollapsed(true);
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        FocusRing.install(sheet.getWindow());
        sheet.show();
    }

    private void go(int step) {
        mStep = step;
        mSince = SystemClock.uptimeMillis();
        mOnStep.run();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        boolean moves = BatterySaver.animationsEnabled(getContext());
        long gone = SystemClock.uptimeMillis() - mSince;
        if (moves && mByItself && gone >= STEP_MS && mStep < HANDOVER) {
            post(() -> { // never changes the text in the middle of a draw
                if (SystemClock.uptimeMillis() - mSince >= STEP_MS && mStep < HANDOVER) go(mStep + 1);
            });
        }
        boolean repeats = mStep == HANDOVER || !mByItself;
        float p = !moves ? STILL : repeats ? gone % STEP_MS / (float) STEP_MS : Math.min(1, gone / (float) STEP_MS);
        float fade = repeats && moves ? 1 - ramp(p, 0.93f, 1) : 1; // back to how the step began

        canvas.save();
        float dp = getHeight() / 208f;
        canvas.translate(getWidth() / 2f, getHeight() * 0.48f);
        canvas.scale(dp, dp);
        scene(canvas, p, fade);
        canvas.restore();
        dots(canvas, dp);
        if (moves) postInvalidateOnAnimation(); // stops by itself with the sheet
    }

    private void scene(Canvas canvas, float p, float fade) {
        float host = 1, friends = mStep == START ? 0 : 1, crown = 0, swap = mStep == HANDOVER ? 1 : 0;
        boolean playing = true;
        float at = p * 0.5f; // where the video is
        if (mStep == START) {
            playing = p > 0.4f;
            at = Math.max(0, p - 0.4f) * 0.5f;
        } else if (mStep == SHARE) {
            friends = 0.3f + 0.7f * ramp(p, 0.5f, 0.62f) * fade;
            at = 0.3f + p * 0.3f;
        } else if (mStep == IN_STEP) {
            playing = p < 0.35f || p > 0.68f;
            at = 0.2f + (Math.min(p, 0.35f) + Math.max(0, p - 0.68f)) * 0.6f;
        } else if (mStep == UP_NEXT) {
            swap = ramp(p, 0.82f, 0.9f) * fade;
            at = swap > 0.5f ? (p - 0.86f) * 0.5f : 0.65f + p * 0.4f;
        } else {
            host = 1 - 0.8f * ramp(p, 0.14f, 0.26f) * fade;
            crown = ramp(p, 0.36f, 0.56f) * fade;
        }

        if (mStep == START) rings(canvas, 0, -2, p, 0.4f);
        if (mStep == IN_STEP) {
            rings(canvas, 0, -2, p, 0.35f);
            rings(canvas, 0, -2, p, 0.68f);
        }
        if (mStep == HANDOVER) rings(canvas, SIDE, LOWER, p, 0.56f);
        boolean friendsPlay = mStep == SHARE ? p > 0.56f : playing;
        phone(canvas, -SIDE, LOWER, 0.8f, friends, friendsPlay, at, swap);
        phone(canvas, SIDE, LOWER, 0.8f, friends, friendsPlay, at, swap);
        phone(canvas, 0, -2, 1, host, playing, at, swap);

        // Over the host's phone, and from there over the friend's that goes on.
        crown(canvas, SIDE * crown, -70 + (LOWER + 14) * crown - 14 * (float) Math.sin(Math.PI * crown));

        if (mStep == START) finger(canvas, p, 0.4f);
        if (mStep == IN_STEP) {
            finger(canvas, p, 0.35f);
            finger(canvas, p, 0.68f);
        }
        if (mStep == SHARE) {
            float out = ramp(p, 0.2f, 0.5f), seen = Math.min(1, out * 6) * (1 - ramp(p, 0.5f, 0.56f));
            if (out > 0) for (int side = -1; side <= 1; side += 2) link(canvas, side * SIDE * out, arc(out) * 34 - 6 + LOWER * out, seen);
        }
        if (mStep == UP_NEXT) {
            pick(canvas, p, 0.1f, -1, 0, swap, fade);
            pick(canvas, p, 0.42f, 1, 1, swap, fade);
        }
    }

    /** One phone: a video with its button, how far it is, and two lines of text. */
    private void phone(Canvas canvas, float x, float y, float size, float seen, boolean playing, float at, float swap) {
        if (seen <= 0) return;
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(size, size);
        mRect.set(-33, -58, 33, 58);
        fill(mInk, 0.08f * seen);
        canvas.drawRoundRect(mRect, 11, 11, mFill);
        line(mInk, 0.55f * seen, 2);
        canvas.drawRoundRect(mRect, 11, 11, mLine);

        mRect.set(-27, -47, 27, -13);
        fill(ColorUtils.blendARGB(mVideos[0], mVideos[1], swap), seen);
        canvas.drawRoundRect(mRect, 5, 5, mFill);
        fill(0xFFFFFFFF, seen); // on the video's own colour, in either theme
        if (playing) {
            mPath.rewind();
            mPath.moveTo(-5, -37);
            mPath.lineTo(7, -30);
            mPath.lineTo(-5, -23);
            mPath.close();
            canvas.drawPath(mPath, mFill);
        } else {
            canvas.drawRoundRect(-6, -37, -2, -23, 1, 1, mFill);
            canvas.drawRoundRect(2, -37, 6, -23, 1, 1, mFill);
        }

        line(mInk, 0.2f * seen, 3);
        canvas.drawLine(-25, -5, 25, -5, mLine);
        line(ColorUtils.blendARGB(mVideos[0], mVideos[1], swap), seen, 3);
        canvas.drawLine(-25, -5, -25 + 50 * Math.max(0, Math.min(1, at)), -5, mLine);
        canvas.restore();
    }

    /** A friend's pick: from their phone into the list on the host's; the first one then plays. */
    private void pick(Canvas canvas, float p, float from, int side, int row, float swap, float fade) {
        float way = ramp(p, from, from + 0.24f), seen = ramp(p, from, from + 0.05f) * fade;
        float toY = 12 + 17 * row; // on the host's phone, under what plays
        if (row == 0) seen *= 1 - swap;
        else toY -= 17 * swap;
        if (seen <= 0) return;
        canvas.save();
        canvas.translate(side * SIDE * (1 - way), LOWER + (toY - LOWER) * way + arc(way) * 44);
        fill(mInk, 0.16f * seen);
        canvas.drawRoundRect(-26, -7, 26, 7, 4, 4, mFill);
        fill(mVideos[row + 1], seen);
        canvas.drawRoundRect(-24, -5, -8, 5, 2, 2, mFill);
        line(mInk, 0.6f * seen, 2);
        canvas.drawLine(-3, -2, 19, -2, mLine);
        canvas.drawLine(-3, 3, 10, 3, mLine);
        canvas.restore();
    }

    /** The party's link on its way: two links of a chain on a pill. */
    private void link(Canvas canvas, float x, float y, float seen) {
        canvas.save();
        canvas.translate(x, y);
        fill(mAccent, seen);
        canvas.drawRoundRect(-17, -10, 17, 10, 10, 10, mFill);
        line(0xFFFFFFFF, seen, 2);
        canvas.drawRoundRect(-10, -4, 1, 4, 4, 4, mLine);
        canvas.drawRoundRect(-1, -4, 10, 4, 4, 4, mLine);
        canvas.restore();
    }

    /** Marks the host. */
    private void crown(Canvas canvas, float x, float y) {
        canvas.save();
        canvas.translate(x, y);
        mPath.rewind();
        mPath.moveTo(-9, 5);
        mPath.lineTo(-11, -6);
        mPath.lineTo(-5, -1);
        mPath.lineTo(0, -9);
        mPath.lineTo(5, -1);
        mPath.lineTo(11, -6);
        mPath.lineTo(9, 5);
        mPath.close();
        fill(0xFFFFB300, 1);
        canvas.drawPath(mPath, mFill);
        canvas.restore();
    }

    /** A tap on the host's video. */
    private void finger(Canvas canvas, float p, float when) {
        float near = ramp(p, when - 0.1f, when) * (1 - ramp(p, when + 0.03f, when + 0.12f));
        if (near <= 0) return;
        fill(mInk, 0.55f * near);
        canvas.drawCircle(4, -26 + 14 * (1 - near), 9 + 4 * (1 - near), mFill);
        line(0xFFFFFFFF, near, 2);
        canvas.drawCircle(4, -26 + 14 * (1 - near), 9 + 4 * (1 - near), mLine);
    }

    /** What the host did, going out to everyone. */
    private void rings(Canvas canvas, float x, float y, float p, float from) {
        for (int i = 0; i < 2; i++) {
            float out = (p - from - i * 0.05f) / 0.22f;
            if (out <= 0 || out >= 1) continue;
            line(mAccent, 0.6f * (1 - out), 2);
            canvas.drawCircle(x, y, 40 + 110 * out, mLine);
        }
    }

    private void dots(Canvas canvas, float dp) {
        float x = getWidth() / 2f - (TEXTS.length - 1) * 6 * dp, y = getHeight() - 14 * dp;
        for (int i = 0; i < TEXTS.length; i++) {
            fill(i == mStep ? mAccent : mInk, i == mStep ? 1 : 0.25f);
            canvas.drawCircle(x + i * 12 * dp, y, (i == mStep ? 4 : 3) * dp, mFill);
        }
    }

    private void fill(int colour, float seen) {
        mFill.setColor(ColorUtils.setAlphaComponent(colour, Math.round(255 * seen)));
    }

    private void line(int colour, float seen, float width) {
        mLine.setColor(ColorUtils.setAlphaComponent(colour, Math.round(255 * seen)));
        mLine.setStrokeWidth(width);
    }

    /** 0 before {@code from}, 1 after {@code to}, and soft at both ends between. */
    private static float ramp(float p, float from, float to) {
        float part = Math.max(0, Math.min(1, (p - from) / (to - from)));
        return part * part * (3 - 2 * part);
    }

    /** Up and down again, over the phones. */
    private static float arc(float way) {
        return -(float) Math.sin(Math.PI * way);
    }
}
