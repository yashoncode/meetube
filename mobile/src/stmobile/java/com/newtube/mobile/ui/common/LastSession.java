package com.newtube.mobile.ui.common;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

/**
 * Saves and restores the last UI session (MeeTube section/tab, Watch Later / Liked Videos playlist,
 * Search, Notifications, MeeTune tab/playlist/Liked Music, or last played YouTube video paused at
 * its timestamp) when enabled in Settings > General. Excludes Settings and dialogs.
 */
public final class LastSession {
    public static final String MODE_MEETUBE = "meetube";
    public static final String MODE_MEETUNE = "meetune";
    public static final String MODE_NOTIFICATIONS = "notifications";
    public static final String MODE_PLAYLIST = "playlist";
    public static final String MODE_SEARCH = "search";
    public static final String MODE_VIDEO = "video";

    private static final String PREFS = "last_session";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_MODE = "mode";
    private static final String KEY_MODE_MEETUNE = "mode_meetune";
    private static final String KEY_MEETUBE_TAB = "meetube_tab";
    private static final String KEY_MEETUBE_SECTION = "meetube_section";
    private static final String KEY_PLAYLIST_ID = "playlist_id";
    private static final String KEY_PLAYLIST_TITLE = "playlist_title";
    private static final String KEY_SEARCH_QUERY = "search_query";
    private static final String KEY_MEETUNE_TAB = "meetune_tab";
    private static final String KEY_MEETUNE_BROWSE_ID = "meetune_browse_id";
    private static final String KEY_MEETUNE_PAGE_TITLE = "meetune_page_title";
    private static final String KEY_MEETUNE_PAGE_PARAMS = "meetune_page_params";
    private static final String KEY_MEETUNE_SEARCH_QUERY = "meetune_search_query";
    private static final String KEY_VIDEO_ID = "video_id";
    private static final String KEY_VIDEO_TITLE = "video_title";
    private static final String KEY_VIDEO_AUTHOR = "video_author";
    private static final String KEY_VIDEO_POS_MS = "video_pos_ms";
    private static final String KEY_LAST_MEDIA = "last_media";
    public static final String MEDIA_NONE = "";
    public static final String MEDIA_VIDEO = "video";
    public static final String MEDIA_SONG = "song";

    private static boolean sColdStartAllowed;
    private static boolean sColdStartHandled;
    private static boolean sRestoreMeeTunePending;
    private static boolean sExternalMeeTubeTabPending;
    private static long sRestoreVideoPausedPosMs = -1L;
    @Nullable
    private static volatile String sDismissedVideoId;

    private LastSession() {
    }

