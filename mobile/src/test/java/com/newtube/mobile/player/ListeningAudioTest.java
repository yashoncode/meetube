package com.newtube.mobile.player;

import static org.junit.Assert.*;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import org.junit.After;
import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class ListeningAudioTest {
    @After public void reset() {
        StableVolume.setEnabled(false);
    }

    private static ByteBuffer tone(AudioProcessor p, int rate, int hz, double level, boolean floats) throws Exception {
        p.configure(new AudioProcessor.AudioFormat(rate, 2, floats ? C.ENCODING_PCM_FLOAT : C.ENCODING_PCM_16BIT));
        p.flush();
        ByteBuffer input = ByteBuffer.allocateDirect(rate / 10 * (floats ? 8 : 4)).order(ByteOrder.nativeOrder());
        for (int i = 0; i < rate / 10; i++) {
            float x = (float) (level * Math.sin(2 * Math.PI * hz * i / rate));
            if (floats) input.putFloat(x).putFloat(x / 4);
            else input.putShort((short) (x * 32767)).putShort((short) (x * 8192));
        }
        input.flip();
        p.queueInput(input);
        ByteBuffer out = p.getOutput();
        assertEquals(input.limit(), out.remaining());
        return out;
    }

    @Test public void peaksRemainLinked() throws Exception {
        StableVolume.setEnabled(true);
        for (int rate : new int[]{44100, 48000}) {
            for (boolean floats : new boolean[]{true, false}) {
                for (AudioProcessor p : new AudioProcessor[]{new StableVolume.Processor(new BassSwap()),
                        new ListeningProcessor(true), new ListeningProcessor(false)}) {
                    ByteBuffer out = tone(p, rate, 1000, p instanceof StableVolume.Processor ? 0.8 : 1, floats);
                    double max = 0;
                    while (out.hasRemaining()) {
                        double left = floats ? out.getFloat() : out.getShort() / 32768.0;
                        double right = floats ? out.getFloat() : out.getShort() / 32768.0;
                        assertEquals(left, right * 4, floats ? 1e-6 : 0.001);
                        max = Math.max(max, Math.abs(left));
                    }
                    assertTrue(max > 0.5 && max <= 0.98002);
                }
            }
        }
    }

    @Test public void compressedSourceBypassesStableVolume() throws Exception {
        BassSwap knob = new BassSwap();
        knob.sourceDrc = true;
        StableVolume.setEnabled(true);
        ByteBuffer out = tone(new StableVolume.Processor(knob), 48000, 1000, 0.8, true);
        assertEquals(0.8f, out.getFloat(12 * 8), 0f);
    }

    private static double rms(boolean voice, int hz, double level) throws Exception {
        ByteBuffer out = tone(new ListeningProcessor(voice), 48000, hz, level, true);
        out.position(out.limit() / 2);
        double power = 0;
        while (out.hasRemaining()) {
            double x = out.getFloat();
            power += x * x;
            out.getFloat();
        }
        return Math.sqrt(power / 2400);
    }

    @Test public void voiceShapesSpeechAndStudioPreservesLowerPeaks() throws Exception {
        assertTrue(rms(true, 60, 0.2) < rms(false, 60, 0.2));
        assertTrue(rms(true, 2500, 0.2) > rms(false, 2500, 0.2));
        assertTrue(rms(true, 9000, 0.6) < rms(false, 9000, 0.6));
        assertEquals(0.6 / Math.sqrt(2), rms(false, 9000, 0.6), 1e-6);
    }

    @Test public void stereoAndCaps() {
        assertTrue(AudioRank.prefer(2, 160000, 6, 384000, Integer.MAX_VALUE, true));
        assertFalse(AudioRank.prefer(2, 160000, 6, 384000, Integer.MAX_VALUE, false));
        assertTrue(AudioRank.prefer(2, 256000, 2, 160000, Integer.MAX_VALUE, true));
        assertFalse(AudioRank.prefer(2, 256000, 2, 160000, 160000, true));
    }

    @Test public void profilesAreSeparated() {
        assertNotEquals(HeadphoneEq.route(8, "A"), HeadphoneEq.route(8, "B"));
        assertNotEquals(HeadphoneEq.route(8, "A"), HeadphoneEq.route(2, "A"));
        assertFalse(HeadphoneEq.isHeadphone(2));
    }
}
