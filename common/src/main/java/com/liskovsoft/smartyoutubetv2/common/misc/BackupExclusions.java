package com.liskovsoft.smartyoutubetv2.common.misc;

import java.io.File;

/**
 * NEWTUBE(backup): files the in-app Backup &amp; restore never writes into its zip. The zip lands on shared
 * storage (Documents/SmartTubeBackup), so the YouTube and Google Drive sign-in tokens stay out of it;
 * the same three paths are excluded from Android's own backup (res/xml/backup_rules.xml and
 * data_extraction_rules.xml). Restore is unchanged: an older zip that still holds them restores them.
 */
public final class BackupExclusions {
    /** {parent dir name, file name} */
    private static final String[][] SIGN_IN_FILES = {
            {"global_prefs", "media_service_account_data"}, // YouTube accounts with refresh tokens
            {"global_prefs", "oauth2_account_data"},        // Google Drive backup sign-in
            {"shared_prefs", "AuthTokenCache.xml"},         // cached access header + refresh token
            {"shared_prefs", "gemini_secrets.xml"},         // user's Gemini API key (Keystore-sealed)
            {"shared_prefs", "discord.xml"},                // Discord token (Keystore-sealed)
            {"shared_prefs", "youtube_web_signin.xml"},     // YouTube WebView sign-in state
            {"shared_prefs", "meetune_lock_code.xml"},      // MeeTune lock passcode hash
            {"shared_prefs", "car_art_hmac.xml"},           // CarArtProvider HMAC secret
            {"adb", "adbkey"}                               // persistent TV ADB private key
    };

    private BackupExclusions() {
    }

    public static boolean isSignInFile(File file) {
        if (file == null) {
            return false;
        }

        File parent = file.getParentFile();
        String parentName = parent != null ? parent.getName() : null;

        for (String[] entry : SIGN_IN_FILES) {
            if (entry[0].equals(parentName) && entry[1].equals(file.getName())) {
                return true;
            }
        }

        return false;
    }
}
