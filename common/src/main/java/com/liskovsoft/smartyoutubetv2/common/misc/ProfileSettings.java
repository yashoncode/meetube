package com.liskovsoft.smartyoutubetv2.common.misc;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;

import com.liskovsoft.youtubeapi.app.ProfileScope;

import java.util.Arrays;
import java.util.List;

/**
 * MEETUBE(profiles): each added profile has settings of its own, from the defaults on. The app's contexts
 * (application, activities, services) pass every settings file name through {@link #file}, so no screen has to
 * know about profiles. The main profile's files keep the names they always had.
 */
public final class ProfileSettings {
    /** The phone's, whoever is watching: the profiles themselves, the launcher icon, updates and the connection. */
    private static final List<String> SHARED = Arrays.asList("meetube_profiles", "meetube_app_icon",
            "meetube_channel_avatars", "newtube_app_updates", "newtube_network", "newtube_player_routes", "newtube_session");
    /** Settings files whose names don't start as ours do. Any other name is a library's or an account's: left alone. */
    private static final List<String> OWN = Arrays.asList("last_session", "launch_splash", "mini_pip", "discord",
            "phone_only_prefs", "party", "notify_history", "new_uploads");

    private ProfileSettings() {
    }

    /** The name the profile in use keeps the settings file {@code name} under. */
    public static String file(String name) {
        if (ProfileScope.isMain() || name == null || SHARED.contains(name)) {
            return name;
        }
        boolean own = name.startsWith("meetube_") || name.startsWith("newtube_") || name.startsWith("meetune")
                || name.endsWith("_preferences") || OWN.contains(name);
        return own ? ProfileScope.sKey + name : name;
    }

    /** The phone's own copy of the app's default settings file, for what every profile shares (the proxy). */
    public static SharedPreferences shared(Context context) {
        Context app = context.getApplicationContext();
        Context plain = app instanceof ContextWrapper ? ((ContextWrapper) app).getBaseContext() : app;
        return plain.getSharedPreferences(app.getPackageName() + "_preferences", Context.MODE_PRIVATE);
    }
}
