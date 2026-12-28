package com.newtube.mobile.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.view.TextureView;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * MEETUBE(video colours): the picture's look, one colour matrix the GPU applies as it draws the
 * video's texture. Off ("Original") until the user picks something. A SurfaceView can't take it, so
 * while it is on the player keeps HDR, 4K and 60 fps on the texture too (updateHdrOutput).
 * Main thread only.
 */
public final class VideoColors {
    /** The sliders, each -100..100 with 0 in the middle: what a look is made of, in this order. */
    public static final int[] SLIDERS = {
            R.string.video_colors_exposure, R.string.video_colors_brightness, R.string.video_colors_contrast,
            R.string.video_colors_saturation, R.string.video_colors_hue, R.string.video_colors_warmth,
            R.string.video_colors_tint};

    public static final int[] PRESET_NAMES = {
            R.string.video_colors_original, R.string.video_colors_vivid, R.string.video_colors_punchy,
            R.string.video_colors_anime, R.string.video_colors_cinema, R.string.video_colors_warm,
            R.string.video_colors_cool, R.string.video_colors_soft, R.string.video_colors_bright,
            R.string.video_colors_night, R.string.video_colors_sunset, R.string.video_colors_ocean,
            R.string.video_colors_vintage, R.string.video_colors_faded, R.string.video_colors_sepia,
            R.string.video_colors_bw, R.string.video_colors_noir};

    /** exposure, brightness, contrast, saturation, hue, warmth, tint. */
    private static final int[][] PRESETS = {
            {0, 0, 0, 0, 0, 0, 0},
            {5, 0, 15, 35, 0, 0, 0},
            {0, -5, 35, 25, 0, 5, 0},
            {10, 5, 10, 50, 0, 0, 5},
            {-5, -5, 20, -10, 0, 15, -5},
            {0, 0, 0, 5, 0, 40, 0},
            {0, 0, 0, 5, 0, -40, 0},
            {5, 10, -20, -5, 0, 10, 0},
            {35, 5, 0, 10, 0, 0, 0},
            {-35, 0, -5, -15, 0, 60, 0},
            {0, 0, 10, 20, 0, 45, 25},
            {0, 0, 10, 15, 0, -45, -15},
            {0, 10, -15, -35, 0, 35, 5},
            {5, 25, -35, -30, 0, 0, 0},
            {0, 0, 0, -100, 0, 90, 0},
            {0, 0, 0, -100, 0, 0, 0},
            {-10, -5, 45, -100, 0, 0, 0}};

    private static final String KEY = "video_colors";
    /** The user's own last look, kept while a preset is on. */
    private static final String KEY_CUSTOM = "video_colors_custom";

    /** Every view on screen that shows video or a frame of it. */
    private static final Set<View> sViews = Collections.newSetFromMap(new WeakHashMap<>());

