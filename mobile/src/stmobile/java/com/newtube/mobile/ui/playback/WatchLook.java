package com.newtube.mobile.ui.playback;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * MEETUBE(watch-look): Settings > Customization - the watch page compact (default) or classic, and
 * which player buttons show (PlayerButton reads them).
 */
public final class WatchLook {
    private static final String PREFS = "meetube_ui";
    private static final String KEY_CLASSIC = "watch_classic";
    private static final String KEY_HIDDEN = "player_button_hidden_";

    private WatchLook() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isClassic(Context context) {
        return prefs(context).getBoolean(KEY_CLASSIC, false);
    }

    public static void setClassic(Context context, boolean classic) {
        prefs(context).edit().putBoolean(KEY_CLASSIC, classic).apply();
    }

    /** {@code button} is the layout id's name ("mobile_player_cast"). */
    public static boolean isShown(Context context, String button) {
        return !prefs(context).getBoolean(KEY_HIDDEN + button, false);
    }

    public static void setShown(Context context, String button, boolean shown) {
        prefs(context).edit().putBoolean(KEY_HIDDEN + button, !shown).apply();
    }

    // The watch page's button row in the order picked in Settings > Player buttons (#393).
    private static final String KEY_ORDER = "watch_button_order";
    /** Layout id names, in the layouts' own order; Like stands for its Like / Dislike pill. */
    public static final String[] WATCH_BUTTONS = {"mobile_watch_like", "mobile_watch_save", "mobile_watch_share",
            "mobile_watch_ask", "mobile_watch_music", "mobile_watch_download"};

    public static java.util.List<String> watchOrder(Context context) {
        java.util.List<String> order = new java.util.ArrayList<>();
        java.util.List<String> known = java.util.Arrays.asList(WATCH_BUTTONS);
        for (String b : prefs(context).getString(KEY_ORDER, "").split(",")) {
            if (known.contains(b) && !order.contains(b)) order.add(b);
        }
        for (String b : WATCH_BUTTONS) {
            if (!order.contains(b)) order.add(b); // a button added in a later version goes last
        }
        return order;
    }

    public static void setWatchOrder(Context context, java.util.List<String> order) {
        prefs(context).edit().putString(KEY_ORDER, android.text.TextUtils.join(",", order)).apply();
    }

    /** Moves the row's buttons into the saved order; the first keeps the row's lead-in margin. */
    static void arrangeWatchButtons(android.app.Activity activity) {
        android.view.View save = activity.findViewById(com.liskovsoft.smartyoutubetv2.tv.R.id.mobile_watch_save);
        if (save == null || !(save.getParent() instanceof android.view.ViewGroup)) return;
        android.view.ViewGroup row = (android.view.ViewGroup) save.getParent();
        java.util.List<android.view.View> chips = new java.util.ArrayList<>();
        for (String name : watchOrder(activity)) {
            android.view.View v = activity.findViewById(activity.getResources().getIdentifier(name, "id", activity.getPackageName()));
            while (v != null && v.getParent() != row) {
                v = v.getParent() instanceof android.view.View ? (android.view.View) v.getParent() : null;
            }
            if (v != null && !chips.contains(v)) chips.add(v);
        }
        if (chips.size() < 2) return;
        int first = margin(row.getChildAt(0)), rest = margin(row.getChildAt(1));
        for (android.view.View chip : chips) {
            row.removeView(chip);
            row.addView(chip);
        }
        for (int i = 0; i < row.getChildCount(); i++) {
            android.view.View chip = row.getChildAt(i);
            if (chip.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams) {
                ((android.view.ViewGroup.MarginLayoutParams) chip.getLayoutParams()).setMarginStart(i == 0 ? first : rest);
            }
        }
    }

    private static int margin(android.view.View v) {
        return v.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams
                ? ((android.view.ViewGroup.MarginLayoutParams) v.getLayoutParams()).getMarginStart() : 0;
    }
}
