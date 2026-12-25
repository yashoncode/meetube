package com.newtube.mobile.player;

import android.content.Context;

/**
 * MEETUBE(issue #740): Settings > Player > Video quality > Video renderer. Automatic draws on the
 * texture and moves HDR and high frame rates to the SurfaceView; a pick holds for every video.
 * Shorts, the mini player and a swipe down always use the texture (a SurfaceView can't be morphed
 * or drawn over by the glass).
 */
public final class VideoRenderer {
    public static final int AUTO = 0;
    public static final int TEXTURE = 1;
    public static final int SURFACE = 2;

    private static final String PREFS = "meetube_player";
    private static final String KEY = "video_renderer";

    private VideoRenderer() {
    }

    public static int get(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, AUTO);
    }

    public static void set(Context context, int renderer) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, renderer).apply();
    }
}
