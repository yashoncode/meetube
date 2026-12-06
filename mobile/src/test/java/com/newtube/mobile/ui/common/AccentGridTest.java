package com.newtube.mobile.ui.common;

import static org.junit.Assert.assertEquals;

import android.app.Application;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** Verifies 8x8x8 custom accent style grid snapping matches styles_accent_custom.xml (512 styles). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AccentGridTest {

    @Test
    public void snapsChannelEndpointsAndMidpointIntoEightLevelGrid() {
        assertEquals(0, Accent.snap(0));
        assertEquals(4, Accent.snap(128));
        assertEquals(7, Accent.snap(255));
        assertEquals("MeeTubeAccent.C000", Accent.customStyleName(0xFF000000));
        assertEquals("MeeTubeAccent.C777", Accent.customStyleName(0xFFFFFFFF));
        assertEquals("MeeTubeAccent.C704", Accent.customStyleName(0xFFFF0092));
    }
}
