package com.newtube.mobile.ui.meetune;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.GraphicsMode;

/** MEETUNE(issue #849): the player's sung line fills between two reports too, not a letter at a time. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = android.app.Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SungLineTest {
    private final SungLine line = new SungLine(RuntimeEnvironment.getApplication());

    @Test
    public void aLineWithoutWordTimesLightsWhole() {
        line.setText("Hello");
        assertFalse(line.sing(0, true));
    }

    @Test
    public void aLongNoteFillsALittleAtATime() {
        line.setText("IIIIIIII");
        line.setTextSize(40);
        line.setTextColor(0x59FFFFFF);
        line.setWords(new long[][] {{0, 8_000, 0, 8}});
        line.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        line.layout(0, 0, line.getMeasuredWidth(), line.getMeasuredHeight());

        long dim = light();
        long quarter = lightAt(2_000);
        long more = lightAt(2_400); // within one letter
        long all = lightAt(8_000);
        assertTrue(dim + " " + quarter + " " + more + " " + all, dim < quarter && quarter < more && more < all);

        line.rest();
        assertEquals(dim, light());
    }

    private long lightAt(long ms) {
        assertTrue(line.sing(ms, false));
        return light();
    }

    private long light() {
        Bitmap drawn = Bitmap.createBitmap(line.getWidth(), line.getHeight(), Bitmap.Config.ARGB_8888);
        line.draw(new Canvas(drawn));
        int[] pixels = new int[drawn.getWidth() * drawn.getHeight()];
        drawn.getPixels(pixels, 0, drawn.getWidth(), 0, 0, drawn.getWidth(), drawn.getHeight());
        long sum = 0;
        for (int pixel : pixels) sum += pixel >>> 24;
        return sum;
    }
}
