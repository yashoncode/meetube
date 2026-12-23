package com.newtube.mobile.ui.playback;

import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * MEETUNE(seek glow): the light a song bar's played part trails: coloured, turning white at its head, with a soft
 * flare behind the head that thins out along the line. MeeTune's player and its lock screen both draw it.
 */
public final class MeeTuneSeekTail {
    /** The choices: none, in the song's colour, in MeeTune's own pink. */
    public static final int OFF = 0, SONG = 1, MEETUNE = 2;
    private static final int PINK = 0xFFFF3D7F;

    private final float mDensity;
    private final Paint mFlare = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();

    public MeeTuneSeekTail(float density) {
        mDensity = density;
        mFlare.setMaskFilter(new BlurMaskFilter(4 * density, BlurMaskFilter.Blur.NORMAL));
    }

    /** The light's colour: {@code accent} (a cover's) made bright enough to glow; a grey one glows white. */
    public static int color(int kind, int accent) {
        if (kind == MEETUNE) {
            return PINK;
        }
        float[] hsv = new float[3];
        Color.colorToHSV(accent, hsv);
        if (hsv[1] >= 0.12f) {
            hsv[1] = Math.max(0.45f, Math.min(0.8f, hsv[1]));
        }
        hsv[2] = 1f;
        return Color.HSVToColor(hsv);
    }

    /** The played part's paint, from {@code left} to the head at {@code x}. */
    public Shader shader(float left, float x, int color) {
        return new LinearGradient(left, 0, Math.max(left + 1, x), 0, new int[] {color, color, Color.WHITE},
                new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
    }

    /** The flare, under the bar. {@code half}: half the line's height. */
    public void draw(Canvas canvas, float left, float x, float cy, float half, int color) {
        if (Build.VERSION.SDK_INT < 28 || x - left < 2 * mDensity) { // the blur draws on the GPU from Android 9
            return;
        }
        float tail = Math.max(left, x - 110 * mDensity), wide = Math.max(tail, x - 26 * mDensity), high = half + 5 * mDensity;
        mPath.rewind(); // a drop lying on its side, fullest a little behind the head
        mPath.moveTo(tail, cy);
        mPath.quadTo((tail + wide) / 2f, cy - half, wide, cy - high);
        mPath.quadTo(x, cy - high, x + 2 * mDensity, cy);
        mPath.quadTo(x, cy + high, wide, cy + high);
        mPath.quadTo((tail + wide) / 2f, cy + half, tail, cy);
        mPath.close();
        mFlare.setShader(new LinearGradient(tail, 0, Math.max(tail + 1, x), 0,
                new int[] {color & 0x00FFFFFF, color & 0x00FFFFFF | 0xB3000000, 0x80FFFFFF}, new float[] {0f, 0.75f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(mPath, mFlare);
    }

    /** A small picture of the bar for the settings: {@code kind} as above, the song's colour a warm yellow. */
    public static Drawable picture(float density, int kind) {
        MeeTuneSeekTail tail = new MeeTuneSeekTail(density);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        return new Drawable() {
            @Override
            public void draw(@NonNull Canvas canvas) {
                Rect b = getBounds();
                float left = b.left + 16 * density, right = b.right - 16 * density, x = left + (right - left) * 0.62f;
                float cy = b.exactCenterY(), half = 3 * density;
                paint.setShader(null);
                paint.setColor(0xFF1B1719); // the player is dark in both themes
                canvas.drawRoundRect(b.left, b.top, b.right, b.bottom, 16 * density, 16 * density, paint);
                paint.setColor(0x47FFFFFF);
                canvas.drawRoundRect(left, cy - half, right, cy + half, half, half, paint);
                paint.setColor(Color.WHITE);
                if (kind != OFF) {
                    int color = MeeTuneSeekTail.color(kind, 0xFFE8B04A);
                    tail.draw(canvas, left, x, cy, half, color);
                    paint.setShader(tail.shader(left, x, color));
                }
                canvas.drawRoundRect(left, cy - half, x, cy + half, half, half, paint);
            }

            @Override
            public void setAlpha(int alpha) {
            }

            @Override
            public void setColorFilter(@Nullable ColorFilter filter) {
            }

            @Override
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        };
    }
}
