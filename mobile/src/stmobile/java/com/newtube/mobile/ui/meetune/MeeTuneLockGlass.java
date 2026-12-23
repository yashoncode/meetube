package com.newtube.mobile.ui.meetune;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.newtube.mobile.ui.common.Glass;
import com.newtube.mobile.ui.common.GlassView;
import com.newtube.mobile.ui.common.Motion;

/**
 * MEETUNE(lock screen music): MeeTube's frosted glass ({@link GlassView}'s look) as a background for the lock
 * screen's card, its round buttons and the passcode keys. What it frosts is a picture that is small and blurred
 * already ({@link Frost}), so it costs a bitmap draw and works on every Android version. A press lights the glass
 * from under the finger. With Liquid glass off only the frost, the tint and a hairline are left.
 */
final class MeeTuneLockGlass extends Drawable {
    /** {@link MeeTuneLock#CARD}'s looks, and glass that is only there under a press. */
    static final int GLASS = 0, CLEAR = 1, DARK = 2, NONE = 3, ON_PRESS = 4;
    /** Glass that lies on glass: a faint tint and its edge, nothing frosted again. */
    static final int THIN = 5;
    private static final float SATURATION = 1.5f;
    /** The glass magnifies what is behind it a little, so its edge is seen on a smooth picture too. */
    private static final float LENS = 1.3f;
    private static final int NOISE_ALPHA = 8;

    /** The blurred picture behind the glass, which fills {@link #root}. */
    static final class Frost {
        private final View root;
        @Nullable Bitmap picture;
        /** How dark the picture is made, 0 to 255. */
        int dim;
        /** The song's colour, which gathers at a card's foot; 0 for none. */
        int light;

        Frost(@NonNull View root) {
            this.root = root;
        }
    }

    private final View mHost;
    private final Frost mFrost;
    private final boolean mLiquid;
    private final float mDensity;
    private final Paint mPicture = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint mTint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint mEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mDepth = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mNoise = new Paint();
    private final Paint mGlow = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint mLight = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private int mLightColor;
    private final Matrix mMatrix = new Matrix();
    private final RectF mBox = new RectF();
    private final Path mShape = new Path();
    private final Rect mRimBox = new Rect();
    private int mKind;
    private float mCorner; // below 0: a disc in the middle
    private float mRadius;
    @Nullable private Drawable mRim;
    private float mPress, mTouchX = Float.NaN, mTouchY;
    private boolean mPressed;
    @Nullable private ValueAnimator mAnimator;

