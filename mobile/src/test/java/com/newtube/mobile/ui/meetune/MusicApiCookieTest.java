package com.newtube.mobile.ui.meetune;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** Which account a Cookie header signs as: rotated cookies are kept only while it is unchanged. */
public class MusicApiCookieTest {
    @Test
    public void readsSapisidOnly() {
        assertEquals("abc", MusicApi.sapisid("PREF=hl=en; __Secure-1PAPISID=x; SAPISID=abc; SID=s"));
        assertEquals("abc", MusicApi.sapisid("SAPISID=abc"));
    }

    @Test
    public void signedOutHasNone() {
        assertNull(MusicApi.sapisid(null));
        assertNull(MusicApi.sapisid("PREF=hl=en; __Secure-3PAPISID=y"));
        assertNull(MusicApi.sapisid("SAPISID=; SID=s"));
    }
}
