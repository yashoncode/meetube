package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.Player;

import org.junit.Test;

/** A video stuck in the background lost its foreground service after 10 s, and with it the network. */
public class MobilePlaybackServiceRecoverTest {
    @Test
    public void aStuckVideoKeepsTheServiceUntilItsTimeIsUp() {
        assertTrue(MobilePlaybackService.recovering(true, Player.STATE_IDLE, 0));
        assertTrue(MobilePlaybackService.recovering(true, Player.STATE_IDLE, 5 * 60_000));
        assertFalse(MobilePlaybackService.recovering(true, Player.STATE_IDLE, MobilePlaybackService.RECOVER_KEEP_MS));
    }

    @Test
    public void aPausedOrFinishedOneDoesNot() {
        assertFalse(MobilePlaybackService.recovering(false, Player.STATE_IDLE, 0));
        assertFalse(MobilePlaybackService.recovering(true, Player.STATE_ENDED, 0));
    }
}
