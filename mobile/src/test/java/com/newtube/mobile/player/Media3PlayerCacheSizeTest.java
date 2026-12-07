package com.newtube.mobile.player;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The media disk cache shrinks only when the phone is short on free storage. */
public class Media3PlayerCacheSizeTest {
    private static final long MB = 1024L * 1024L;
    private static final long GIB = 1024L * MB;

    @Test
    public void cacheLimitFollowsFreeStorage() {
        assertEquals(128L * MB, Media3PlayerCache.computeMaxCacheBytes(1L * GIB));
        assertEquals(256L * MB, Media3PlayerCache.computeMaxCacheBytes(4L * GIB));
        assertEquals(512L * MB, Media3PlayerCache.computeMaxCacheBytes(12L * GIB));
        assertEquals(512L * MB, Media3PlayerCache.computeMaxCacheBytes(0L));
    }
}
