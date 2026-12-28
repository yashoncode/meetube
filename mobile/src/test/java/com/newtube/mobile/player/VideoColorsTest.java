package com.newtube.mobile.player;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.ColorMatrix;
import android.widget.ImageView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class VideoColorsTest {
    /** The matrix on one colour, unclamped. */
    private static float[] draw(int[] look, float r, float g, float b) {
        float[] m = VideoColors.matrix(look).getArray();
        float[] out = new float[3];
        for (int i = 0; i < 3; i++) {
            out[i] = m[i * 5] * r + m[i * 5 + 1] * g + m[i * 5 + 2] * b + m[i * 5 + 4];
        }
        return out;
    }

    @Test
    public void originalChangesNothing() {
        assertNull(VideoColors.filter(VideoColors.preset(0)));
        assertArrayEquals(new ColorMatrix().getArray(), VideoColors.matrix(VideoColors.preset(0)).getArray(), 0.002f);
    }

    @Test
    public void eachSliderDoesItsOwnThing() {
        assertEquals(200f, draw(new int[] {100, 0, 0, 0, 0, 0, 0}, 100, 100, 100)[0], 0.5f);
        assertTrue(draw(new int[] {0, 50, 0, 0, 0, 0, 0}, 0, 0, 0)[0] > 20f);
        assertEquals(127.5f, draw(new int[] {0, 0, 80, 0, 0, 0, 0}, 127.5f, 127.5f, 127.5f)[1], 0.5f);
        float[] grey = draw(new int[] {0, 0, 0, -100, 0, 0, 0}, 200, 50, 20);
        assertEquals(grey[0], grey[1], 0.5f);
        assertEquals(grey[1], grey[2], 0.5f);
        float[] turned = draw(new int[] {0, 0, 0, 0, 70, 0, 0}, 90, 90, 90);
        assertArrayEquals("a turned hue leaves greys grey", new float[] {90, 90, 90}, turned, 0.5f);
        float[] warm = draw(new int[] {0, 0, 0, 0, 0, 60, 0}, 100, 100, 100);
        assertTrue(warm[0] > warm[1] && warm[1] > warm[2]);
        float[] magenta = draw(new int[] {0, 0, 0, 0, 0, 0, 60}, 100, 100, 100);
        assertTrue(magenta[1] < magenta[0]);
    }

    @Test
    public void theLookIsKeptAndShown() {
        Application app = RuntimeEnvironment.getApplication();
        ImageView frame = new ImageView(app);
        VideoColors.track(frame);
        assertFalse(VideoColors.isOn(app));
        assertNull(frame.getColorFilter());

        VideoColors.set(app, VideoColors.preset(1), false);
        assertEquals(1, VideoColors.indexOf(VideoColors.get(app)));
        assertTrue(frame.getColorFilter() != null);
        assertNull("a preset is not the user's own", VideoColors.getCustom(app));

        int[] own = {0, 0, 0, 12, 0, -7, 0};
        VideoColors.set(app, own, true);
        VideoColors.set(app, VideoColors.preset(0), false);
        assertFalse(VideoColors.isOn(app));
        assertNull(frame.getColorFilter());
        assertArrayEquals(own, VideoColors.getCustom(app));
    }

    @Test
    public void everyPresetIsDifferentAndNamed() {
        for (int i = 0; i < VideoColors.PRESET_NAMES.length; i++) {
            assertEquals(i, VideoColors.indexOf(VideoColors.preset(i)));
            assertEquals(VideoColors.SLIDERS.length, VideoColors.preset(i).length);
        }
    }

    @Test
    public void aBrokenBackupReadsAsOriginal() {
        assertArrayEquals(new int[7], VideoColors.parse("1,2,x,4,5,6,7"));
        assertArrayEquals(new int[7], VideoColors.parse("1,2"));
        assertArrayEquals(new int[] {100, -100, 0, 0, 0, 0, 0}, VideoColors.parse("900,-900,0,0,0,0,0"));
    }
}
