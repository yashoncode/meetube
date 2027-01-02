package com.newtube.mobile.ui.playback;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * NEWTUBE(gestures): the switches for the player's optional swipes (issue #12), on by default:
 * up and down on the sides of the fullscreen video set the brightness (left) and the volume
 * (right), sideways anywhere on the video seeks, and up goes into fullscreen, down out of it
 * (issue #710). Swipe down to minimize is YouTube's own and always on.
 *
 * <p>A private preferences file, like the mobile flavor's other one-off stores (CastPrefs,
 * ThemeMode). The player reads the switches when a swipe starts, so a change applies to the next
 * swipe without a restart.</p>
 */
public final class PlayerGesturePrefs {

    private static final String PREFS_NAME = "newtube_gestures";
    private static final String KEY_LEVEL_SWIPES = "level_swipes";
    private static final String KEY_SEEK_SWIPE = "seek_swipe";
    private static final String KEY_SEEK_SWIPE_PERCENT = "seek_swipe_percent";
    private static final String KEY_FULLSCREEN_SWIPE = "fullscreen_swipe";
    private static final String KEY_BRIGHTNESS_SWIPE = "brightness_swipe";
    private static final String KEY_VOLUME_SWIPE = "volume_swipe";
    private static final String KEY_REMEMBER_BRIGHTNESS = "remember_brightness";
    private static final String KEY_BRIGHTNESS = "brightness";
    private static final String KEY_HOLD_SPEED = "hold_speed";
    private static final String KEY_HOLD_SPEED_MODE = "hold_speed_mode";
    private static final String KEY_HOLD_SPEED_SMALL = "hold_speed_small";
    private static final String KEY_SHORTS_HOLD_ACTION = "shorts_hold_action";
    private static final String KEY_AUTO_FULLSCREEN = "auto_fullscreen";
    private static final String KEY_PULL_DOWN_ACTION = "pull_down_action";
    /** Full screen without turning the phone, for every video. */
    public static final int PULL_DOWN_UPRIGHT = 0;
    public static final int PULL_DOWN_MINIMIZE = 1;
    /** Landscape for a wide video, upright for a tall one. */
    public static final int PULL_DOWN_FULLSCREEN = 2;
    /** A Shorts long press plays at 2x for as long as it is held. */
    public static final int SHORTS_HOLD_SPEED = 0;
    /** A Shorts long press hides the buttons, the next one brings them back. */
    public static final int SHORTS_HOLD_CLEAN = 1;

    private PlayerGesturePrefs() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /**
     * MEETUBE(issue #333): swipe up and down on the left of the fullscreen video for brightness, on
     * the right for volume, each its own switch. Both start from the old shared one (KEY_LEVEL_SWIPES).
     */
    public static boolean isBrightnessSwipeOn(Context context) {
        return prefs(context).getBoolean(KEY_BRIGHTNESS_SWIPE, levelSwipes(context));
    }

