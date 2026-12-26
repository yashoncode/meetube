package com.newtube.mobile.ui.meetune;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class MeeTuneEnhanceTest {
    private static final int RATE = 48_000;
    private static final int FRAMES = RATE * 16; // the lift moves over seconds

    @Before
    public void setUp() {
        MeeTuneEq.setPlaying(true);
    }

    @After
    public void tearDown() {
        MeeTuneEq.setPlaying(false);
        MeeTuneEnhance.processor(false);
    }

    @Test
    public void offAndVideosAreUntouched() throws Exception {
        float[] dull = song(0.3f, 0.3f, 0.006f);
        same(dull, run(dull, false), 0f);
        MeeTuneEq.setPlaying(false);
        same(dull, run(dull, true), 0f);
    }

    /** Full scale with no bass and no treble, so both are lifted: the peaks stay where the song's were. */
    @Test
    public void aLoudSongNeverClips() throws Exception {
        float[] out = run(song(0.02f, 0.97f, 0.01f), true);
        for (float sample : out) {
            assertTrue("sample " + sample, Math.abs(sample) <= 1f);
        }
    }

    @Test
    public void aDullSongGainsTreble() throws Exception {
        float[] in = song(0.3f, 0.3f, 0.006f);
        float[] out = run(in, true);
        double before = level(in, 8_000) / level(in, 1_000);
        double after = level(out, 8_000) / level(out, 1_000);
        double db = 20 * Math.log10(after / before);
        assertTrue("treble " + db + " dB", db > 2 && db < 6);
    }

    @Test
    public void aHarshSongLosesTreble() throws Exception {
        float[] in = song(0.2f, 0.2f, 0.4f);
        float[] out = run(in, true);
        double db = 20 * Math.log10(level(out, 8_000) / level(out, 1_000) / (level(in, 8_000) / level(in, 1_000)));
        assertTrue("treble " + db + " dB", db < -1.2 && db > -3.5);
    }

    @Test
    public void aBalancedSongBarelyChanges() throws Exception {
        float[] in = song(0.3f, 0.3f, 0.08f);
        same(in, run(in, true), 0.001f);
    }

    /** 80 Hz, 1 kHz and 8 kHz at these levels, the same in both ears. */
    private static float[] song(float bass, float middle, float treble) {
        float[] pcm = new float[FRAMES * 2];
        for (int f = 0; f < FRAMES; f++) {
            double t = 2 * Math.PI * f / RATE;
            pcm[f * 2] = pcm[f * 2 + 1] = (float) (bass * Math.sin(80 * t) + middle * Math.sin(1_000 * t)
                    + treble * Math.sin(8_000 * t));
        }
        return pcm;
    }

    /** One tone's level in the left ear's last second. */
    private static double level(float[] pcm, int hz) {
        double re = 0;
        double im = 0;
        for (int f = FRAMES - RATE; f < FRAMES; f++) {
            re += pcm[f * 2] * Math.cos(2 * Math.PI * hz * f / RATE);
            im += pcm[f * 2] * Math.sin(2 * Math.PI * hz * f / RATE);
        }
        return 2 * Math.hypot(re, im) / RATE;
    }

    private static void same(float[] in, float[] out, float delta) {
        assertEquals(in.length, out.length);
        for (int i = 0; i < in.length; i++) {
            assertEquals("sample " + i, in[i], out[i], delta);
        }
    }

    private static float[] run(float[] in, boolean on) throws Exception {
        AudioProcessor processor = MeeTuneEnhance.processor(on);
        processor.configure(new AudioProcessor.AudioFormat(RATE, 2, C.ENCODING_PCM_FLOAT));
        processor.flush();
        ByteBuffer buffer = ByteBuffer.allocateDirect(in.length * 4).order(ByteOrder.nativeOrder());
        for (float sample : in) {
            buffer.putFloat(sample);
        }
        buffer.flip();
        processor.queueInput(buffer);
        ByteBuffer output = processor.getOutput();
        float[] out = new float[output.remaining() / 4];
        for (int i = 0; i < out.length; i++) {
            out[i] = output.getFloat();
        }
        return out;
    }
}
