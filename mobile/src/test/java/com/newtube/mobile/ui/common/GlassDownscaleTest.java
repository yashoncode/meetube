package com.newtube.mobile.ui.common;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, application = android.app.Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class GlassDownscaleTest {
    @Test
    public void widerBlursShrinkMoreAndNoBlurStaysSharp() {
        assertEquals(1, GlassView.downscale(0f)); // the clear Liquid look
        assertEquals(1, GlassView.downscale(0.5f * 2.75f));
        assertEquals(4, GlassView.downscale(8f * 2.75f)); // the nav bar's
        assertEquals(8, GlassView.downscale(16f * 2.75f)); // Search's top frost
        assertEquals(16, GlassView.downscale(24f * 2.75f)); // MeeTune's
        assertEquals(16, GlassView.downscale(80f * 4f)); // never smaller than this
    }
}