    public static void setBrightnessSwipeOn(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_BRIGHTNESS_SWIPE, on).apply();
    }

    public static boolean isVolumeSwipeOn(Context context) {
        return prefs(context).getBoolean(KEY_VOLUME_SWIPE, levelSwipes(context));
    }

    public static void setVolumeSwipeOn(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_VOLUME_SWIPE, on).apply();
    }

    private static boolean levelSwipes(Context context) {
        return prefs(context).getBoolean(KEY_LEVEL_SWIPES, true);
    }

    /**
     * MEETUBE(issue #420): the swiped brightness comes back on every video, after a restart too.
     * Off, it lasts the app session for a few hours (SwipeLevels).
     */
    public static boolean isRememberBrightnessOn(Context context) {
        return prefs(context).getBoolean(KEY_REMEMBER_BRIGHTNESS, false);
    }

    public static void setRememberBrightnessOn(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_REMEMBER_BRIGHTNESS, on).apply();
    }

    /** The saved brightness 0..1, or -1 for the phone's own. */
    static float savedBrightness(Context context) {
        return prefs(context).getFloat(KEY_BRIGHTNESS, -1f);
    }

    static void saveBrightness(Context context, float level) {
        prefs(context).edit().putFloat(KEY_BRIGHTNESS, level).apply();
    }

    /** Swipe sideways on the video to seek. */
    public static boolean isSeekSwipeOn(Context context) {
        return prefs(context).getBoolean(KEY_SEEK_SWIPE, true);
    }

    public static void setSeekSwipeOn(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_SEEK_SWIPE, on).apply();
    }

    /** How far that swipe seeks, in percent of the usual distance: 100 until picked. */
    public static int seekSwipePercent(Context context) {
        return prefs(context).getInt(KEY_SEEK_SWIPE_PERCENT, 100);
    }

    public static void setSeekSwipePercent(Context context, int percent) {
        prefs(context).edit().putInt(KEY_SEEK_SWIPE_PERCENT, percent).apply();
    }

    /** MEETUBE(issue #710): swipe up on the video into full screen, down in its middle out of it. */
    public static boolean isFullscreenSwipeOn(Context context) {
        return prefs(context).getBoolean(KEY_FULLSCREEN_SWIPE, true);
    }

    public static void setFullscreenSwipeOn(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_FULLSCREEN_SWIPE, on).apply();
    }

    /** Press and hold the video for 2x; off, a hold does nothing. */
    public static boolean isHoldSpeedOn(Context context) {
        return prefs(context).getBoolean(KEY_HOLD_SPEED, true);
    }

    public static void setHoldSpeedOn(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_HOLD_SPEED, on).apply();
    }

    /** What a long press does in Shorts: 2x by default. With Hold for 2x speed off it hides the buttons. */
    public static int shortsHoldAction(Context context) {
        if (!isHoldSpeedOn(context)) {
            return SHORTS_HOLD_CLEAN;
        }
        int action = prefs(context).getInt(KEY_SHORTS_HOLD_ACTION, SHORTS_HOLD_SPEED);
        return action == SHORTS_HOLD_CLEAN ? SHORTS_HOLD_CLEAN : SHORTS_HOLD_SPEED;
    }

    public static void setShortsHoldAction(Context context, int action) {
        prefs(context).edit().putInt(KEY_SHORTS_HOLD_ACTION,
                action == SHORTS_HOLD_CLEAN ? SHORTS_HOLD_CLEAN : SHORTS_HOLD_SPEED).apply();
    }

    /** Sliding during that hold opens Speed mode's panel, for another speed (the default); off, it is plain 2x. */
    public static boolean isHoldSpeedModeOn(Context context) {
        return prefs(context).getBoolean(KEY_HOLD_SPEED_MODE, true);
    }

    /** Speed mode during a hold stays in the small pill instead of opening its panel; off until picked. */
    public static boolean isHoldPillSmall(Context context) {
        return prefs(context).getBoolean(KEY_HOLD_SPEED_SMALL, false);
    }

    public static void setHoldPillSmall(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_HOLD_SPEED_SMALL, on).apply();
    }

    public static void setHoldSpeedModeOn(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_HOLD_SPEED_MODE, on).apply();
    }

    /** A wide video goes straight to landscape full screen when it opens upright; off by default. */
    public static boolean isAutoFullscreenOn(Context context) {
        return prefs(context).getBoolean(KEY_AUTO_FULLSCREEN, false);
    }

    public static void setAutoFullscreenOn(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_AUTO_FULLSCREEN, on).apply();
    }

    /** What pulling down the page under a video does: one of PULL_DOWN_*, upright full screen by default. */
    public static int pullDownAction(Context context) {
        return prefs(context).getInt(KEY_PULL_DOWN_ACTION, PULL_DOWN_UPRIGHT);
    }

    public static void setPullDownAction(Context context, int action) {
        prefs(context).edit().putInt(KEY_PULL_DOWN_ACTION, action).apply();
    }
}
