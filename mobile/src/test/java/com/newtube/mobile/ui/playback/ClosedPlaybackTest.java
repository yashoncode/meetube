package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.Player;

import org.junit.Test;

import java.io.IOException;
import java.net.UnknownHostException;

/** The app closed from Recents while something plays: the sound stopped with its screen. */
public class ClosedPlaybackTest {
    @Test
    public void whatPlaysGoesOnWhenAllowed() {
        assertTrue(ClosedPlayback.playsOn(true, Player.STATE_READY, false, false, true));
        assertTrue(ClosedPlayback.playsOn(true, Player.STATE_BUFFERING, false, false, true));
        assertFalse(ClosedPlayback.playsOn(true, Player.STATE_READY, false, false, false)); // Background play off
    }

    @Test
    public void pausedFinishedLiveAndShortsEndWithTheApp() {
        assertFalse(ClosedPlayback.playsOn(false, Player.STATE_READY, false, false, true));
        assertFalse(ClosedPlayback.playsOn(true, Player.STATE_ENDED, false, false, true));
        assertFalse(ClosedPlayback.playsOn(true, Player.STATE_READY, true, false, true));
        assertFalse(ClosedPlayback.playsOn(true, Player.STATE_READY, false, true, true));
    }

    @Test
    public void aLostConnectionIsWaitedForButARefusalIsNot() {
        assertTrue(ClosedPlayback.isNetwork(new IOException(new UnknownHostException("youtube"))));
        assertFalse(ClosedPlayback.isNetwork(new IOException("This video is unavailable")));
        assertFalse(ClosedPlayback.isNetwork(null));
    }
}
