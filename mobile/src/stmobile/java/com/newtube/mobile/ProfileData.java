package com.newtube.mobile;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.liskovsoft.sharedutils.helpers.FileHelpers;

import java.io.File;

/**
 * MEETUBE(profiles): what an added profile keeps on the phone, all of it under names that start with its scope
 * ({@link Profiles#file}). Runs before any engine class exists, so it works on the files alone.
 */
final class ProfileData {
    /** Folders under files/ whose entries belong to a profile by name (SharedPreferencesBase's, see getPrefsDir). */
    private static final String[] DIRS = {"", "app_prefs", "yt_service_prefs", "global_prefs"};
    /** Shared preferences files in which single keys carry the scope. */
    private static final String[] MIXED = {"youtube_web_signin", "com.liskovsoft.sharedutils.prefs.GlobalPreferences"};

    private ProfileData() {
    }

    /** Deletes everything kept under {@code scope}; the main profile's (an empty one) can't be. */
    static void wipe(@NonNull Context context, @NonNull String scope) {
        if (scope.isEmpty()) {
            return;
        }
        for (String dir : DIRS) {
            File[] files = new File(context.getFilesDir(), dir).listFiles((parent, name) -> name.startsWith(scope));
            for (File file : files != null ? files : new File[0]) {
                FileHelpers.delete(file);
            }
        }
        String[] names = new File(context.getApplicationInfo().dataDir, "shared_prefs").list();
        for (String name : names != null ? names : new String[0]) {
            if (name.startsWith(scope) && name.endsWith(".xml")) {
                context.deleteSharedPreferences(name.substring(0, name.length() - ".xml".length()));
            }
        }
        for (String name : MIXED) {
            dropKeys(context, name, scope);
        }
    }

    private static void dropKeys(Context context, String name, String scope) {
        SharedPreferences prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = null;
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith(scope)) {
                editor = editor != null ? editor : prefs.edit();
                editor.remove(key);
            }
        }
        if (editor != null) {
            editor.apply();
        }
    }
}
