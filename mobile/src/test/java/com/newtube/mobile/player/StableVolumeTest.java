package com.newtube.mobile.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class StableVolumeTest {
    /** Quiet sound gets the 8 dB makeup, loud sound is pulled down 3:1, the knee joins them smoothly. */
    @Test
    public void curve() {
        assertEquals(8, StableVolume.gainDb(-60), 1e-9); // under the knee: makeup only
        assertEquals(-12, StableVolume.gainDb(0), 1e-9); // -30 + 30/3 = -20 out: -20 gain + 8
        double below = StableVolume.gainDb(-34.0001), above = StableVolume.gainDb(-25.9999);
        assertEquals(8, below, 1e-3); // knee edges meet the straight parts
        assertEquals(-30 + 4.0 / 3 - (-26) + 8, above, 1e-3);
        for (double db = -60; db < 0; db += 0.5) {
            assertTrue("gain never rises with level", StableVolume.gainDb(db + 0.5) <= StableVolume.gainDb(db) + 1e-9);
        }
    }
}
