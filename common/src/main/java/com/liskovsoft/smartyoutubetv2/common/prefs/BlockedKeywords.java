package com.liskovsoft.smartyoutubetv2.common.prefs;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/** Hides videos whose title contains one of the user's words (comma separated). */
public final class BlockedKeywords {
    private static final String PREFS = "blocked_keywords";
    private static final String KEY = "words";

    private BlockedKeywords() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String get(Context context) {
        return prefs(context).getString(KEY, "");
    }

    public static void set(Context context, String words) {
        prefs(context).edit().putString(KEY, words.trim()).apply();
    }

    public static boolean matches(Context context, CharSequence title) {
        return matches(get(context), title);
    }

    static boolean matches(String words, CharSequence title) {
        if (title == null || words == null || words.isEmpty()) {
            return false;
        }
        String haystack = title.toString().toLowerCase(Locale.ROOT);
        for (String word : words.split("[,\u060C\n]")) {
            String needle = word.trim().toLowerCase(Locale.ROOT);
            if (!needle.isEmpty() && !needle.equals("-") && haystack.contains(needle)) {
                return true;
            }
        }
        return false;
    }
}
