package com.newtube.mobile.ui.common;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PageWidthTest {
    @Test
    public void onlyWiderThanThePageLeavesRoom() {
        assertEquals(330, PageWidth.side(1920, 1.5f)); // 1280dp sideways: 220dp each side
        assertEquals(0, PageWidth.side(1200, 1.5f)); // 800dp upright: edge to edge
    }
}
