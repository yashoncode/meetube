package com.newtube.mobile.player;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class BassSwapTest {
    /** The crossfade's second player starts this much earlier, or the song's last moment plays twice. */
    @Test
    public void whatIsMixedButNotHeardYet() {
        assertEquals(600, BassSwap.aheadMs(480_000, 480_000 - 28_800, 0, 48_000));
        // the timestamp is 100 ms old: 100 ms more has been heard since
        assertEquals(500, BassSwap.aheadMs(480_000, 480_000 - 28_800, 100_000_000, 48_000));
        // the head's counter wrapped, the timestamp's did not
        assertEquals(600, BassSwap.aheadMs((int) ((1L << 32) + 100), (1L << 32) + 100 - 28_800, 0, 48_000));
        // nonsense from the phone changes nothing much
        assertEquals(0, BassSwap.aheadMs(100, 48_000, 0, 48_000));
        assertEquals(1500, BassSwap.aheadMs(48_000 * 60, 0, 0, 48_000));
        assertEquals(0, BassSwap.aheadMs(100, 0, 0, 0));
    }
}
