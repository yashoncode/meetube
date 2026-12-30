package com.newtube.mobile.ui.common;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import java.util.ArrayList;
import java.util.List;

/**
 * The nav bar's sliding lens for any row or list of buttons: a wrapper around it. A finger slid along
 * takes a clear lens with it, magnifying and bending what it passes, and lifting picks the button under
 * it. A row's lens is there at once; a list that scrolls keeps its swipes, so there it comes up under a
 * finger held for a moment, and the list scrolls by itself near its ends.
 *
 * <p>Unlike {@link NavLens} it needs no glass bar: what is under the lens is left out of the normal
 * drawing and drawn again through it, over the same backdrop. It is there where NavLens is.
 */
public final class SlideLens extends FrameLayout {
    private static final long HOLD_MS = 130;
    /** A tap's lens stays at least this long, or a quick one would never be seen. */
    private static final long TAP_MS = 190;
    /** From lifting the finger to the pick: the lens lands on the button first. */
    private static final long LAND_MS = 110;
    private static final float GROW_W_DP = 12f;
    private static final float GROW_H_DP = 6f;
    private static final float STRETCH = 0.2f;
    private static final float EDGE_DP = 56f;
    private static final float SCROLL_DP_PER_MS = 0.55f;

    private final View mContent;
    private final boolean mVertical;
    private final boolean mLight;
    private final float mDp;
    private final int mSlop;
    private final List<View> mItems = new ArrayList<>();
    private final Rect mRect = new Rect();

    private boolean mDown;
    private boolean mSliding;
    private long mDownAt;
    private float mDownX;
    private float mDownY;
    private float mFx;
    private float mFy;
    @Nullable private View mItem;

    private boolean mUp;
    private boolean mRunning;
    private long mStepAt;
    /** 0 gone, 1 the whole lens. */
    private float mPresence;
    private float mStretch;
    private float mCx;
    private float mCy;
    private float mW;
    private float mH;

    private final float mZoom;
    private final float mBend;
    private final float mSize;
    private final Path mShape = new Path();
    private final Path mHole = new Path();
    private final Matrix mPlace = new Matrix();
    private final Paint mGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    @Nullable private Drawable mRim;
    @Nullable private RenderNode mNode;
    private int mShapeW;
    private int mShapeH;
    private float mBent = -1f;

    private final Runnable mHold = () -> show(true);
    private final Runnable mLeave = () -> show(false);
    private final Runnable mStep = this::step;

    /** Puts {@code content} in a lens wrapper, in its own place. */
    public static void over(View content, boolean vertical, boolean light) {
        Context context = content.getContext();
        if (!NavLens.enabled(context) || !NavLens.supported(context)) return;
        ViewGroup parent = (ViewGroup) content.getParent();
        int index = parent.indexOfChild(content);
        ViewGroup.MarginLayoutParams place = (ViewGroup.MarginLayoutParams) content.getLayoutParams();
        parent.removeView(content);
        LayoutParams inside = new LayoutParams(place); // its margins stay its own: the lens has their room
        inside.width = LayoutParams.MATCH_PARENT;
        place.setMargins(0, 0, 0, 0);
        SlideLens lens = new SlideLens(content, vertical, light);
        lens.addView(content, inside);
        parent.addView(lens, index, place);
    }

    private SlideLens(View content, boolean vertical, boolean light) {
        super(content.getContext());
        mContent = content;
        mVertical = vertical;
        mLight = light;
        Context context = getContext();
        mDp = getResources().getDisplayMetrics().density;
        mSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mZoom = NavStyle.lensZoom(context) / 100f;
        mBend = NavStyle.lensRefraction(context) * mDp;
        mSize = NavStyle.lensSize(context) / 100f;
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        return track(event);
    }

