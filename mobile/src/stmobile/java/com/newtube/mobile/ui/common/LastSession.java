package com.newtube.mobile.ui.common;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

/**
 * Saves and restores the last UI session (MeeTube vs MeeTune, active tab, and last pushed
 * MeeTune playlist / Liked Music page) when enabled in Settings > General.
 */
public final class LastSession {
    private static final String PREFS = "last_session";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_MODE_MEETUNE = "mode_meetune";
    private static final String KEY_MEETUBE_TAB = "meetube_tab";
    private static final String KEY_MEETUNE_TAB = "meetune_tab";
    private static final String KEY_MEETUNE_BROWSE_ID = "meetune_browse_id";
    private static final String KEY_MEETUNE_PAGE_TITLE = "meetune_page_title";

    private static boolean sColdStartAllowed;
    private static boolean sColdStartHandled;
    private static boolean sRestoreMeeTunePending;

    private LastSession() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    public static boolean isMeeTune(Context context) {
        return prefs(context).getBoolean(KEY_MODE_MEETUNE, false);
    }

    public static void saveMode(Context context, boolean meeTune) {
        prefs(context).edit().putBoolean(KEY_MODE_MEETUNE, meeTune).apply();
    }

    public static int meeTubeTab(Context context) {
        return prefs(context).getInt(KEY_MEETUBE_TAB, -1);
    }

    public static void saveMeeTubeTab(Context context, int navItemId) {
        prefs(context).edit()
                .putBoolean(KEY_MODE_MEETUNE, false)
                .putInt(KEY_MEETUBE_TAB, navItemId)
                .apply();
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

    public static void saveMeeTuneState(Context context, int tab, @Nullable String browseId, @Nullable String title) {
        SharedPreferences.Editor editor = prefs(context).edit()
                .putBoolean(KEY_MODE_MEETUNE, true)
                .putInt(KEY_MEETUNE_TAB, tab);
        if (browseId != null && !browseId.isEmpty()) {
            editor.putString(KEY_MEETUNE_BROWSE_ID, browseId)
                    .putString(KEY_MEETUNE_PAGE_TITLE, title != null ? title : "");
        } else {
            editor.remove(KEY_MEETUNE_BROWSE_ID)
                    .remove(KEY_MEETUNE_PAGE_TITLE);
        }
        editor.apply();
    }

    /** Called by SplashActivity only when the process was opened from the launcher icon. */
    public static void allowColdStartRestore() {
        if (!sColdStartHandled) {
            sColdStartAllowed = true;
        }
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

    /** Marks cold-start restore handled so later Activity creation never redirects unexpectedly. */
    public static void markColdStartHandled() {
        sColdStartAllowed = false;
        sColdStartHandled = true;
        sRestoreMeeTunePending = false;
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
