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
            {"shared_prefs", "AuthTokenCache.xml"}          // cached access header + refresh token
    };

    private BackupExclusions() {
    }

    /**
     * MEETUBE(profiles): what stays out of the zip: sign-ins, and the added profiles' files ("p1~name"). The backup
     * is the main profile's, and a restore takes any "..._preferences.xml" for its settings (fixFileNames).
     */
    public static boolean isLeftOut(File file) {
        return isSignInFile(file) || file != null && file.getName().matches("p\\d+~.*");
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
