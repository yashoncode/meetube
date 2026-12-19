package com.liskovsoft.smartyoutubetv2.common.misc;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * NEWTUBE(backup): secret files never travel in a backup. The zip lands on shared storage
 * (Documents/SmartTubeBackup), so the YouTube and Google Drive sign-in tokens stay out of it,
 * as do the web-proxy URI (it embeds the proxy password, AppPrefs.WEB_PROXY_URI in its own
 * web_proxy_prefs.xml) and the ADB TV-install private key (files/adb/adbkey, TvInstall);
 * the same paths are excluded from Android's own backup (res/xml/backup_rules.xml and
 * data_extraction_rules.xml, cloud backup and device transfer alike). Restore drops them
 * too: a backup zip handed to the app (share sheet, file manager) must not be able to plant
 * somebody else's account, proxy or ADB key on this device, so an older zip that still
 * holds them restores everything except the secrets. The legacy web_proxy_uri entry inside
 * the main _preferences.xml (pre-split installs, old zips) is stripped from the copy by
 * {@link #stripSecretPrefs} rather than excluding the whole settings file.
 */
public final class BackupExclusions {
    /** {parent dir name, file name} */
    private static final String[][] SIGN_IN_FILES = {
            {"global_prefs", "media_service_account_data"}, // YouTube accounts with refresh tokens
            {"global_prefs", "oauth2_account_data"},        // Google Drive backup sign-in
            {"shared_prefs", "AuthTokenCache.xml"},         // cached access header + refresh token
            {"shared_prefs", "web_proxy_prefs.xml"},        // web proxy URI incl. proxy password
            {"adb", "adbkey"},                              // ADB private key for TV install
            {"adb", "adbkey.pub"}                           // its public half (useless alone, keep pair out)
    };

    /** Legacy proxy URI key inside the main preferences file; stripped from backup copies. */
    private static final Pattern LEGACY_PROXY_URI = Pattern.compile(
            "<string\\s+name=\"web_proxy_uri\"(?:\\s*/>|>.*?</string>)", Pattern.DOTALL);

    /** File names that are sign-in material wherever a restore zip tries to put them. */
    private static final String[] SIGN_IN_FILE_NAMES = {
            "media_service_account_data",
            "oauth2_account_data",
            "authtokencache.xml",
            "web_proxy_prefs.xml",
            "adbkey",
            "adbkey.pub"
    };

    /** Path segments (whole segment, case-insensitive) that mark auth material. */
    private static final String[] SIGN_IN_SEGMENTS = {
            "auth", "oauth", "oauth2", "token", "tokens", "credential", "credentials",
            "login", "signin", "sign-in", "account", "accounts"
    };

    /** Substrings of the alphanumeric-only file name that mark auth material. */
    private static final String[] SIGN_IN_NAME_PARTS = {
            "authtoken", "accesstoken", "refreshtoken", "credential", "oauth"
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

    /**
     * True when a backup-zip entry path (or a path relative to a backup root) points at
     * sign-in material: a known sign-in file name in any folder, an auth/token/credential/
     * login/account path segment, or a token-bearing file name. Deliberately broader than
     * {@link #isSignInFile}: on restore the zip is untrusted input, so a renamed or relocated
     * copy must not slip through. A settings file caught by this is only skipped, not fatal.
     */
    public static boolean isSignInEntryPath(String path) {
        if (path == null || path.isEmpty()) {
            return false;
        }

        String[] segments = path.replace('\\', '/').split("/");
        for (String segment : segments) {
            String lower = segment.toLowerCase(Locale.ROOT);
            for (String name : SIGN_IN_FILE_NAMES) {
                if (name.equals(lower)) {
                    return true;
                }
            }
            for (String blocked : SIGN_IN_SEGMENTS) {
                if (blocked.equals(lower)) {
                    return true;
                }
            }
        }

        String fileName = segments[segments.length - 1].toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]", "");
        for (String part : SIGN_IN_NAME_PARTS) {
            if (fileName.contains(part)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Removes the legacy {@code web_proxy_uri} entry (proxy password included) from a
     * preferences XML copy; a directory is walked. The live file is never passed here:
     * backup strips its copy, restore strips the staged tree. No-op when absent.
     */
    public static void stripSecretPrefs(File file) {
        if (file == null) {
            return;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    stripSecretPrefs(child);
                }
            }
            return;
        }
        if (!file.getName().endsWith(".xml")) {
            return;
        }
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            try (FileInputStream in = new FileInputStream(file)) {
                byte[] chunk = new byte[8192];
                int read;
                while ((read = in.read(chunk)) != -1) {
                    buffer.write(chunk, 0, read);
                }
            }
            byte[] bytes = buffer.toByteArray();
            String xml = new String(bytes, StandardCharsets.UTF_8);
            if (!xml.contains("web_proxy_uri")) {
                return;
            }
            String stripped = LEGACY_PROXY_URI.matcher(xml).replaceAll("");
            if (!stripped.equals(xml)) {
                try (FileOutputStream out = new FileOutputStream(file)) {
                    out.write(stripped.getBytes(StandardCharsets.UTF_8));
                }
            }
        } catch (IOException ignored) {
            // Best effort: a copy we cannot rewrite still restores/backups as before.
        }
    }

    /** Deletes sign-in files anywhere under a backup tree about to be restored. */
    public static void deleteSignInFiles(File root) {
        deleteSignInFiles(root, "");
    }

    private static void deleteSignInFiles(File dir, String prefix) {
        if (dir == null || !dir.isDirectory()) {
            return;
        }

        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }

        for (File child : children) {
            String path = prefix + child.getName();
            if (child.isDirectory()) {
                deleteSignInFiles(child, path + "/");
            } else if (isSignInFile(child) || isSignInEntryPath(path)) {
                child.delete();
            } else {
                stripSecretPrefs(child);
            }
        }
    }
}
