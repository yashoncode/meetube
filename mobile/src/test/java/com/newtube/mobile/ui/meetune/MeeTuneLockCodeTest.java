package com.newtube.mobile.ui.meetune;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class MeeTuneLockCodeTest {
    private static final long MIN = 60_000;

    @Test
    public void waitGrowsFromTheFifthWrongTry() {
        assertEquals(0, MeeTuneLockCode.waitAfter(0));
        assertEquals(0, MeeTuneLockCode.waitAfter(4));
        assertEquals(30_000, MeeTuneLockCode.waitAfter(5));
        assertEquals(MIN, MeeTuneLockCode.waitAfter(6));
        assertEquals(5 * MIN, MeeTuneLockCode.waitAfter(7));
        assertEquals(15 * MIN, MeeTuneLockCode.waitAfter(8));
        assertEquals(15 * MIN, MeeTuneLockCode.waitAfter(500));
    }

    @Test
    public void waitRunsDownToZero() {
        assertEquals(MIN, MeeTuneLockCode.remaining(MIN, 1_000_000, 3, 1_000_000, 3));
        assertEquals(20_000, MeeTuneLockCode.remaining(MIN, 1_000_000, 3, 1_040_000, 3));
        assertEquals(0, MeeTuneLockCode.remaining(MIN, 1_000_000, 3, 1_000_000 + MIN, 3));
        assertEquals(0, MeeTuneLockCode.remaining(MIN, 1_000_000, 3, 9_000_000, 3));
    }

    @Test
    public void restartingThePhoneStartsTheWaitAgain() {
        assertEquals(MIN - 10_000, MeeTuneLockCode.remaining(MIN, 1_000_000, 3, 10_000, 4));
        // up for longer than before the restart: still counted from the new boot
        assertEquals(15 * MIN - 40_000, MeeTuneLockCode.remaining(15 * MIN, 30_000, 3, 40_000, 4));
        // no boot count on this phone: time that went backwards says the same
        assertEquals(MIN - 10_000, MeeTuneLockCode.remaining(MIN, 1_000_000, 0, 10_000, 0));
    }
}
