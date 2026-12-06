package com.newtube.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Verifies RAM-aware Glide cache/pool sizing across low-, mid-, and high-RAM phones. */
public class NewTubeGlideModuleRamTest {
    private static final long GB = 1_000_000_000L;

    @Test
    public void lowRamDevicesUseCompactGlideCaches() {
        assertEquals(1.5f, NewTubeGlideModule.memoryCacheScreensForRam(4 * GB), 0.001f);
        assertEquals(1.0f, NewTubeGlideModule.bitmapPoolScreensForRam(4 * GB), 0.001f);
    }

    @Test
    public void midRamDevicesUseBalancedGlideCaches() {
        long galaxyA24Ram = 5_600_000_000L;
        assertEquals(2.0f, NewTubeGlideModule.memoryCacheScreensForRam(galaxyA24Ram), 0.001f);
        assertEquals(1.5f, NewTubeGlideModule.bitmapPoolScreensForRam(galaxyA24Ram), 0.001f);
    }

    @Test
    public void highRamAndUnknownDevicesKeepThreeScreenMemoryCache() {
        assertEquals(3.0f, NewTubeGlideModule.memoryCacheScreensForRam(8 * GB), 0.001f);
        assertEquals(2.0f, NewTubeGlideModule.bitmapPoolScreensForRam(8 * GB), 0.001f);
        assertEquals(3.0f, NewTubeGlideModule.memoryCacheScreensForRam(0L), 0.001f);
        assertTrue(NewTubeGlideModule.bitmapPoolScreensForRam(4 * GB)
                < NewTubeGlideModule.bitmapPoolScreensForRam(8 * GB));
    }
}
