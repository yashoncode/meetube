package com.newtube.mobile.player;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AudioPreferencesSkipSilenceTest {
    private Context context;

    @Before
    public void setUp() throws Exception {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("meetube_audio", Context.MODE_PRIVATE).edit().clear().commit();
        // A controller left set by another test class in this JVM would answer the live refresh with
        // its fake player; clear it so this test only exercises the preference.
        java.lang.reflect.Field current = Media3PlayerController.class.getDeclaredField("sCurrent");
        current.setAccessible(true);
        current.set(null, null);
    }

    @Test
    public void offByDefaultAndStoredLikeStableVolume() {
        assertFalse(AudioPreferences.isSkipSilenceEnabled(context));
        AudioPreferences.setSkipSilenceEnabled(context, true);
        assertTrue(AudioPreferences.isSkipSilenceEnabled(context));
        assertTrue(context.getSharedPreferences("meetube_audio", Context.MODE_PRIVATE)
                .getBoolean("skip_silence", false));
        AudioPreferences.setSkipSilenceEnabled(context, false);
        assertFalse(AudioPreferences.isSkipSilenceEnabled(context));
    }
}
