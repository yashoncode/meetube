package com.newtube.mobile.ui.common;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

/** MEETUBE(themes): a theme's drawings: the page behind a screen, and its tile in Settings. */
public final class LookArt {
    private LookArt() {
    }

    private abstract static class Art extends Drawable {
        final Look look;
        final float dp;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Art(Look look, float dp) {
            this.look = look;
            this.dp = dp;
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.OPAQUE;
        }
    }

    /**
     * The page colour and the theme's pattern. The pattern fades out towards the top and the bottom,
     * where the status strip and the bars are the plain page colour.
     */
    static final class Page extends Art {
        private final Shader[] mShaders = new Shader[2];

        Page(Look look, float dp) {
            super(look, dp);
        }

        @Override
        protected void onBoundsChange(@NonNull Rect b) {
            mShaders[0] = mShaders[1] = null;
            float w = b.width();
            float h = b.height();
            if (w <= 0 || h <= 0 || look.hasScene()) {
                return;
            }
            int accent = look.accent;
            float strong = look.dark ? 0.26f : 0.20f;
            if (look.pattern == Look.GLOW) {
                float r = Math.min(w * 0.85f, h * 0.3f);
                mShaders[0] = new RadialGradient(b.left + w * 0.1f, b.top + h * 0.36f, r, see(accent, strong), see(accent, 0),
                        Shader.TileMode.CLAMP);
                mShaders[1] = new RadialGradient(b.left + w * 0.95f, b.top + h * 0.64f, r, see(accent, strong * 0.7f),
                        see(accent, 0), Shader.TileMode.CLAMP);
            } else if (look.pattern == Look.SUNSET) {
                mShaders[0] = new LinearGradient(0, b.top, 0, b.bottom,
                        new int[] {see(accent, 0), see(accent, strong * 0.3f), see(accent, strong * 1.2f), see(accent, 0)},
                        new float[] {0.3f, 0.55f, 0.78f, 0.97f}, Shader.TileMode.CLAMP);
            } else {
                mShaders[0] = new ComposeShader(new BitmapShader(tile(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT),
                        new LinearGradient(0, b.top, 0, b.bottom, new int[] {0, 0xFF000000, 0xFF000000, 0},
                                new float[] {0.08f, 0.24f, 0.76f, 0.92f}, Shader.TileMode.CLAMP), PorterDuff.Mode.DST_IN);
            }
        }

        /** One repeat of the lines, dots or grid. */
        private Bitmap tile() {
            int size = Math.max(3, Math.round(dp * (look.pattern == Look.LINES ? 4 : look.pattern == Look.DOTS ? 18 : 30)));
            Bitmap tile = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(tile);
            Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
            float line = Math.max(1, dp * 0.75f);
            if (look.pattern == Look.DOTS) {
                ink.setColor(see(look.text, 0.16f));
                canvas.drawCircle(size / 2f, size / 2f, Math.max(1, dp * 1.1f), ink);
            } else {
                ink.setColor(see(look.text, look.pattern == Look.LINES ? 0.05f : 0.08f));
                canvas.drawRect(0, 0, size, line, ink);
                if (look.pattern == Look.GRID) {
                    canvas.drawRect(0, line, line, size, ink);
                }
            }
            return tile;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (look.hasScene()) {
                if (!getBounds().isEmpty()) {
                    paint.setFilterBitmap(true);
                    canvas.drawBitmap(Scene.page(look, getBounds().width(), getBounds().height()), null, getBounds(), paint);
                }
                return;
            }
            paint.setShader(null);
            paint.setColor(look.page);
            canvas.drawRect(getBounds(), paint);
            for (Shader shader : mShaders) {
                if (shader != null) {
                    paint.setColor(0xFF000000); // a shader takes the paint's alpha
                    paint.setShader(shader);
                    canvas.drawRect(getBounds(), paint);
                }
            }
        }
    }

    /** A little phone in the theme: its page, two videos, the bottom bar with the accent on its tab. */
    public static final class Tile extends Art {
        private final Page mPage;
        private final Path mClip = new Path();
        private final RectF mRect = new RectF();
        @Nullable private android.graphics.Bitmap mScene;

        public Tile(Look look, float dp) {
            super(look, dp);
            mPage = new Page(look, dp * 0.45f);
        }

        @Override
        protected void onBoundsChange(@NonNull Rect b) {
            mPage.setBounds(b);
            mScene = null;
            mClip.reset();
            mClip.addRoundRect(new RectF(b), 11 * dp, 11 * dp, Path.Direction.CW);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            float w = b.width();
            float h = b.height();
            canvas.save();
            canvas.clipPath(mClip);
            if (look.hasScene()) {
                if (mScene == null) { // when first seen: most of the row is off screen
                    mScene = Scene.draw(look, b.width(), b.height());
                }
                canvas.drawBitmap(mScene, b.left, b.top, null);
            } else if (look.pattern == Look.NONE) {
                canvas.drawColor(look.page);
            } else {
                mPage.draw(canvas);
            }
            canvas.translate(b.left, b.top);
            float pad = w * 0.12f;
            bar(canvas, pad, h * 0.08f, w * 0.40f, h * 0.035f, look.text);
            for (int i = look.hasScene() ? 2 : 0; i < 2; i++) { // a scene is its own picture
                float top = h * (0.17f + 0.33f * i);
                bar(canvas, pad, top, w - 2 * pad, h * 0.20f, look.cards);
                bar(canvas, pad, top + h * 0.225f, w * (i == 0 ? 0.58f : 0.46f), h * 0.026f, look.text);
                bar(canvas, pad, top + h * 0.268f, w * 0.32f, h * 0.022f, see(look.text, 0.5f));
            }
            bar(canvas, pad, h * 0.85f, w - 2 * pad, h * 0.09f, look.cards);
            bar(canvas, pad + w * 0.05f, h * 0.875f, w * 0.18f, h * 0.04f, look.accent);
            canvas.restore();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp);
            paint.setColor(see(look.text, 0.16f));
            canvas.drawPath(mClip, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void bar(Canvas canvas, float x, float y, float width, float height, int color) {
            paint.setColor(color);
            mRect.set(x, y, x + width, y + height);
            float r = Math.min(height / 2, 4 * dp);
            canvas.drawRoundRect(mRect, r, r, paint);
        }
    }

    private static int see(int color, float alpha) {
        return ColorUtils.setAlphaComponent(color, Math.round(255 * alpha));
    }
}