    private VideoColors() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("meetube_player", Context.MODE_PRIVATE);
    }

    public static boolean isOn(Context context) {
        return !prefs(context).getString(KEY, "").isEmpty();
    }

    @NonNull
    public static int[] get(Context context) {
        return parse(prefs(context).getString(KEY, ""));
    }

    /** Saves the look and shows it at once. {@code own}: made with the sliders, so kept as Custom. */
    public static void set(Context context, @NonNull int[] look, boolean own) {
        String saved = Arrays.equals(look, PRESETS[0]) ? "" : format(look);
        SharedPreferences.Editor editor = prefs(context).edit().putString(KEY, saved);
        if (own) {
            editor.putString(KEY_CUSTOM, saved);
        }
        editor.apply();
        showOriginal(context, false);
    }

    /** The user's own look, or null before they made one. */
    @Nullable
    public static int[] getCustom(Context context) {
        String saved = prefs(context).getString(KEY_CUSTOM, "");
        return saved.isEmpty() ? null : parse(saved);
    }

    @NonNull
    public static int[] preset(int index) {
        return PRESETS[index].clone();
    }

    /** Which preset {@code look} is, or -1 for the user's own. */
    public static int indexOf(@NonNull int[] look) {
        for (int i = 0; i < PRESETS.length; i++) {
            if (Arrays.equals(PRESETS[i], look)) {
                return i;
            }
        }
        return -1;
    }

    /** From now on {@code view} (a video texture, or an image of a raw frame) is drawn in the picked colours. */
    public static void track(@NonNull View view) {
        sViews.add(view);
        ColorFilter filter = filter(get(view.getContext()));
        if (filter != null) {
            apply(view, filter);
        }
    }

    /** {@code original}: the video as it is, to compare; false puts the picked colours back. */
    public static void showOriginal(Context context, boolean original) {
        ColorFilter filter = original ? null : filter(get(context));
        for (View view : sViews) {
            apply(view, filter);
        }
    }

    private static void apply(View view, @Nullable ColorFilter filter) {
        if (view instanceof TextureView) {
            Paint paint = null;
            if (filter != null) {
                paint = new Paint();
                paint.setColorFilter(filter);
            }
            ((TextureView) view).setLayerPaint(paint);
        } else {
            ((ImageView) view).setColorFilter(filter);
        }
    }

    /** Null when there is nothing to change. */
    @Nullable
    public static ColorFilter filter(@NonNull int[] look) {
        return Arrays.equals(look, PRESETS[0]) ? null : new ColorMatrixColorFilter(matrix(look));
    }

    static ColorMatrix matrix(int[] look) {
        float gain = (float) Math.pow(2, look[0] / 100f); // a stop either way
        float contrast = 1f + look[2] / 200f;
        float offset = 127.5f * (1f - contrast) + look[1] * 0.64f;
        float warmth = look[5] / 100f * 0.3f;
        ColorMatrix matrix = new ColorMatrix();
        matrix.setScale(gain, gain, gain, 1f);
        matrix.postConcat(new ColorMatrix(new float[] {
                contrast, 0, 0, 0, offset,
                0, contrast, 0, 0, offset,
                0, 0, contrast, 0, offset,
                0, 0, 0, 1, 0}));
        ColorMatrix step = new ColorMatrix();
        step.setSaturation(1f + look[3] / 100f);
        matrix.postConcat(step);
        matrix.postConcat(hue((float) Math.toRadians(look[4] * 1.8f)));
        step.setScale(1f + warmth, 1f - look[6] / 100f * 0.2f, 1f - warmth, 1f);
        matrix.postConcat(step);
        return matrix;
    }

    /** Turns the colours around the grey axis (as the SVG/CSS hue-rotate): greys and brightness stay. */
    private static ColorMatrix hue(float radians) {
        float c = (float) Math.cos(radians);
        float s = (float) Math.sin(radians);
        float r = 0.213f;
        float g = 0.715f;
        float b = 0.072f;
        return new ColorMatrix(new float[] {
                r + c * (1 - r) - s * r, g - c * g - s * g, b - c * b + s * (1 - b), 0, 0,
                r - c * r + s * 0.143f, g + c * (1 - g) + s * 0.140f, b - c * b - s * 0.283f, 0, 0,
                r - c * r - s * (1 - r), g - c * g + s * g, b + c * (1 - b) + s * b, 0, 0,
                0, 0, 0, 1, 0});
    }

    static String format(int[] look) {
        StringBuilder text = new StringBuilder();
        for (int value : look) {
            text.append(text.length() > 0 ? "," : "").append(value);
        }
        return text.toString();
    }

    /** A backup file can carry anything here: what isn't a look reads as Original. */
    static int[] parse(String saved) {
        int[] look = new int[SLIDERS.length];
        String[] parts = saved.split(",");
        if (parts.length != look.length) {
            return look;
        }
        try {
            for (int i = 0; i < look.length; i++) {
                look[i] = Math.max(-100, Math.min(100, Integer.parseInt(parts[i])));
            }
        } catch (NumberFormatException e) {
            return new int[look.length];
        }
        return look;
    }
}
