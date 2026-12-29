package com.newtube.mobile.ui.meetune;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * MEETUNE(lock screen music): the lock screen's own choices, one int per key (a switch is 0 or 1), in a file of
 * their own. Every key has its default here; the page that changes them is {@link MeeTuneLockSettings}, the
 * screen that wears them {@link MeeTuneLockFace}.
 */
public final class MeeTuneLock {
    private static final String FILE = "meetune_lock";
    private static final Map<String, Integer> DEFAULTS = new HashMap<>();

    // ------------------------------------------------------------------ clock
    public static final String CLOCK = key("clock", 1);
    /** 0 the app's font, 1 thin, 2 serif, 3 condensed, 4 monospace, 5 handwriting. */
    public static final String CLOCK_FONT = key("clock_font", 0);
    /** Percent of the usual size, 60 to 140. */
    public static final String CLOCK_SIZE = key("clock_size", 100);
    /** 0 glass (see-through), 1 solid, 2 outline, 3 the song's colour, 4 a colour of one's own ({@link #CLOCK_COLOR}). */
    public static final String CLOCK_LOOK = key("clock_look", 0);
    public static final String CLOCK_COLOR = key("clock_color", 0xFFFFFFFF);
    /** 0 centre, 1 start, 2 end. */
    public static final String CLOCK_ALIGN = key("clock_align", 0);
    /** 0 as the phone, 1 twelve hours, 2 twenty-four. */
    public static final String CLOCK_HOURS = key("clock_hours", 0);
    public static final String CLOCK_SECONDS = key("clock_seconds", 0);
    /** 0 hidden, 1 "Wed, 23 Dec", 2 "Wednesday, 23 December", 3 numbers only. */
    public static final String DATE = key("date", 1);
    public static final String BATTERY = key("battery", 0);
    /** A line of one's own under the clock ({@link #text}). */
    public static final String MESSAGE = "message";

    // -------------------------------------------------------------- wallpaper
    /** 0 the song's moving picture (its cover where it has none), 1 the still cover, 2 the blurred cover,
     * 3 the song's colours, 4 black, 5 a photo of one's own ({@link #text} of {@link #PHOTO}: a file path). */
    public static final String WALLPAPER = key("wallpaper", 0);
    public static final String PHOTO = "photo";
    /** How far up the blur at the foot of the picture reaches, 0 (none) to 100. */
    public static final String BLUR = key("blur", 50);
    /** How far down the blur at the top of the picture reaches, 0 (none) to 100. */
    public static final String BLUR_TOP = key("blur_top", 0);
    /** How dark the picture is made, 0 to 80 percent. */
    public static final String DIM = key("dim", 10);
    /** A still cover slowly drifts and zooms. */
    public static final String DRIFT = key("drift", 1);

    // ------------------------------------------------------------ player card
    /** 0 glass, 1 clear (only its edge), 2 dark, 3 no card at all. */
    public static final String CARD = key("card", 0);
    /** Corner radius in dp, 0 to 44. */
    public static final String CARD_CORNER = key("card_corner", 30);
    /** The small cover beside the names. */
    public static final String CARD_COVER = key("card_cover", 0);
    /** 0 centre, 1 start. */
    public static final String CARD_ALIGN = key("card_align", 0);
    /** 0 slim, 1 thick, 2 in the song's colour, 3 hidden. */
    public static final String PROGRESS = key("progress", 0);
    /** The light behind the bar's head: 0 none, 1 the song's colour, 2 MeeTune's (MeeTuneSeekTail). */
    public static final String GLOW = key("glow", 1);
    public static final String TIMES = key("times", 1);
    /** The favourite button: 0 star, 1 heart, 2 hidden. */
    public static final String FAVOURITE = key("favourite", 1);
    public static final String SKIP = key("skip", 1);
    public static final String LYRICS_BUTTON = key("lyrics_button", 1);

    // -------------------------------------------------------------- shortcuts
    /** What the round button at the foot does, one of ACT_*. */
    public static final String LEFT = key("left", 1);
    public static final String RIGHT = key("right", 2);
    /** Its icon: 0 the action's own, else one of MeeTuneLockFace.ICONS. */
    public static final String LEFT_ICON = key("left_icon", 0);
    public static final String RIGHT_ICON = key("right_icon", 0);
    public static final int ACT_NONE = 0, ACT_TORCH = 1, ACT_MOTION = 2, ACT_LYRICS = 3, ACT_CAMERA = 4, ACT_SLEEP = 5,
            ACT_REPEAT = 6;

    // ----------------------------------------------------------------- lyrics
    /** The screen opens on the lyrics. */
    public static final String LYRICS_FIRST = key("lyrics_first", 0);
    /** Text size in sp, 20 to 44. */
    public static final String LYRICS_SIZE = key("lyrics_size", 32);
    /** 0 start, 1 centre, 2 end. */
    public static final String LYRICS_ALIGN = key("lyrics_align", 0);
    /** Words fill as they are sung (else the whole line lights). */
    public static final String LYRICS_WORDS = key("lyrics_words", 1);
    /** The lines around the sung one blur (Android 12 and up). */
    public static final String LYRICS_BLUR = key("lyrics_blur", 1);

    // -------------------------------------------------------------- behaviour
    /** The screen stays lit while the lock screen shows and the song plays. */
    public static final String AWAKE = key("awake", 1);
    /** It opens by itself when the screen turns off while a song plays in the open player. */
    public static final String AUTO = key("auto", 0);
    /** It shows over the phone's own lock screen when the phone wakes. */
    public static final String OVER_PHONE = key("over_phone", 1);
    /** Home and Recents are held too, with Android's app pinning. */
    public static final String PIN_APP = key("pin_app", 0);
    /** The phone's status bar is hidden. */
    public static final String HIDE_BAR = key("hide_bar", 0);
    /** A sideways swipe on the card changes the song. */
    public static final String SWIPE_SKIP = key("swipe_skip", 1);

    private MeeTuneLock() {
    }

    private static String key(String name, int byDefault) {
        DEFAULTS.put(name, byDefault);
        return name;
    }

    static SharedPreferences prefs(@NonNull Context context) {
        return context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static int get(@NonNull Context context, @NonNull String key) {
        Integer byDefault = DEFAULTS.get(key);
        return prefs(context).getInt(key, byDefault != null ? byDefault : 0);
    }

    public static boolean on(@NonNull Context context, @NonNull String key) {
        return get(context, key) != 0;
    }

    public static void set(@NonNull Context context, @NonNull String key, int value) {
        prefs(context).edit().putInt(key, value).apply();
    }

    @NonNull
    public static String text(@NonNull Context context, @NonNull String key) {
        String text = prefs(context).getString(key, "");
        return text != null ? text : "";
    }

    public static void setText(@NonNull Context context, @NonNull String key, @Nullable String value) {
        prefs(context).edit().putString(key, value).apply();
    }

    /** Every look back to how it came (the passcode, kept apart, stays). */
    static void reset(@NonNull Context context) {
        prefs(context).edit().clear().apply();
    }

    /** A song's words for {@link MeeTuneLockLyrics}. */
    public static final class Words {
        public final CharSequence[] lines;
        /** Each line's start in ms, null when they are not timed. */
        @Nullable public final long[] times;
        /** Per line its words as {start ms, end ms, first letter, letter after the last}; null, or a null line, without. */
        @Nullable public final long[][][] words;

        public Words(@NonNull CharSequence[] lines, @Nullable long[] times, @Nullable long[][][] words) {
            this.lines = lines;
            this.times = times;
            this.words = words;
        }
    }
}
