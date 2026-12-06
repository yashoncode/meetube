package com.newtube.mobile.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Verifies RAM-aware Media3 buffer ceilings and storage-aware media disk cache bounds. */
public class RamAndStorageOptimizationTest {
    private static final long MB = 1024L * 1024L;
    private static final long GB = 1_000_000_000L;
    private static final long GIB = 1024L * 1024L * 1024L;

    @Test
    public void lowAndMidRamDevicesTightenPlayerBufferCeilingAndBackBuffer() {
        long largeHeap = 512L * MB;
        int lowRamCap = Media3PlayerInitializer.computeMaxBufferBytes(4 * GB, largeHeap);
        int midRamCap = Media3PlayerInitializer.computeMaxBufferBytes(5_600_000_000L, largeHeap);
        int highRamCap = Media3PlayerInitializer.computeMaxBufferBytes(12 * GB, largeHeap);

        assertEquals(48 * MB, lowRamCap);
        assertEquals(80 * MB, midRamCap);
        assertEquals(largeHeap / 3, highRamCap);
        assertTrue(lowRamCap < midRamCap && midRamCap < highRamCap);

        assertEquals(10_000, Media3PlayerInitializer.computeBackBufferMs(4 * GB));
        assertEquals(10_000, Media3PlayerInitializer.computeBackBufferMs(5_600_000_000L));
        assertEquals(20_000, Media3PlayerInitializer.computeBackBufferMs(8 * GB));
        assertEquals(20_000, Media3PlayerInitializer.computeBackBufferMs(0L));
    }

    @Test
    public void mediaDiskCacheScalesDownWhenFreeStorageIsTight() {
        assertEquals(128L * MB, Media3PlayerCache.computeMaxCacheBytes(1L * GIB));
        assertEquals(256L * MB, Media3PlayerCache.computeMaxCacheBytes(4L * GIB));
        assertEquals(512L * MB, Media3PlayerCache.computeMaxCacheBytes(12L * GIB));
        assertEquals(512L * MB, Media3PlayerCache.computeMaxCacheBytes(0L));
    }
}
