package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ShortsOverlayTest {
    @Test
    public void peekCoversOnlyAShortWithoutItsOwnPicture() {
        assertTrue(ShortsOverlay.needsCover("b", null)); // still opening when the slide ends
        assertTrue(ShortsOverlay.needsCover("b", "a")); // the last one's picture says nothing about it
        assertFalse(ShortsOverlay.needsCover("b", "b")); // already playing: never a paused frame over it
    }
}
