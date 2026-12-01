package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.XmlResourceParser;
import android.preference.PreferenceManager;

import com.liskovsoft.smartyoutubetv2.tv.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** MEETUBE(ask): the Gemini key is isolated from Android backup and device transfer. */
@RunWith(RobolectricTestRunner.class)
public class AskSheetKeyBackupTest {
    private static final String KEY = "gemini_api_key";
    private static final String KEY_PREFS = "gemini_credentials";

    @Test
    public void migratesExistingKeyWithoutChangingOtherPreferences() {
        Context context = RuntimeEnvironment.getApplication();
        SharedPreferences defaults = PreferenceManager.getDefaultSharedPreferences(context);
        defaults.edit().putString(KEY, "existing-key").putBoolean("keep-setting", true).commit();

        assertEquals("existing-key", AskSheet.key(context));
        assertFalse(defaults.contains(KEY));
        assertTrue(defaults.getBoolean("keep-setting", false));
        assertEquals("existing-key", context.getSharedPreferences(KEY_PREFS, Context.MODE_PRIVATE).getString(KEY, null));
    }

    @Test
    public void savesNewKeyOutsideDefaultPreferences() {
        Context context = RuntimeEnvironment.getApplication();
        SharedPreferences defaults = PreferenceManager.getDefaultSharedPreferences(context);
        defaults.edit().putBoolean("keep-setting", true).commit();

        AskSheet.setKey(context, " new-key ");

        assertEquals("new-key", AskSheet.key(context));
        assertFalse(defaults.contains(KEY));
        assertTrue(defaults.getBoolean("keep-setting", false));
    }

    @Test
    public void excludesTheKeyFileFromLegacyAndModernBackups() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        assertTrue(hasExclusion(context.getResources().getXml(R.xml.backup_rules),
                "sharedpref", "gemini_credentials.xml", null));
        assertTrue(hasExclusion(context.getResources().getXml(R.xml.backup_rules),
                "file", "global_prefs/media_service_account_data", null));
        assertTrue(hasExclusion(context.getResources().getXml(R.xml.backup_rules),
                "file", "global_prefs/oauth2_account_data", null));
        assertFalse(hasExclusion(context.getResources().getXml(R.xml.backup_rules),
                "file", "global_prefs/", null));

        XmlResourceParser parser = context.getResources().getXml(R.xml.data_extraction_rules);
        assertTrue(hasExclusion(parser, "sharedpref", "gemini_credentials.xml", "cloud-backup"));
        parser = context.getResources().getXml(R.xml.data_extraction_rules);
        assertTrue(hasExclusion(parser, "sharedpref", "gemini_credentials.xml", "device-transfer"));
    }

    private static boolean hasExclusion(XmlResourceParser parser, String domain, String path,
                                        String requiredSection) throws Exception {
        String section = null;
        try {
            for (int event = parser.next(); event != XmlResourceParser.END_DOCUMENT; event = parser.next()) {
                if (event == XmlResourceParser.START_TAG) {
                    String name = parser.getName();
                    if ("cloud-backup".equals(name) || "device-transfer".equals(name)) {
                        section = name;
                    } else if ("exclude".equals(name)
                            && domain.equals(parser.getAttributeValue(null, "domain"))
                            && path.equals(parser.getAttributeValue(null, "path"))
                            && (requiredSection == null || requiredSection.equals(section))) {
                        return true;
                    }
                } else if (event == XmlResourceParser.END_TAG
                        && ("cloud-backup".equals(parser.getName()) || "device-transfer".equals(parser.getName()))) {
                    section = null;
                }
            }
            return false;
        } finally {
            parser.close();
        }
    }
}
