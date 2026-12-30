package com.newtube.mobile.ui.common;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SlideLensTest {
    /** The song menu: three small buttons on top, wide rows under them, a divider's gap before the last. */
    private static final int[][] MENU = {{8, 0, 88, 48}, {88, 0, 168, 48}, {168, 0, 248, 48},
            {0, 60, 256, 108}, {0, 108, 256, 156}, {0, 170, 256, 218}};

    @Test
    public void picksTheButtonUnderTheFinger() {
        assertEquals(1, SlideLens.nearest(MENU, 100, 20));
        assertEquals(4, SlideLens.nearest(MENU, 100, 130));
    }

    @Test
    public void gapsAndOutsidePickTheNearest() {
        assertEquals(4, SlideLens.nearest(MENU, 100, 160));
        assertEquals(5, SlideLens.nearest(MENU, 100, 166));
        assertEquals(2, SlideLens.nearest(MENU, 300, 10));
        assertEquals(5, SlideLens.nearest(MENU, 100, 900));
        assertEquals(-1, SlideLens.nearest(new int[0][], 0, 0));
    }

    @Test
    public void theListScrollsOnlyNearItsEnds() {
        assertEquals(0f, SlideLens.edgePull(300, 600, 56), 0f);
        assertEquals(-0.5f, SlideLens.edgePull(28, 600, 56), 0.001f);
        assertEquals(1f, SlideLens.edgePull(700, 600, 56), 0f);
    }
}
