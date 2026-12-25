package com.newtube.mobile.ui.meetune;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.Arrays;
import java.util.List;

/**
 * MEETUBE(setup): what the first-run setup's MeeTune page picks from: how much the player shows, in one
 * tap, and its style. It writes the switches MeeTune's Customize > Player has, nothing of its own.
 */
public final class MeeTunePlayerSetup {
    /** The volume and pill gone and two buttons; the volume and the main buttons; everything (the default). */
    public static final int MINIMAL = 0, ESSENTIALS = 1, EVERYTHING = 2;
    public static final int[] PRESETS = {R.string.setup_player_minimal, R.string.setup_player_essentials, R.string.setup_player_everything};
    public static final int[] PRESET_TEXTS = {R.string.setup_player_minimal_text, R.string.setup_player_essentials_text,
            R.string.setup_player_everything_text};

    private static final String[] SWITCHES = {"player_volume", "lyrics_line", "player_format", "best_part", "lyrics_hint"};
    private static final List<List<String>> ON = Arrays.asList(
            Arrays.asList("player_button_lyrics", "player_button_queue"),
            Arrays.asList("player_volume", "lyrics_line", "player_button_mode", "player_button_lyrics", "player_button_cast", "player_button_queue"),
            null); // all

    private MeeTunePlayerSetup() {
    }

    public static int[] styles() {
        return MeeTuneSongMenu.STYLES;
    }

    public static Drawable stylePicture(Context context, int style) {
        return new MeeTuneSettings.StylePicture(context, style);
    }

    public static void setStyle(Context context, int style) {
        MeeTune.setPlayerStyle(context, style);
    }

    /** The preset the switches make up, or -1 for a mix of one's own. */
    public static int preset(Context context) {
        SharedPreferences prefs = MeeTune.prefs(context);
        for (int preset = MINIMAL; preset <= EVERYTHING; preset++) {
            boolean same = true;
            for (String key : keys()) {
                same &= prefs.getBoolean(key, true) == isOn(preset, key);
            }
            if (same) {
                return preset;
            }
        }
        return -1;
    }

    public static void apply(Context context, int preset) {
        SharedPreferences.Editor edit = MeeTune.prefs(context).edit();
        for (String key : keys()) {
            edit.putBoolean(key, isOn(preset, key));
        }
        edit.apply();
    }

    private static String[] keys() {
        String[] keys = Arrays.copyOf(SWITCHES, SWITCHES.length + MeeTune.PLAYER_BUTTONS.length);
        for (int i = 0; i < MeeTune.PLAYER_BUTTONS.length; i++) {
            keys[SWITCHES.length + i] = "player_button_" + MeeTune.PLAYER_BUTTONS[i];
        }
        return keys;
    }

    private static boolean isOn(int preset, String key) {
        List<String> on = ON.get(preset);
        return on == null || on.contains(key);
    }

    public static Drawable presetPicture(Context context, int preset) {
        return new PresetPicture(preset);
    }

    /** A sketch of the player with what {@code preset} leaves on it; dark in either theme, as the player is. */
    private static final class PresetPicture extends Drawable {
        private final int mPreset;
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private final Path mPath = new Path();

