package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** MEETUBE(pin chips): the Up next filters hold under the player while the page scrolls. */
public class PinnedChipsTest {
    @Test
    public void chipsStayInSightBetweenTheirPlaceAndTheListsEnd() {
        assertEquals(0, WatchLook.pinnedOffset(true, 300, 900, 4000)); // not scrolled to yet
        assertEquals(0, WatchLook.pinnedOffset(true, 900, 900, 4000));
        assertEquals(600, WatchLook.pinnedOffset(true, 1500, 900, 4000)); // pinned
        assertEquals(4000, WatchLook.pinnedOffset(true, 6000, 900, 4000)); // no further than the list
        assertEquals(0, WatchLook.pinnedOffset(true, 1500, 900, 0)); // no list, nothing to pin over
        assertEquals(0, WatchLook.pinnedOffset(false, 1500, 900, 4000)); // switched off
    }
}