    /** A round key. */
    MeeTuneLockGlass(@NonNull View host, @NonNull Frost frost, int kind) {
        Context context = host.getContext();
        mHost = host;
        mFrost = frost;
        mLiquid = Glass.isLiquid(context);
        mDensity = context.getResources().getDisplayMetrics().density;
        mKind = kind;
        mCorner = -1f;
        ColorMatrix saturate = new ColorMatrix();
        saturate.setSaturation(SATURATION);
        mPicture.setColorFilter(new ColorMatrixColorFilter(saturate));
        mEdge.setStyle(Paint.Style.STROKE);
        mEdge.setStrokeWidth(Math.max(1f, mDensity));
        mDepth.setStyle(Paint.Style.STROKE);
        mDepth.setStrokeWidth(7 * mDensity);
        mDepth.setMaskFilter(new BlurMaskFilter(5 * mDensity, BlurMaskFilter.Blur.NORMAL));
        mNoise.setShader(new BitmapShader(GlassView.noise(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        mNoise.setAlpha(NOISE_ALPHA);
    }

    void style(int kind, float corner) {
        mKind = kind;
        mCorner = corner;
        onBoundsChange(getBounds());
        invalidateSelf();
    }

    float corner() {
        return Math.max(0f, mCorner);
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        mBox.set(bounds);
        if (mCorner < 0f) {
            float half = Math.min(bounds.width(), bounds.height()) / 2f;
            mBox.set(bounds.exactCenterX() - half, bounds.exactCenterY() - half, bounds.exactCenterX() + half, bounds.exactCenterY() + half);
        }
        float inset = mEdge.getStrokeWidth() / 2f;
        mBox.inset(inset, inset);
        mRim = null;
        mLight.setShader(null);
        mShape.rewind();
        if (mBox.isEmpty()) {
            return;
        }
        mRadius = Math.min(mCorner < 0f ? Float.MAX_VALUE : mCorner, Math.min(mBox.width(), mBox.height()) / 2f);
        mShape.addRoundRect(mBox, mRadius, mRadius, Path.Direction.CW);
        boolean dark = mKind == DARK;
        mTint.setShader(new LinearGradient(0, mBox.top, 0, mBox.bottom, dark ? 0x80000000 : 0x26FFFFFF, dark ? 0x99000000 : 0x14FFFFFF, Shader.TileMode.CLAMP));
        mEdge.setShader(new LinearGradient(0, mBox.top, 0, mBox.bottom, dark ? 0x33FFFFFF : 0x38FFFFFF, dark ? 0x14FFFFFF : 0x14FFFFFF, Shader.TileMode.CLAMP));
        // The thickness of the glass: light gathers inside its top left and bottom right edge.
        mDepth.setShader(new LinearGradient(mBox.left, mBox.top, mBox.right, mBox.bottom,
                new int[] {dark ? 0x26FFFFFF : 0x4DFFFFFF, 0x08FFFFFF, dark ? 0x1AFFFFFF : 0x38FFFFFF}, null, Shader.TileMode.CLAMP));
        if (mLiquid) {
            mBox.round(mRimBox);
            mRim = GlassView.rim(mRadius, mDensity);
            mRim.setBounds(mRimBox);
        }
        glow();
    }

    private void glow() {
        float x = Float.isNaN(mTouchX) ? mBox.centerX() : Math.max(mBox.left, Math.min(mBox.right, mTouchX));
        float y = Float.isNaN(mTouchX) ? mBox.centerY() : Math.max(mBox.top, Math.min(mBox.bottom, mTouchY));
        mGlow.setShader(new RadialGradient(x, y, Math.max(1f, Math.max(mBox.width(), mBox.height())),
                new int[] {0x99FFFFFF, 0x59FFFFFF, 0x33FFFFFF}, new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (mKind == NONE || mBox.isEmpty() || mKind == ON_PRESS && mPress == 0f) {
            return;
        }
        boolean filled = mKind == GLASS || mKind == DARK;
        int save = canvas.save();
        canvas.clipPath(mShape);
        if (filled && mFrost.picture != null) {
            place(mFrost.picture);
            canvas.drawBitmap(mFrost.picture, mMatrix, mPicture);
            if (mFrost.dim > 0) {
                canvas.drawColor(mFrost.dim << 24);
            }
        }
        if (filled || mKind == THIN) {
            canvas.drawRect(mBox, mTint);
        }
        if (mLiquid && filled && mCorner >= 0f && mFrost.light != 0) {
            light(canvas);
        }
        if (mPress > 0f) {
            mGlow.setAlpha(Math.round(255 * mPress));
            canvas.drawRect(mBox, mGlow);
        }
        if (mLiquid && filled) {
            canvas.drawRect(mBox, mNoise);
            canvas.drawRoundRect(mBox, mRadius, mRadius, mDepth);
        }
        canvas.restoreToCount(save);
        float shown = mKind == ON_PRESS ? mPress : 1f;
        mEdge.setAlpha(Math.round(255 * shown));
        canvas.drawRoundRect(mBox, mRadius, mRadius, mEdge);
        if (mRim != null) {
            mRim.setAlpha(Math.round((mKind == THIN ? 0x40 : 0x80) * shown));
            mRim.draw(canvas);
        }
    }

    /** The song's colour along the card's foot, strongest in its middle, as if the glass caught it. */
    private void light(Canvas canvas) {
        if (mLight.getShader() == null || mLightColor != mFrost.light) {
            mLightColor = mFrost.light;
            int clear = mLightColor & 0x00FFFFFF;
            Shader glow = new RadialGradient(0, 0, 1f, new int[] {clear | 0xB3000000, clear | 0x40000000, clear},
                    new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
            Matrix flat = new Matrix();
            flat.setScale(mBox.width() * 0.62f, 26 * mDensity);
            flat.postTranslate(mBox.centerX(), mBox.bottom);
            glow.setLocalMatrix(flat);
            mLight.setShader(glow);
        }
        canvas.drawRect(mBox.left, mBox.bottom - 26 * mDensity, mBox.right, mBox.bottom, mLight);
    }

    /** Lays the picture where it is behind the host: it fills the root, cropped, and is magnified around the glass. */
    private void place(Bitmap picture) {
        float x = 0f, y = 0f;
        View view = mHost;
        while (view != mFrost.root) {
            x += view.getLeft() + view.getTranslationX();
            y += view.getTop() + view.getTranslationY();
            if (!(view.getParent() instanceof View)) {
                break;
            }
            view = (View) view.getParent();
        }
        int w = mFrost.root.getWidth(), h = mFrost.root.getHeight();
        float scale = Math.max(w / (float) picture.getWidth(), h / (float) picture.getHeight());
        mMatrix.setScale(scale, scale);
        mMatrix.postTranslate((w - picture.getWidth() * scale) / 2f - x, (h - picture.getHeight() * scale) / 2f - y);
        if (mLiquid) {
            mMatrix.postScale(LENS, LENS, mBox.centerX(), mBox.centerY());
        }
    }

    // ---------------------------------------------------------------- the press

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    public void setHotspot(float x, float y) {
        mTouchX = x;
        mTouchY = y;
        if (mPressed) {
            glow();
            invalidateSelf();
        }
    }

    @Override
    protected boolean onStateChange(@NonNull int[] states) {
        boolean pressed = false;
        for (int state : states) {
            pressed |= state == android.R.attr.state_pressed;
        }
        if (pressed == mPressed) {
            return false;
        }
        mPressed = pressed;
        if (pressed) {
            glow();
        }
        if (mAnimator != null) {
            mAnimator.cancel();
        }
        mAnimator = ValueAnimator.ofFloat(mPress, pressed ? 1f : 0f);
        mAnimator.setDuration(pressed ? 90 : 380); // MeeTube's own glass press
        mAnimator.setInterpolator(Motion.STANDARD);
        mAnimator.addUpdateListener(a -> {
            mPress = (float) a.getAnimatedValue();
            invalidateSelf();
        });
        mAnimator.start();
        return true;
    }

    @Override
    public void setAlpha(int alpha) {
        // the host's own alpha fades it
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
