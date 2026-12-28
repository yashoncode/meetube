package com.newtube.mobile.ui.meetune;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import org.junit.After;
import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class MeeTuneSlowedTest {
    private static final int FRAMES = 48_000;

    @After
    public void tearDown() {
        MeeTuneEq.setPlaying(false);
    }

    @Test
    public void offOrAVideoIsAnUntouchedCopy() throws Exception {
        float[] in = tone(0.5f);
        MeeTuneEq.setPlaying(true);
        assertArrayEquals(in, run(MeeTuneSlowed.processor(0f, 0f), in), 0f);
        MeeTuneEq.setPlaying(false); // a MeeTube video, the effect set
        assertArrayEquals(in, run(MeeTuneSlowed.processor(1f, 1f), in), 0f);
    }

    @Test
    public void silenceIsSkippedInSongsOnlyAndNotInAParty() {
        MeeTuneEq.setPlaying(true);
        assertTrue(MeeTuneEq.skipsSilence(true, false));
        assertFalse(MeeTuneEq.skipsSilence(false, false));
        assertFalse(MeeTuneEq.skipsSilence(true, true));
        MeeTuneEq.setPlaying(false); // a MeeTube video, the switch on
        assertFalse(MeeTuneEq.skipsSilence(true, false));
    }

    /** Full reverb and bass on a loud tone: a tail after it stops, and never a clip. */
    @Test
    public void fullReverbLeavesATailAndNeverClips() throws Exception {
        MeeTuneEq.setPlaying(true);
        float[] in = tone(0.9f);
        for (int i = FRAMES; i < in.length; i++) in[i] = 0f; // the second half silent
        float[] out = run(MeeTuneSlowed.processor(1f, 1f), in);
        double tail = 0;
        for (int i = 0; i < out.length; i++) {
            assertTrue("sample " + out[i], Math.abs(out[i]) < 1f);
            if (i >= FRAMES) tail += out[i] * out[i];
        }
        assertTrue("tail " + tail, tail > 1);
    }

    private static float[] tone(float level) {
        float[] in = new float[FRAMES * 2];
        for (int f = 0; f < FRAMES; f++) {
            in[f * 2] = level * (float) Math.sin(2 * Math.PI * 220 * f / 48_000.0);
            in[f * 2 + 1] = in[f * 2];
        }
        return in;
    }

    private static float[] run(AudioProcessor processor, float[] in) throws Exception {
        processor.configure(new AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT));
        processor.flush();
        ByteBuffer buffer = ByteBuffer.allocateDirect(in.length * 4).order(ByteOrder.nativeOrder());
        for (float sample : in) buffer.putFloat(sample);
        buffer.flip();
        processor.queueInput(buffer);
        ByteBuffer output = processor.getOutput();
        float[] out = new float[output.remaining() / 4];
        for (int i = 0; i < out.length; i++) out[i] = output.getFloat();
        assertEquals(in.length, out.length);
        return out;
    }
}
