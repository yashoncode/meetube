package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Color;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.Arrays;

/** The "From the cover" glow takes the cover's main colours, not its picture (issue #533). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AmbientCoverColorsTest {
    private static float hue(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        return hsv[0];
    }

    @Test
    public void aThreeColourCoverGivesAllThreeMostOfItFirst() {
        int[] cover = new int[100];
        Arrays.fill(cover, 0, 50, Color.BLUE);
        Arrays.fill(cover, 50, 80, Color.RED);
        Arrays.fill(cover, 80, 100, Color.GREEN);
        int[] colors = AmbientGlow.coverColors(cover);
        assertEquals(3, colors.length);
        assertEquals(240f, hue(colors[0]), 5f);
        assertEquals(0f, hue(colors[1]), 5f);
        assertEquals(120f, hue(colors[2]), 5f);
    }

    @Test
    public void aOneColourCoverGivesTwoShadesOfIt() {
        int[] cover = new int[100];
        Arrays.fill(cover, Color.RED);
        int[] colors = AmbientGlow.coverColors(cover);
        assertEquals(2, colors.length);
        assertEquals(0f, hue(colors[1]), 5f);
        assertTrue(Color.red(colors[1]) < Color.red(colors[0]));
    }

    @Test
    public void aGreyCoverGivesGreys() {
        int[] cover = new int[100];
        Arrays.fill(cover, 0xFF808080);
        for (int color : AmbientGlow.coverColors(cover)) {
            assertEquals(Color.red(color), Color.blue(color));
        }
    }
}
