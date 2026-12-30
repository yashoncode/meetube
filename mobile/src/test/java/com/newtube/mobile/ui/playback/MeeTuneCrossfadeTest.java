package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MeeTuneCrossfadeTest {
    /** The phone adds both songs up: over full scale they are cut off flat, heard as crackling. */
    @Test
    public void theTwoSongsNeverAddUpPastFullScale() {
        for (int p = 0; p <= 100; p++) {
            for (int in = 0; in <= 100; in++) { // the next song can start late
                float[] levels = MeeTuneCrossfade.levels(p / 100f, in / 100f);
                assertTrue(p + "/" + in, levels[0] >= 0 && levels[1] >= 0 && levels[0] + levels[1] <= 1.0001f);
            }
        }
        assertEquals(1f, MeeTuneCrossfade.levels(0f, 0f)[0], 1e-4f);
        assertEquals(0f, MeeTuneCrossfade.levels(1f, 1f)[0], 1e-4f);
        assertEquals(1f, MeeTuneCrossfade.levels(1f, 1f)[1], 1e-4f);
    }

    /** The second player's start delay is learned from blend to blend, whatever the phone. */
    @Test
    public void theStartDelayIsLearned() {
        for (long real : new long[] {0, 30, 250}) {
            long lag = 140;
            for (int blend = 0; blend < 12; blend++) lag = MeeTuneCrossfade.startLag(lag, real - lag);
            assertEquals(real, lag, 2);
        }
        assertEquals(190, MeeTuneCrossfade.startLag(140, 9_000));
        assertEquals(0, MeeTuneCrossfade.startLag(20, -9_000));
    }
}
