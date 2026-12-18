package com.newtube.mobile.ui.playback;

import org.junit.Test;

import static org.junit.Assert.*;

public class SlowReportTest {
    @Test public void onlySteadyDropsAtNormalSpeedCount() {
        assertTrue(MobilePlaybackActivity.isSlowReport(50, 20_000, 1f));
        assertFalse(MobilePlaybackActivity.isSlowReport(9, 4_000, 1f)); // a start's few
        assertFalse(MobilePlaybackActivity.isSlowReport(50, 60_000, 1f)); // under one a second
        assertFalse(MobilePlaybackActivity.isSlowReport(50, 5_000, 2f)); // 60 fps at 2x
    }
}
