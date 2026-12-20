package com.newtube.mobile.player;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AudioEffectsTest {
    /** Everything plays at the old 200%'s +15.85 dB; 1 (bit-perfect) and a mute add nothing. */
    @Test
    public void fullVolumeIsTheOld200Percent() {
        assertEquals(1585, AudioEffects.boostMb(AudioEffects.FULL_VOLUME));
        assertEquals(0, AudioEffects.boostMb(1f));
        assertEquals(0, AudioEffects.boostMb(0f));
    }
}
