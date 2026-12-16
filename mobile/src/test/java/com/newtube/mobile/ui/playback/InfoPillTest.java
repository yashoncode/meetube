package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class InfoPillTest {
    @Test
    public void placeStaysInsideAndCatchesInTheMiddle() {
        assertEquals(0f, InfoPill.share(-40, 1000, true), 0f);
        assertEquals(1f, InfoPill.share(1400, 1000, true), 0f);
        assertEquals(0.5f, InfoPill.share(530, 1000, true), 0f);
        assertEquals(0.53f, InfoPill.share(530, 1000, false), 0.001f);
        assertEquals(0.5f, InfoPill.share(10, 0, false), 0f); // no room to move: no division by zero
    }
}
