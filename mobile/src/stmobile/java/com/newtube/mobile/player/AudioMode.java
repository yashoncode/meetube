package com.newtube.mobile.player;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.media3.common.audio.AudioProcessor;

/** The player graph is built at startup. Keep it consistent until the settings restart. */
public final class AudioMode {
    public static final int CUSTOM = 0;
    public static final int PURE = 1;
    public static final int VOICE = 2;
    public static final int STUDIO = 3;
    private static int active = -1;

    private AudioMode() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("meetube_audio", Context.MODE_PRIVATE);
    }

    public static int selected(Context context) {
        int mode = prefs(context).getInt("listening_mode", CUSTOM);
        return mode >= CUSTOM && mode <= STUDIO ? mode : CUSTOM;
    }

    public static synchronized int current(Context context) {
        if (active < 0) active = selected(context);
        return active;
    }

    static AudioProcessor[] processors(Context context, int mode) {
        switch (mode) {
            case PURE:
                return new AudioProcessor[0];
            case VOICE:
                return new AudioProcessor[]{new ListeningProcessor(true)};
            case STUDIO:
                return new AudioProcessor[]{HeadphoneEq.processor(context), new ListeningProcessor(false)};
            default:
                throw new IllegalArgumentException("Custom has its own processor chain");
        }
    }

    public static void select(Context context, int mode) {
        current(context);
        prefs(context).edit().putInt("listening_mode", mode).apply();
    }
}
