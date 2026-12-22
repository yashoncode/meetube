package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** #688: a skipped-to song was saved, and shown, at the last song's position. */
public class MobilePlaybackServiceSyncTest {
    @Test
    public void theLastSongStillInThePlayerIsNotTheNewOnes() {
        assertTrue(MobilePlaybackService.holdsPrevious("old", "new"));
        assertTrue(MobilePlaybackService.holdsPrevious("old", null));
    }

    @Test
    public void itsOwnMediaOrNoneIs() {
        assertFalse(MobilePlaybackService.holdsPrevious("new", "new"));
        assertFalse(MobilePlaybackService.holdsPrevious(null, "new")); // emptied, or not opened yet
    }
}
