package com.newtube.mobile.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

public class FastVideoRendererTest {
    /** One second of a decoder that is 100 ms behind and hands over 140 frames a second. */
    private static int shown(float speed) {
        int shown = 0;
        long last = 0;
        for (long now = 0; now < 1_000_000; now += 1_000_000 / 140) {
            if (FastVideoRenderer.showLate(speed, -100_000, now - last)) {
                shown++;
                last = now;
            }
        }
        return shown;
    }

    @Test
    public void aFastVideoShowsItsLateFrames() {
        assertEquals(46, shown(5f)); // every third
        assertEquals(46, shown(2f));
    }

    @Test
    public void atNormalSpeedAndOnTimeStockDecides() {
        assertEquals(0, shown(1f));
        assertFalse(FastVideoRenderer.showLate(5f, -10_000, 50_000));
    }
}
