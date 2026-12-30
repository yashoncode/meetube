package com.newtube.mobile.ui.common;

import android.content.Context;

/**
 * MEETUBE(home bar): Settings > Customization can hide Home's Cast button (top bar) and its topic
 * chips. Both on by default.
 */
public final class HomeBar {
    private static final String PREFS = "meetube_app";
    private static final String KEY_CAST = "home_cast_button";
    private static final String KEY_CHIPS = "home_chips";
    private static final String KEY_BELL = "home_bell_button";
    private static final String KEY_SUBS_STRIP = "subs_channel_strip";
    private static final String KEY_SUBS_POSTS = "subs_community_posts";
    private static final String KEY_HOME_POSTS = "home_community_posts";

    private HomeBar() {
    }

    public static boolean castShown(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_CAST, true);
    }

    public static void setCastShown(Context context, boolean shown) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_CAST, shown).apply();
    }

    /** Issue #326: a bell in the top bar that opens Notifications. On by default. */
    public static boolean bellShown(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_BELL, true);
    }

    public static void setBellShown(Context context, boolean shown) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_BELL, shown).apply();
    }

    public static boolean chipsShown(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_CHIPS, true);
    }

    public static void setChipsShown(Context context, boolean shown) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_CHIPS, shown).apply();
    }

    /** Issue #708: the channel pictures on top of Subscriptions. On by default. */
    public static boolean subsStripShown(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SUBS_STRIP, true);
    }

    public static void setSubsStripShown(Context context, boolean shown) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_SUBS_STRIP, shown).apply();
    }

    /** Issue #662: community posts between the videos of Subscriptions. Off by default. */
    public static boolean subsPostsShown(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SUBS_POSTS, false);
    }

    /** Issue #735: the same posts between Home's videos. Off by default: one request per subscribed channel. */
    public static boolean homePostsShown(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_HOME_POSTS, false);
    }

    public static void setHomePostsShown(Context context, boolean shown) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_HOME_POSTS, shown).apply();
    }

    public static void setSubsPostsShown(Context context, boolean shown) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_SUBS_POSTS, shown).apply();
    }
}
