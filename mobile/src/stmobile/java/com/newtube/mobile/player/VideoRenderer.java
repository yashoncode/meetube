package com.newtube.mobile.player;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import com.liskovsoft.smartyoutubetv2.common.misc.NetPath;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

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
    private static final String KEY_EXITS_SEEN = "surface_crash_exits_seen";

    private VideoRenderer() {
    }

    public static int get(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, AUTO);
    }

    public static void set(Context context, int renderer) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, renderer).apply();
    }

    /**
     * Some phones' Android crashes while it moves a SurfaceView (OPPO CPH2293 on Android 13, four times in a day:
     * SIGSEGV in hwuiTask, in the system's own code). The app can't stop that, so a phone it happened to goes to the
     * texture. It shows as the pick in Settings, and picking another there holds until it crashes again. Reads the
     * crash records: call it off the main thread.
     */
    public static void leaveCrashingSurface(Context context) {
        if (Build.VERSION.SDK_INT < 31) return; // no native traces before
        try {
            SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            long seen = prefs.getLong(KEY_EXITS_SEEN, 0);
            long newest = seen;
            boolean crashed = false;
            for (ApplicationExitInfo exit : context.getSystemService(ActivityManager.class)
                    .getHistoricalProcessExitReasons(null, 0, 0)) {
                if (exit.getTimestamp() <= seen) continue;
                newest = Math.max(newest, exit.getTimestamp());
                if (crashed || exit.getReason() != ApplicationExitInfo.REASON_CRASH_NATIVE) continue;
                try (InputStream trace = exit.getTraceInputStream()) {
                    crashed = trace != null && isSurfaceCrash(trace);
                }
            }
            if (newest == seen) return;
            SharedPreferences.Editor editor = prefs.edit().putLong(KEY_EXITS_SEEN, newest);
            if (crashed) {
                editor.putInt(KEY, TEXTURE);
                NetPath.log("renderer -> texture: the system crashed moving the SurfaceView");
            }
            editor.apply();
        } catch (IOException | RuntimeException e) {
            NetPath.log("renderer crash check failed: " + e);
        }
    }

    /** A tombstone (a protobuf, its function names plain text) of a crash while the system moved a SurfaceView. */
    static boolean isSurfaceCrash(InputStream trace) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[16 * 1024];
        for (int n; (n = trace.read(buffer)) > 0; ) bytes.write(buffer, 0, n);
        String text = new String(bytes.toByteArray(), StandardCharsets.ISO_8859_1);
        return text.contains("SurfaceViewPositionUpdateListener.positionChanged")
                && text.contains("registerSurfaceControlForCallback");
    }
}
