package com.newtube.mobile.ui.meetune;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioDeviceInfo;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

/** Issue #835: each output keeps an equalizer of its own. */
@ConscryptMode(ConscryptMode.Mode.OFF)
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = android.app.Application.class)
public class MeeTuneEqOutputTest {
    @Test
    public void aNewOutputStartsAsThePhoneAndIsThenItsOwn() {
        SharedPreferences prefs = RuntimeEnvironment.getApplication().getSharedPreferences("eq", Context.MODE_PRIVATE);
        prefs.edit().putBoolean("eq_enabled", true).putInt("eq_preset", 1).putString("eq_bands", "1,2")
                .putFloat("eq_balance", 0.5f).commit();
        String buds = MeeTuneEq.outputKey(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "Buds");
        MeeTuneEq.adopt(prefs, buds);
        assertTrue(prefs.getBoolean("eq_enabled" + buds, false));
        assertEquals(1, prefs.getInt("eq_preset" + buds, 0));
        assertEquals("1,2", prefs.getString("eq_bands" + buds, ""));
        assertEquals(0.5f, prefs.getFloat("eq_balance" + buds, 0f), 0f);

        prefs.edit().putInt("eq_preset", 4).putInt("eq_preset" + buds, 7).commit();
        MeeTuneEq.adopt(prefs, buds); // connected again: its own stays
        assertEquals(7, prefs.getInt("eq_preset" + buds, 0));
        assertEquals(4, prefs.getInt("eq_preset", 0));
    }

    @Test
    public void untouchedSettingsAreCopiedOnceToo() {
        SharedPreferences prefs = RuntimeEnvironment.getApplication().getSharedPreferences("eq2", Context.MODE_PRIVATE);
        MeeTuneEq.adopt(prefs, "");
        assertTrue(prefs.getAll().isEmpty()); // the phone itself has nothing to copy
        MeeTuneEq.adopt(prefs, "@wired");
        prefs.edit().putBoolean("eq_enabled", true).commit();
        MeeTuneEq.adopt(prefs, "@wired");
        assertFalse(prefs.getBoolean("eq_enabled@wired", true));
    }

    @Test
    public void oneDeviceHasOneKey() {
        assertEquals(MeeTuneEq.outputKey(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "Buds"),
                MeeTuneEq.outputKey(AudioDeviceInfo.TYPE_BLE_HEADSET, "Buds"));
        assertEquals(MeeTuneEq.outputKey(AudioDeviceInfo.TYPE_WIRED_HEADSET, "a"),
                MeeTuneEq.outputKey(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, "b"));
        assertNotEquals(MeeTuneEq.outputKey(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "Buds"),
                MeeTuneEq.outputKey(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "Speaker"));
    }

    @Test
    public void devicesShareOneEqualizerUntilTheUserSplitsThem() {
        Context app = RuntimeEnvironment.getApplication();
        AudioDeviceInfo plug = org.robolectric.shadows.AudioDeviceInfoBuilder.newBuilder()
                .setType(AudioDeviceInfo.TYPE_WIRED_HEADPHONES).build();
        Object port = ReflectionHelpers.getField(plug, "mPort"); // the fake has no name, real ones do
        ReflectionHelpers.setField(port, "mName", "Plug");
        org.robolectric.Shadows.shadowOf((android.media.AudioManager) app.getSystemService(Context.AUDIO_SERVICE))
                .setOutputDevices(java.util.Collections.singletonList(plug));
        MeeTuneEq.followOutput(app);
        MeeTuneEq.setPreset(app, 3); // headphones on, the switch off: the one everybody shares

        MeeTuneEq.setPerDevice(app, true);
        assertEquals(3, MeeTuneEq.preset(app)); // starts as a copy
        MeeTuneEq.setPreset(app, 5);
        MeeTuneEq.setPerDevice(app, false);
        assertEquals(3, MeeTuneEq.preset(app));
        MeeTuneEq.setPerDevice(app, true);
        assertEquals(5, MeeTuneEq.preset(app));
        MeeTuneEq.setPerDevice(app, false);
    }

    @Test
    public void twelveBandsDrawTheSameCurveAndNeverGoPastFullScale() {
        Context app = RuntimeEnvironment.getApplication();
        assertEquals(7, MeeTuneEq.bands(app).length); // seven until the user picks twelve
        float[] seven = {6, 3, 0, -3, 0, 3, 6};
        float[] twelve = MeeTuneEq.resample(seven, 12);
        for (int i = 0; i < 7; i++) {
            for (int j = 0; j < 12; j++) {
                if (MeeTuneEq.FREQUENCIES[i] == MeeTuneEq.FINE_FREQUENCIES[j]) assertEquals(seven[i], twelve[j], 0.01f);
            }
        }
        MeeTuneEq.setFine(app, true);
        MeeTuneEq.setBands(app, twelve);
        MeeTuneEq.setFine(app, false);
        assertEquals(7, MeeTuneEq.bands(app).length);
        MeeTuneEq.setFine(app, true);
        org.junit.Assert.assertArrayEquals(twelve, MeeTuneEq.bands(app), 0.01f); // a look at seven loses nothing
        MeeTuneEq.setFine(app, false);

        float[] loud = new float[12];
        java.util.Arrays.fill(loud, MeeTuneEq.MAX_DB);
        MeeTuneEq.Curve curve = new MeeTuneEq.Curve(loud, false, 0);
        double[][] filters = curve.coefficients(48000);
        double preamp = curve.preamp(filters, 48000);
        for (double hz = 20; hz < 20000; hz *= 1.01) {
            assertTrue(hz + " Hz clips", MeeTuneEq.response(filters, hz, 48000) * preamp < 1.01);
        }
    }
}
