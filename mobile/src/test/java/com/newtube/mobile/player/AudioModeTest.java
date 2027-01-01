package com.newtube.mobile.player;

import android.app.Application;
import android.content.Context;

import androidx.media3.common.audio.AudioProcessor;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AudioModeTest {
    @Test public void presetsKeepCustomPreferencesAndProvideDistinctChains() {
        Context app = RuntimeEnvironment.getApplication();
        assertEquals(AudioMode.CUSTOM, AudioMode.current(app));
        AudioPreferences.setVolumeBoostEnabled(app, true);
        AudioMode.select(app, AudioMode.PURE);
        assertEquals(AudioMode.PURE, AudioMode.selected(app));
        assertEquals(AudioMode.CUSTOM, AudioMode.current(app)); // pending restart
        assertTrue(AudioPreferences.isVolumeBoostEnabled(app));
        assertEquals(0, AudioMode.processors(app, AudioMode.PURE).length);
        assertTrue(AudioMode.processors(app, AudioMode.VOICE)[0] instanceof ListeningProcessor);
        AudioProcessor[] studio = AudioMode.processors(app, AudioMode.STUDIO);
        assertEquals(2, studio.length);
        assertTrue(studio[0] instanceof HeadphoneEq.Processor);
        assertTrue(studio[1] instanceof ListeningProcessor);
    }

    @Test public void routeChangeDuringDownloadDoesNotApplyTheWrongCorrection() {
        Context app = RuntimeEnvironment.getApplication();
        String a = HeadphoneEq.route(8, "First");
        String b = HeadphoneEq.route(8, "Second");
        HeadphoneEq.switchProfile(app, b);
        assertTrue(HeadphoneEq.set(app, a, "First", "Filter 1: ON PK Fc 105 Hz Gain 6.4 dB Q 0.70"));
        assertEquals("", HeadphoneEq.name(app));
        HeadphoneEq.switchProfile(app, a);
        assertEquals("First", HeadphoneEq.name(app));
        HeadphoneEq.switchProfile(app, b);
        assertEquals("", HeadphoneEq.name(app));
    }
}
