package com.newtube.mobile.ui.playback;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

/** Keeps the user's Gemini key out of the preferences file that Android backs up by default. */
public final class GeminiKeyStorage {
    private static final String PREFS = "gemini_credentials";
    private static final String KEY = "gemini_api_key";

    private GeminiKeyStorage() {
    }

    public static String get(Context context) {
        Context app = context.getApplicationContext();
        migrateLegacyKey(app);
        return app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "");
    }

    public static void set(Context context, String key) {
        Context app = context.getApplicationContext();
        migrateLegacyKey(app);
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, key.trim()).apply();
    }

    /** Move the old key out of default preferences before Android's next backup can include it. */
    public static void migrateLegacyKey(Context context) {
        Context app = context.getApplicationContext();
        SharedPreferences legacy = PreferenceManager.getDefaultSharedPreferences(app);
        if (!legacy.contains(KEY)) {
            return;
        }

        SharedPreferences credentials = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String oldKey = legacy.getString(KEY, "");
        if (!credentials.contains(KEY) && !oldKey.isEmpty()
                && !credentials.edit().putString(KEY, oldKey).commit()) {
            android.util.Log.e("AskSheet", "could not migrate the Gemini key to its private preferences");
            return;
        }
        if (!legacy.edit().remove(KEY).commit()) {
            android.util.Log.e("AskSheet", "could not remove the legacy Gemini key from default preferences");
        }
    }
}
