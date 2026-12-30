package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.app.Application;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** The ambient stays steady: no dip toward the background while one frame melts into the next. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class MeeTuneAmbientTest {
    @Test
    public void theOldColoursStayWholeUnderTheNew() {
        assertFalse(MeeTunePlayerSkin.melt(new ColorDrawable(Color.RED), new ColorDrawable(Color.BLUE)).isCrossFadeEnabled());
    }

    /** MeeTube's glow: two frames, both see-through, add up to the same strength through the whole fade. */
    @Test
    public void theGlowKeepsItsStrengthWhileItFades() {
        for (float alpha : new float[] {210f, 105f}) {
            for (float mix = 0f; mix < 1f; mix += 0.1f) {
                float over = alpha * mix / 255f;
                float under = AmbientGlow.underAlpha(alpha, mix) / 255f;
                assertEquals(alpha / 255f, over + under * (1f - over), 0.005f);
            }
        }
    }
}