    @SuppressLint("ClickableViewAccessibility") // the buttons themselves are what TalkBack clicks
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        track(event);
        return true;
    }

    /** Something inside took the finger for itself (the list, still gliding, or a switch). */
    @Override
    public void requestDisallowInterceptTouchEvent(boolean disallow) {
        super.requestDisallowInterceptTouchEvent(disallow);
        if (disallow && mDown && !mSliding) letGo(0);
    }

    /** True once the finger slides the lens: the button it went down on lets go of the press. */
    private boolean track(MotionEvent event) {
        mFx = event.getX();
        mFy = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                removeCallbacks(mLeave);
                mDown = true;
                mSliding = false;
                mDownAt = SystemClock.uptimeMillis();
                mDownX = mFx;
                mDownY = mFy;
                mItems.clear();
                collect(mContent);
                if (mVertical) postDelayed(mHold, HOLD_MS);
                else show(true);
                return false;
            case MotionEvent.ACTION_MOVE:
                if (!mDown) return false;
                if (!mSliding) {
                    float along = Math.abs(mVertical ? mFy - mDownY : mFx - mDownX);
                    float across = Math.abs(mVertical ? mFx - mDownX : mFy - mDownY);
                    if (Math.max(along, across) <= (mUp && mVertical ? mSlop / 2 : mSlop)) return false;
                    boolean held = mUp && mVertical; // the lens is up on the list: it goes any way
                    if (along <= across && !held || !mUp && scrolls()) { // the page's own drag, or the list's scroll
                        letGo(0);
                        return false;
                    }
                    mSliding = true;
                    removeCallbacks(mHold);
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                show(true);
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                letGo(0);
                return false;
            case MotionEvent.ACTION_UP:
                View picked = mSliding ? mItem : null;
                letGo(picked != null ? LAND_MS + 60 : Math.max(0, mDownAt + TAP_MS - SystemClock.uptimeMillis()));
                if (picked == null) return false;
                postDelayed(() -> {
                    if (picked.isAttachedToWindow()) picked.performClick();
                }, LAND_MS);
                return true;
            default:
                return mSliding;
        }
    }

    private void letGo(long leaveIn) {
        mDown = false;
        mSliding = false;
        removeCallbacks(mHold);
        removeCallbacks(mLeave);
        postDelayed(mLeave, leaveIn);
        run();
    }

    private boolean scrolls() {
        return mContent.canScrollVertically(1) || mContent.canScrollVertically(-1);
    }

    private void collect(View view) {
        if (view.getVisibility() != VISIBLE) return;
        if (view.isClickable()) {
            mItems.add(view);
        } else if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) collect(((ViewGroup) view).getChildAt(i));
        }
    }

    private Rect rect(View item) {
        mRect.set(0, 0, item.getWidth(), item.getHeight());
        if (item.isAttachedToWindow()) offsetDescendantRectToMyCoords(item, mRect);
        return mRect;
    }

    /** The button under the finger or nearest to it; none once the finger is well off all of them. */
    @Nullable
    private View under() {
        float off = EDGE_DP * mDp;
        if (mFx < -off || mFx > getWidth() + off || mFy < -off || mFy > getHeight() + off) return null;
        int[][] boxes = new int[mItems.size()][];
        for (int i = 0; i < boxes.length; i++) {
            Rect r = rect(mItems.get(i));
            boxes[i] = new int[] {r.left, r.top, r.right, r.bottom};
        }
        int at = nearest(boxes, mFx, mFy);
        return at < 0 ? null : mItems.get(at);
    }

    /** Which of {@code boxes} (left, top, right, bottom) holds the point or lies nearest to it; -1 with none. */
    static int nearest(int[][] boxes, float x, float y) {
        int best = -1;
        float least = Float.MAX_VALUE;
        for (int i = 0; i < boxes.length; i++) {
            float dx = Math.max(0, Math.max(boxes[i][0] - x, x - boxes[i][2]));
            float dy = Math.max(0, Math.max(boxes[i][1] - y, y - boxes[i][3]));
            float far = dx * dx + dy * dy;
            if (far < least) {
                least = far;
                best = i;
            }
        }
        return best;
    }

    /** How fast the list scrolls by itself with the finger at {@code y}: -1..1, 0 away from its ends. */
    static float edgePull(float y, float height, float edge) {
        float past = y < edge ? y - edge : y > height - edge ? y - (height - edge) : 0f;
        return Math.max(-1f, Math.min(1f, past / edge));
    }

    // ----------------------------------------------------------------- moving

    private void show(boolean up) {
        mUp = up;
        run();
    }

    private void run() {
        if (mRunning) return;
        mRunning = true;
        mStepAt = SystemClock.uptimeMillis() - 8;
        postOnAnimation(mStep);
    }

    private void step() {
        long now = SystemClock.uptimeMillis();
        float dt = Math.max(1, Math.min(40, now - mStepAt));
        mStepAt = now;
        float pull = mSliding && mVertical ? edgePull(mFy, getHeight(), EDGE_DP * mDp) : 0f;
        if (pull != 0f && mContent.canScrollVertically(pull > 0 ? 1 : -1)) {
            mContent.scrollBy(0, Math.round(pull * SCROLL_DP_PER_MS * mDp * dt));
        } else {
            pull = 0f;
        }
        if (mDown && mUp) {
            View item = under();
            if (item != mItem && item != null && mSliding) {
                if (mVertical) Haptics.tick(this);
                else Haptics.nav(this, 24, 220);
            }
            mItem = item;
        }
        float shown = mUp && mItem != null ? 1f : 0f;
        float moved = Math.abs(shown - mPresence);
        if (mItem != null) moved += moveTo(rect(mItem), dt);
        mPresence = ease(mPresence, shown, dt, 45f);
        if (Math.abs(shown - mPresence) < 0.01f) mPresence = shown;
        if (mPresence == 0f && shown == 0f) mStretch = 0f;
        invalidate();
        if (moved > 0.05f || pull != 0f || mStretch > 0.01f) {
            postOnAnimation(mStep);
        } else {
            mRunning = false; // the finger rests: nothing is drawn until it moves
        }
    }

    /** The lens after {@code dt} ms more on its way to the finger, or to {@code r} once it is let go. */
    private float moveTo(Rect r, float dt) {
        float w = Math.min((r.width() + GROW_W_DP * mDp) * mSize, getWidth() - GROW_W_DP * mDp);
        float h = Math.min(r.height() + GROW_H_DP * mDp * mSize * mSize, r.height() + GROW_W_DP * mDp);
        float x = r.exactCenterX();
        float y = r.exactCenterY();
        if (mSliding && mVertical) {
            y = Math.max(h / 2f, Math.min(getHeight() - h / 2f, mFy));
        } else if (mSliding) {
            x = Math.max(centre(0), Math.min(centre(mItems.size() - 1), mFx));
        }
        if (mPresence == 0f) { // it comes up where the finger is
            mCx = x;
            mCy = y;
            mW = w;
            mH = h;
            return 0f;
        }
        float oldX = mCx, oldY = mCy, oldW = mW, oldH = mH;
        mCx = ease(mCx, x, dt, 38f);
        mCy = ease(mCy, y, dt, 38f);
        mW = ease(mW, w, dt, 50f);
        mH = ease(mH, h, dt, 50f);
        float gone = Math.abs(mVertical ? mCy - oldY : mCx - oldX);
        mStretch = ease(mStretch, Math.min(1f, gone / dt / (1.4f * mDp)), dt, 60f);
        return Math.abs(mCx - oldX) + Math.abs(mCy - oldY) + Math.abs(mW - oldW) + Math.abs(mH - oldH);
    }

    private float centre(int item) {
        return rect(mItems.get(item)).exactCenterX();
    }

    private static float ease(float from, float to, float dt, float over) {
        return from + (to - from) * (1f - (float) Math.exp(-dt / over));
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(mHold);
        removeCallbacks(mLeave);
        removeCallbacks(mStep);
        mDown = mSliding = mUp = mRunning = false;
        mPresence = 0f;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (mPresence <= 0f || mW < 2f || mH < 2f || !canvas.isHardwareAccelerated()
                || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            super.dispatchDraw(canvas);
            return;
        }
        drawLens(canvas);
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private void drawLens(Canvas canvas) {
        int w = Math.round(mW);
        int h = Math.round(mH);
        shape(w, h);
        float swell = 0.8f + 0.2f * mPresence;
        float along = swell * (1f + STRETCH * mStretch);
        float flat = swell * (1f - STRETCH / 3f * mStretch);
        float sx = mVertical ? flat : along;
        float sy = mVertical ? along : flat;
        mPlace.setScale(sx, sy, w / 2f, h / 2f);
        mPlace.postTranslate(mCx - w / 2f, mCy - h / 2f);
        mShape.transform(mPlace, mHole);

        canvas.save();
        canvas.clipOutPath(mHole);
        super.dispatchDraw(canvas);
        canvas.restore();

        if (mNode == null) mNode = new RenderNode("MeeTube slide lens");
        mNode.setPosition(0, 0, w, h);
        float bend = Math.min(mBend, 0.6f * Math.min(w, h) / 2f) * mPresence;
        if (Math.abs(bend - mBent) > 0.25f) {
            mBent = bend;
            mNode.setRenderEffect(bend < 1f ? null : refraction(w, h, bend));
        }
        // A wide lens is zoomed less: a menu row's ends would leave it.
        float zoom = 1f + (mZoom - 1f) * Math.min(1f, 2.5f * h / w) * mPresence;
        Canvas recording = mNode.beginRecording();
        try {
            recording.translate(w / 2f, h / 2f);
            recording.scale(zoom / sx, zoom / sy); // the stretch is the lens's, not the picture's
            recording.translate(-mCx, -mCy);
            super.dispatchDraw(recording);
        } finally {
            mNode.endRecording();
        }

        canvas.save();
        canvas.concat(mPlace);
        canvas.save();
        canvas.clipPath(mShape);
        canvas.drawRenderNode(mNode);
        canvas.restore();
        int alpha = Math.round(255 * mPresence);
        mGlow.setAlpha(alpha);
        canvas.drawPath(mShape, mGlow);
        mRim.setAlpha(alpha);
        mRim.draw(canvas);
        canvas.restore();
    }

    private void shape(int w, int h) {
        if (w == mShapeW && h == mShapeH) return;
        mShapeW = w;
        mShapeH = h;
        mBent = -1f;
        float r = Math.min(w, h) / 2f;
        mShape.reset();
        mShape.addRoundRect(0, 0, w, h, r, r, Path.Direction.CW);
        int ink = mLight ? 0x000000 : 0xFFFFFF; // white light would vanish on the white theme: a soft shade there
        int top = mLight ? 0x1A : 0x42, middle = mLight ? 0x0A : 0x14, bottom = mLight ? 0x14 : 0x30;
        mGlow.setShader(new LinearGradient(0, 0, 0, h, new int[] {top << 24 | ink, middle << 24 | ink, bottom << 24 | ink},
                null, Shader.TileMode.CLAMP));
        mRim = GlassView.rim(r, mDp);
        mRim.setBounds(0, 0, w, h);
    }

    @RequiresApi(api = Build.VERSION_CODES.TIRAMISU)
    private static RenderEffect refraction(int w, int h, float bend) {
        RuntimeShader lens = new RuntimeShader(GlassView.REFRACTION_AGSL);
        lens.setFloatUniform("size", w, h);
        lens.setFloatUniform("radius", Math.min(w, h) / 2f);
        lens.setFloatUniform("refractionHeight", bend);
        lens.setFloatUniform("refractionAmount", -bend);
        lens.setFloatUniform("depthEffect", 1f);
        lens.setFloatUniform("chromaticAberration", 1f);
        return RenderEffect.createRuntimeShaderEffect(lens, "content");
    }
}
