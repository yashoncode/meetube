package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class CoverSwipeTest {
    private static final float D = 3f; // density
    private static final float W = 1080f; // cover width

    @Test
    public void slowLongDragCounts() {
        assertEquals(-1, MeeTunePlayerSkin.coverSwipe(-400, 40, 0, W, D));
        assertEquals(1, MeeTunePlayerSkin.coverSwipe(400, 40, 0, W, D));
    }

    @Test
    public void thumbArcEndingDownStillCounts() {
        // mostly sideways overall even though the release moves down fast
        assertEquals(-1, MeeTunePlayerSkin.coverSwipe(-500, 120, -2500, W, D));
    }

    @Test
    public void shortQuickFlickCounts() {
        assertEquals(-1, MeeTunePlayerSkin.coverSwipe(-150, 10, -3000, W, D));
    }

    @Test
    public void shortSlowDragAndVerticalDragAndFlingBackDoNot() {
        assertEquals(0, MeeTunePlayerSkin.coverSwipe(-150, 10, -200, W, D));
        assertEquals(0, MeeTunePlayerSkin.coverSwipe(-300, 400, -2000, W, D));
        assertEquals(0, MeeTunePlayerSkin.coverSwipe(-400, 10, 2500, W, D));
    }
}
