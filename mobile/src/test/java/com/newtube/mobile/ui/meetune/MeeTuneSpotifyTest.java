package com.newtube.mobile.ui.meetune;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MeeTuneSpotifyTest {
    @Test
    public void isAllowedHost_rejectsSuffixSpoofing() {
        assertTrue(MeeTuneSpotify.isAllowedHost("spotify.com"));
        assertTrue(MeeTuneSpotify.isAllowedHost("open.spotify.com"));
        assertTrue(MeeTuneSpotify.isAllowedHost("OPEN.SPOTIFY.COM"));
        assertTrue(MeeTuneSpotify.isAllowedHost("i.scdn.co"));
        assertTrue(MeeTuneSpotify.isAllowedHost("scdn.co"));
        assertTrue(MeeTuneSpotify.isAllowedHost("misc.spotifycdn.com"));
        assertTrue(MeeTuneSpotify.isAllowedHost("spotifycdn.com"));

        assertFalse(MeeTuneSpotify.isAllowedHost("evilspotify.com"));
        assertFalse(MeeTuneSpotify.isAllowedHost("spotify.com.evil.com"));
        assertFalse(MeeTuneSpotify.isAllowedHost("evilscdn.co"));
        assertFalse(MeeTuneSpotify.isAllowedHost("evilspotifycdn.com"));
        assertFalse(MeeTuneSpotify.isAllowedHost(""));
        assertFalse(MeeTuneSpotify.isAllowedHost(null));
    }
}
