package com.newtube.mobile.player;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SkipSilenceTest {
    @Test
    public void offMeansNothingIsSkipped() {
        assertFalse(SkipSilence.eligible(false, false, false, false, false, 600_000));
    }

    @Test
    public void anOrdinaryVideoIsEligible() {
        assertTrue(SkipSilence.eligible(true, false, false, false, false, 600_000));
        assertTrue(SkipSilence.eligible(true, false, false, false, false, -1)); // unknown duration is not a Short
    }

    @Test
    public void liveShortsSongsAndVoiceOverAreNot() {
        assertFalse(SkipSilence.eligible(true, true, false, false, false, 600_000));
        assertFalse(SkipSilence.eligible(true, false, true, false, false, 600_000));
        assertFalse(SkipSilence.eligible(true, false, false, true, false, 600_000));
        assertFalse(SkipSilence.eligible(true, false, false, false, true, 600_000));
    }

    @Test
    public void shortDurationIsTreatedAsShorts() {
        assertFalse(SkipSilence.eligible(true, false, false, false, false, 61_000));
        assertTrue(SkipSilence.eligible(true, false, false, false, false, 61_001));
    }
}
