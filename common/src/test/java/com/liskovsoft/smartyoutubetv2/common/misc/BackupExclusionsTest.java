package com.liskovsoft.smartyoutubetv2.common.misc;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class BackupExclusionsTest {
    private static final File DATA = new File("/data/user/0/io.github.aleixrodriala.arc");
    private static final File FILES = new File(DATA, "files");
    private static final File PREFS = new File(DATA, "shared_prefs");

    @Test
    public void signInFiles_areExcluded() {
        assertTrue(BackupExclusions.isSignInFile(new File(FILES, "global_prefs/media_service_account_data")));
        assertTrue(BackupExclusions.isSignInFile(new File(FILES, "global_prefs/oauth2_account_data")));
        assertTrue(BackupExclusions.isSignInFile(new File(PREFS, "AuthTokenCache.xml")));
        assertTrue(BackupExclusions.isSignInFile(new File(PREFS, "web_proxy_prefs.xml")));
        assertTrue(BackupExclusions.isSignInFile(new File(FILES, "adb/adbkey")));
        assertTrue(BackupExclusions.isSignInFile(new File(FILES, "adb/adbkey.pub")));
    }

    @Test
    public void settings_areKept() {
        assertFalse(BackupExclusions.isSignInFile(new File(FILES, "global_prefs/media_service_data")));
        assertFalse(BackupExclusions.isSignInFile(new File(FILES, "app_prefs/general_data")));
        assertFalse(BackupExclusions.isSignInFile(new File(PREFS, "io.github.aleixrodriala.arc_preferences.xml")));
        assertFalse(BackupExclusions.isSignInFile(new File(PREFS, "yt_service_prefs.xml")));
    }

    @Test
    public void signInEntryPaths_areBlockedOnRestore() {
        // Known sign-in files, wherever the zip tries to place them
        assertTrue(BackupExclusions.isSignInEntryPath("data/pkg/Backup/files/global_prefs/media_service_account_data"));
        assertTrue(BackupExclusions.isSignInEntryPath("data/pkg/Backup/files/global_prefs/oauth2_account_data"));
        assertTrue(BackupExclusions.isSignInEntryPath("data/pkg/Backup/shared_prefs/AuthTokenCache.xml"));
        assertTrue(BackupExclusions.isSignInEntryPath("media_service_account_data"));
        // Relocated / renamed auth material
        assertTrue(BackupExclusions.isSignInEntryPath("files/auth/session"));
        assertTrue(BackupExclusions.isSignInEntryPath("files/token/cache"));
        assertTrue(BackupExclusions.isSignInEntryPath("shared_prefs/refresh_token.xml"));
        assertTrue(BackupExclusions.isSignInEntryPath("shared_prefs/oauth_prefs.xml"));
        assertTrue(BackupExclusions.isSignInEntryPath("data/pkg/Backup/shared_prefs/web_proxy_prefs.xml"));
        assertTrue(BackupExclusions.isSignInEntryPath("data/pkg/Backup/files/adb/adbkey"));
        assertTrue(BackupExclusions.isSignInEntryPath("files/adb/adbkey.pub"));
    }

    @Test
    public void settingsEntryPaths_areKeptOnRestore() {
        assertFalse(BackupExclusions.isSignInEntryPath("data/pkg/Backup/files/global_prefs/media_service_data"));
        assertFalse(BackupExclusions.isSignInEntryPath("data/pkg/Backup/files/app_prefs/general_data"));
        assertFalse(BackupExclusions.isSignInEntryPath("data/pkg/Backup/shared_prefs/yt_service_prefs.xml"));
        assertFalse(BackupExclusions.isSignInEntryPath(null));
        assertFalse(BackupExclusions.isSignInEntryPath(""));
    }

    @Test
    public void legacyProxyUri_isStrippedFromPrefsCopy() throws Exception {
        File dir = Files.createTempDirectory("backup-exclusions").toFile();
        File prefs = new File(dir, "io.example_preferences.xml");
        Files.write(prefs.toPath(), ("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n"
                + "<map>\n"
                + "    <string name=\"web_proxy_uri\">http://user:s3cret@proxy.example:8080</string>\n"
                + "    <boolean name=\"web_proxy_enabled\" value=\"true\" />\n"
                + "    <string name=\"other\">keep me</string>\n"
                + "</map>\n").getBytes(StandardCharsets.UTF_8));

        BackupExclusions.stripSecretPrefs(dir);

        String xml = new String(Files.readAllBytes(prefs.toPath()), StandardCharsets.UTF_8);
        assertFalse(xml.contains("s3cret"));
        assertFalse(xml.contains("web_proxy_uri"));
        assertTrue(xml.contains("web_proxy_enabled"));
        assertTrue(xml.contains("keep me"));
    }

    @Test
    public void sameNameElsewhere_isKept() {
        assertFalse(BackupExclusions.isSignInFile(new File(FILES, "app_prefs/media_service_account_data")));
        assertFalse(BackupExclusions.isSignInFile(new File("AuthTokenCache.xml")));
        assertFalse(BackupExclusions.isSignInFile(null));
    }
}