        PresetPicture(int preset) {
            mPreset = preset;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            float h = getBounds().height(), w = Math.min(getBounds().width(), h * 0.5f);
            float u = w / 100f; // a hundredth of the screen's width; it is 200 tall
            canvas.save();
            canvas.translate(getBounds().exactCenterX() - w / 2, getBounds().exactCenterY() - 100 * u);
            shade(new LinearGradient(0, 0, 0, 200 * u, 0xFF6B3F86, 0xFF140F1C, Shader.TileMode.CLAMP));
            bar(canvas, 0, 0, 100, 200, 14, u);
            shade(null);
            mPaint.setColor(0x66FFFFFF);
            bar(canvas, 42, 8, 58, 10, 1, u);

            boolean minimal = mPreset == MINIMAL;
            float cover = minimal ? 80 : 62;
            float y = 18 + cover;
            shade(new LinearGradient(0, 18 * u, 100 * u, y * u, 0xFFFF8A65, 0xFFB03A8C, Shader.TileMode.CLAMP));
            bar(canvas, 50 - cover / 2, 18, 50 + cover / 2, y, 7, u);
            shade(null);

            // The name and artist, the Best part pill beside them.
            y += 10;
            mPaint.setColor(0xFFFFFFFF);
            bar(canvas, 12, y, 56, y + 5, 2.5f, u);
            mPaint.setColor(0x99FFFFFF);
            bar(canvas, 12, y + 9, 40, y + 12, 1.5f, u);
            if (mPreset == EVERYTHING) {
                mPaint.setColor(0x40FFFFFF);
                bar(canvas, 66, y, 88, y + 9, 4.5f, u);
            }
            y += 23;
            mPaint.setColor(0x40FFFFFF);
            bar(canvas, 12, y - 1, 88, y + 1, 1, u);
            mPaint.setColor(0xFFFFFFFF);
            bar(canvas, 12, y - 1, 48, y + 1, 1, u);
            canvas.drawCircle(48 * u, y * u, 2.5f * u, mPaint);
            y += 19;
            mPaint.setColor(0x33FFFFFF);
            canvas.drawCircle(50 * u, y * u, 10 * u, mPaint);
            mPaint.setColor(0xFFFFFFFF);
            arrow(canvas, 50, y, 4.5f, u);
            arrow(canvas, 78, y, 3.2f, u);
            arrow(canvas, 22, y, -3.2f, u);
            if (!minimal) { // the volume
                y += 19;
                mPaint.setColor(0x40FFFFFF);
                bar(canvas, 20, y - 1.5f, 80, y + 1.5f, 1.5f, u);
                mPaint.setColor(0xCCFFFFFF);
                bar(canvas, 20, y - 1.5f, 58, y + 1.5f, 1.5f, u);
            }
            if (mPreset == EVERYTHING) { // the song's details
                mPaint.setColor(0x33FFFFFF);
                bar(canvas, 28, y + 7, 72, y + 16, 4.5f, u);
                mPaint.setColor(0xFFD9B8F0);
                bar(canvas, 32, y + 9.5f, 45, y + 13.5f, 1.5f, u);
                mPaint.setColor(0x99FFFFFF);
                bar(canvas, 48, y + 10.5f, 67, y + 12.5f, 1, u);
            }
            int buttons = 0;
            for (String name : MeeTune.PLAYER_BUTTONS) {
                buttons += isOn(mPreset, "player_button_" + name) ? 1 : 0;
            }
            mPaint.setColor(0x4DFFFFFF);
            for (int i = 0; i < buttons; i++) {
                canvas.drawCircle((50 + (i - (buttons - 1) / 2f) * 16) * u, 185 * u, 5.5f * u, mPaint);
            }
            canvas.restore();
        }

        private void shade(@Nullable Shader shader) {
            mPaint.setColor(0xFFFFFFFF);
            mPaint.setShader(shader);
        }

        private void bar(Canvas canvas, float l, float t, float r, float b, float corner, float u) {
            mRect.set(l * u, t * u, r * u, b * u);
            canvas.drawRoundRect(mRect, corner * u, corner * u, mPaint);
        }

        /** A play arrow {@code r} big, pointing back when negative. */
        private void arrow(Canvas canvas, float cx, float cy, float r, float u) {
            mPath.reset();
            mPath.moveTo((cx - r * 0.7f) * u, (cy - Math.abs(r)) * u);
            mPath.lineTo((cx + r) * u, cy * u);
            mPath.lineTo((cx - r * 0.7f) * u, (cy + Math.abs(r)) * u);
            mPath.close();
            canvas.drawPath(mPath, mPaint);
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
    }
}
