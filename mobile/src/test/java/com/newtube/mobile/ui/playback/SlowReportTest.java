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

    @Test public void only4kCountsAs4k() {
        assertTrue(MobilePlaybackActivity.is4k(3840, 2160));
        assertTrue(MobilePlaybackActivity.is4k(2160, 3840));
        assertTrue(MobilePlaybackActivity.is4k(3840, 1600));
        assertFalse(MobilePlaybackActivity.is4k(3440, 1440));
        assertFalse(MobilePlaybackActivity.is4k(2560, 1440));
        assertFalse(MobilePlaybackActivity.is4k(-1, -1)); // not known
    }
}
