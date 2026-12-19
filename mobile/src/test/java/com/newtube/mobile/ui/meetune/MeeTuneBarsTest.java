package com.newtube.mobile.ui.meetune;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** MEETUNE: the bars rise on the song's beats, and only once they are heard. */
public class MeeTuneBarsTest {
    @Test
    public void middleBarJumpsOnEveryKickAndFallsBetween() {
        for (float loud : new float[] {0.4f, 0.02f}) { // a quiet song moves as much
            MeeTuneBars bars = new MeeTuneBars(5);
            float[] bands = new float[MeeTuneEq.BANDS];
            for (int ms = 0; ms < 10_000; ms += 8) {
                int beat = ms % 500; // 120 bpm
                bands[0] = bands[1] = loud * (0.1f + 0.9f * (float) Math.exp(-beat / 60.0));
                bars.step(bands, 0.008f);
                if (ms < 2_000) continue;
                if (beat >= 48 && beat < 56) assertTrue(ms + ": " + bars.level[2], bars.level[2] > 0.6f);
                if (beat >= 488) assertTrue(ms + ": " + bars.level[2], bars.level[2] < 0.15f);
                assertEquals(0f, bars.level[0], 0f); // no highs: that bar stays down
            }
        }
    }

    @Test
    public void levelsWaitUntilTheirSoundIsHeard() {
        MeeTuneEq.Levels levels = new MeeTuneEq.Levels();
        float[] out = new float[MeeTuneEq.BANDS];
        assertFalse(levels.at(0, out));
        for (int i = 0; i < 2_000; i++) { // 40 s queued: the ring went round
            double[] power = new double[MeeTuneEq.BANDS];
            power[0] = i * i;
            levels.add(i * 20_000L, power, 1);
        }
        assertTrue(levels.at(1_900 * 20_000L + 5_000, out));
        assertEquals(1_900f, out[0], 0.01f);
        assertFalse("long overwritten", levels.at(1_000 * 20_000L, out));
        assertFalse("not queued yet", levels.at(2_100 * 20_000L, out));
        levels.clear();
        assertFalse(levels.at(1_900 * 20_000L, out));
    }
}
