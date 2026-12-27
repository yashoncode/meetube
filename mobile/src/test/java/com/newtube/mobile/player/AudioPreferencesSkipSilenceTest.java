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
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("meetube_audio", Context.MODE_PRIVATE).edit().clear().commit();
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