    /** MEETUBE(profiles): opened from its icon in a new process, and nothing was restored yet. */
    public static boolean isColdLauncherStart() {
        return sColdStartAllowed && !sColdStartHandled;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, false);
    }

    /** Incognito leaves the last session as it was. */
    private static boolean saves(Context context) {
        return isEnabled(context) && !com.liskovsoft.youtubeapi.app.Incognito.sOn;
    }

    public static void setEnabled(Context context, boolean enabled) {
        // Nothing is kept while it is off, and switching it off forgets what was.
        prefs(context).edit().clear().putBoolean(KEY_ENABLED, enabled).apply();
    }

    public static String mode(Context context) {
        SharedPreferences p = prefs(context);
        String saved = p.getString(KEY_MODE, null);
        if (saved != null) {
            return saved;
        }
        return p.getBoolean(KEY_MODE_MEETUNE, false) ? MODE_MEETUNE : MODE_MEETUBE;
    }

    public static boolean isMeeTune(Context context) {
        return MODE_MEETUNE.equals(mode(context));
    }

    public static void saveMode(Context context, boolean meeTune) {
        saveMode(context, meeTune ? MODE_MEETUNE : MODE_MEETUBE);
    }

    public static void saveMode(Context context, String mode) {
        if (!saves(context)) return;
        prefs(context).edit()
                .putString(KEY_MODE, mode)
                .putBoolean(KEY_MODE_MEETUNE, MODE_MEETUNE.equals(mode))
                .apply();
    }

    public static int meeTubeTab(Context context) {
        return prefs(context).getInt(KEY_MEETUBE_TAB, -1);
    }

    public static void saveMeeTubeTab(Context context, int navItemId) {
        saveMeeTubeTab(context, navItemId, false);
    }

    public static void saveMeeTubeTab(Context context, int navItemId, boolean clearSection) {
        if (!saves(context)) return;
        SharedPreferences.Editor editor = prefs(context).edit()
                .putString(KEY_MODE, MODE_MEETUBE)
                .putBoolean(KEY_MODE_MEETUNE, false)
                .putInt(KEY_MEETUBE_TAB, navItemId);
        if (clearSection) {
            editor.remove(KEY_MEETUBE_SECTION);
        }
        editor.apply();
    }

    public static int meeTubeSection(Context context) {
        return prefs(context).getInt(KEY_MEETUBE_SECTION, -1);
    }

    public static void saveMeeTubeSection(Context context, int sectionId) {
        if (!saves(context)) return;
        prefs(context).edit()
                .putString(KEY_MODE, MODE_MEETUBE)
                .putBoolean(KEY_MODE_MEETUNE, false)
                .putInt(KEY_MEETUBE_SECTION, sectionId)
                .apply();
    }

    public static void savePlaylist(Context context, String playlistId, @Nullable String title) {
        if (!saves(context)) return;
        prefs(context).edit()
                .putString(KEY_MODE, MODE_PLAYLIST)
                .putBoolean(KEY_MODE_MEETUNE, false)
                .putString(KEY_PLAYLIST_ID, playlistId)
                .putString(KEY_PLAYLIST_TITLE, title != null ? title : "")
                .apply();
    }

    @Nullable
    public static String playlistId(Context context) {
        return prefs(context).getString(KEY_PLAYLIST_ID, null);
    }

    @Nullable
    public static String playlistTitle(Context context) {
        return prefs(context).getString(KEY_PLAYLIST_TITLE, null);
    }

    public static void saveSearch(Context context, @Nullable String query) {
        if (!saves(context)) return;
        prefs(context).edit()
                .putString(KEY_MODE, MODE_SEARCH)
                .putBoolean(KEY_MODE_MEETUNE, false)
                .putString(KEY_SEARCH_QUERY, query != null ? query : "")
                .apply();
    }

    @Nullable
    public static String searchQuery(Context context) {
        return prefs(context).getString(KEY_SEARCH_QUERY, "");
    }

    public static void onVideoOpened(Context context, String videoId, @Nullable String title,
            @Nullable String author) {
        if (!saves(context)) return;
        sDismissedVideoId = null;
        SharedPreferences p = prefs(context);
        long existingPos = videoId.equals(p.getString(KEY_VIDEO_ID, null))
                ? p.getLong(KEY_VIDEO_POS_MS, 0L) : 0L;
        p.edit()
                .putString(KEY_VIDEO_ID, videoId)
                .putString(KEY_VIDEO_TITLE, title != null ? title : "")
                .putString(KEY_VIDEO_AUTHOR, author != null ? author : "")
                .putLong(KEY_VIDEO_POS_MS, Math.max(0L, existingPos))
                .putString(KEY_LAST_MEDIA, MEDIA_VIDEO)
                .putString(KEY_MODE, MODE_VIDEO)
                .putBoolean(KEY_MODE_MEETUNE, false)
                .apply();
    }

    public static void saveVideo(Context context, String videoId, @Nullable String title,
            @Nullable String author, long positionMs, boolean setAsMode) {
        if (!saves(context)) return;
        if (videoId.equals(sDismissedVideoId)) {
            return; // Ignore trailing onPause / onTaskRemoved after explicit X / swipe-away.
        }
        SharedPreferences p = prefs(context);
        long existingPos = videoId.equals(p.getString(KEY_VIDEO_ID, null))
                ? p.getLong(KEY_VIDEO_POS_MS, 0L) : 0L;
        long keepPos = positionMs > 0L ? positionMs : existingPos;
        SharedPreferences.Editor editor = p.edit()
                .putString(KEY_VIDEO_ID, videoId)
                .putString(KEY_VIDEO_TITLE, title != null ? title : "")
                .putString(KEY_VIDEO_AUTHOR, author != null ? author : "")
                .putLong(KEY_VIDEO_POS_MS, Math.max(0L, keepPos))
                .putString(KEY_LAST_MEDIA, MEDIA_VIDEO);
        if (setAsMode) {
            editor.putString(KEY_MODE, MODE_VIDEO)
                    .putBoolean(KEY_MODE_MEETUNE, false);
        }
        editor.apply();
    }

    public static void markLastMediaSong(Context context) {
        if (!saves(context)) return;
        prefs(context).edit()
                .putString(KEY_LAST_MEDIA, MEDIA_SONG)
                .apply();
    }

    public static String lastMedia(Context context) {
        return prefs(context).getString(KEY_LAST_MEDIA, MEDIA_NONE);
    }

    public static void clearVideo(Context context) {
        SharedPreferences p = prefs(context);
        sDismissedVideoId = p.getString(KEY_VIDEO_ID, null);
        p.edit()
                .remove(KEY_VIDEO_ID)
                .remove(KEY_VIDEO_TITLE)
                .remove(KEY_VIDEO_AUTHOR)
                .remove(KEY_VIDEO_POS_MS)
                .putString(KEY_LAST_MEDIA, MEDIA_NONE)
                .putString(KEY_MODE, MODE_MEETUBE)
                .putBoolean(KEY_MODE_MEETUNE, false)
                .apply();
    }

    @Nullable
    public static String videoId(Context context) {
        return prefs(context).getString(KEY_VIDEO_ID, null);
    }

    @Nullable
    public static String videoTitle(Context context) {
        return prefs(context).getString(KEY_VIDEO_TITLE, null);
    }

    @Nullable
    public static String videoAuthor(Context context) {
        return prefs(context).getString(KEY_VIDEO_AUTHOR, null);
    }

    public static long videoPositionMs(Context context) {
        return prefs(context).getLong(KEY_VIDEO_POS_MS, 0L);
    }

    public static void armRestoreVideoPaused(long positionMs) {
        sRestoreVideoPausedPosMs = Math.max(0L, positionMs);
    }

    /** Returns the saved position (>= 0) once if restoring a paused video, else -1. */
    public static long consumeRestoreVideoPaused() {
        long pos = sRestoreVideoPausedPosMs;
        sRestoreVideoPausedPosMs = -1L;
        return pos;
    }

    public static int meeTuneTab(Context context) {
        return prefs(context).getInt(KEY_MEETUNE_TAB, 0);
    }

    @Nullable
    public static String meeTuneBrowseId(Context context) {
        return prefs(context).getString(KEY_MEETUNE_BROWSE_ID, null);
    }

    @Nullable
    public static String meeTunePageTitle(Context context) {
        return prefs(context).getString(KEY_MEETUNE_PAGE_TITLE, null);
    }

    @Nullable
    public static String meeTunePageParams(Context context) {
        return prefs(context).getString(KEY_MEETUNE_PAGE_PARAMS, null);
    }

    @Nullable
    public static String meeTuneSearchQuery(Context context) {
        return prefs(context).getString(KEY_MEETUNE_SEARCH_QUERY, "");
    }

    public static void saveMeeTuneSearchQuery(Context context, @Nullable String query) {
        if (!saves(context)) return;
        prefs(context).edit()
                .putString(KEY_MEETUNE_SEARCH_QUERY, query != null ? query : "")
                .apply();
    }

    public static void saveMeeTuneState(Context context, int tab, @Nullable String browseId, @Nullable String title) {
        saveMeeTuneState(context, tab, browseId, title, null);
    }

    public static void saveMeeTuneState(Context context, int tab, @Nullable String browseId,
            @Nullable String title, @Nullable String params) {
        if (!saves(context)) return;
        SharedPreferences.Editor editor = prefs(context).edit()
                .putString(KEY_MODE, MODE_MEETUNE)
                .putBoolean(KEY_MODE_MEETUNE, true)
                .putInt(KEY_MEETUNE_TAB, tab);
        if (browseId != null && !browseId.isEmpty()) {
            editor.putString(KEY_MEETUNE_BROWSE_ID, browseId)
                    .putString(KEY_MEETUNE_PAGE_TITLE, title != null ? title : "");
            if (params != null && !params.isEmpty()) {
                editor.putString(KEY_MEETUNE_PAGE_PARAMS, params);
            } else {
                editor.remove(KEY_MEETUNE_PAGE_PARAMS);
            }
        } else {
            editor.remove(KEY_MEETUNE_BROWSE_ID)
                    .remove(KEY_MEETUNE_PAGE_TITLE)
                    .remove(KEY_MEETUNE_PAGE_PARAMS);
        }
        editor.apply();
    }

    /** Called by SplashActivity only when the process was opened from the launcher icon. */
    public static void allowColdStartRestore() {
        if (!sColdStartHandled) {
            sColdStartAllowed = true;
        }
    }

    /** Returns true if this is a fresh launcher cold start while session restore is turned off. */
    public static boolean shouldResetPresenterOnStart(Context context) {
        return !sColdStartHandled && sColdStartAllowed && !isEnabled(context);
    }

    /** Returns true once per process cold start if session restore should run now. */
    public static boolean claimColdStartRestore(Context context) {
        if (sColdStartHandled || !sColdStartAllowed) {
            return false;
        }
        sColdStartAllowed = false;
        sColdStartHandled = true;
        if (!isEnabled(context)) {
            return false;
        }
        if (isMeeTune(context)) {
            sRestoreMeeTunePending = true;
        }
        return true;
    }

    /** Called when an external link/share opens playback first: Back restores MeeTube tab, never MeeTune. */
    public static void markExternalLaunch() {
        if (!sColdStartHandled) {
            sColdStartAllowed = false;
            sColdStartHandled = true;
            sRestoreMeeTunePending = false;
            sExternalMeeTubeTabPending = true;
        }
    }

    /** Returns true once when returning from an external link to restore the last MeeTube tab/section only. */
    public static boolean claimExternalMeeTubeTabRestore(Context context) {
        if (!sExternalMeeTubeTabPending) {
            return false;
        }
        sExternalMeeTubeTabPending = false;
        return isEnabled(context);
    }

    /** Marks cold-start restore handled so later Activity creation never redirects unexpectedly. */
    public static void markColdStartHandled() {
        sColdStartAllowed = false;
        sColdStartHandled = true;
        sRestoreMeeTunePending = false;
        sExternalMeeTubeTabPending = false;
    }

    /** Called when the task is swiped away from Recents so the next open restores cleanly. */
    public static void markTaskRemoved() {
        sColdStartHandled = false;
        sColdStartAllowed = true;
        sRestoreMeeTunePending = false;
        sExternalMeeTubeTabPending = false;
    }

    /** Returns true once when MeeTuneActivity opens as part of cold-start session restore. */
    public static boolean consumeMeeTuneRestore() {
        if (!sRestoreMeeTunePending) {
            return false;
        }
        sRestoreMeeTunePending = false;
        return true;
    }
}
