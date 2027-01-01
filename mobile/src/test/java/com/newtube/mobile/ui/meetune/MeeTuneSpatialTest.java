package com.newtube.mobile.ui.meetune;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import org.junit.After;
import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class MeeTuneSpatialTest {
    private static final int FRAMES = 48_000;

    @After
    public void tearDown() {
        MeeTuneSpatial.setAmount(0f);
        MeeTuneSpatial.setBass(0f);
        MeeTuneSpatial.setWide(false);
        MeeTuneSpatial.setOrbit(false);
        MeeTuneEq.setPlaying(false);
        MeeTuneSpatial.setVideoLevel(MeeTuneSpatial.OFF);
    }

    @Test
    public void wideSpreadsTheStereoAndNeverClips() throws Exception {
        MeeTuneEq.setPlaying(true);
        MeeTuneSpatial.setWide(true);
        for (float sample : run(loudStereo())) {
            assertTrue("sample " + sample, Math.abs(sample) < 1f);
        }
        float[] in = new float[FRAMES * 2]; // only a difference between the ears: no middle at all
        for (int f = 0; f < FRAMES; f++) {
            in[f * 2] = 0.1f * (float) Math.sin(2 * Math.PI * 1_000 * f / 48_000.0);
            in[f * 2 + 1] = -in[f * 2];
        }
        float[] out = run(in);
        double inPower = 0;
        double outPower = 0;
        for (int i = FRAMES; i < out.length; i++) { // the second half: the glide is done
            inPower += in[i] * in[i];
            outPower += out[i] * out[i];
        }
        double db = 10 * Math.log10(outPower / inPower);
        assertTrue("side " + db + " dB", db > 3);
    }

    /** A -3 dBFS 1 kHz tone, opposite in each ear: Wide pushes it far past full scale, and must only turn it down. */
    @Test
    public void wideTurnsLoudPeaksDownWithoutDistortingThem() throws Exception {
        MeeTuneEq.setPlaying(true);
        MeeTuneSpatial.setWide(true);
        float[] in = new float[FRAMES * 2];
        for (int f = 0; f < FRAMES; f++) {
            in[f * 2] = 0.708f * (float) Math.sin(2 * Math.PI * 1_000 * f / 48_000.0);
            in[f * 2 + 1] = -in[f * 2];
        }
        float[] out = run(in);
        double re = 0;
        double im = 0;
        double power = 0;
        int n = FRAMES / 2; // the second half, a whole number of cycles
        for (int f = FRAMES / 2; f < FRAMES; f++) {
            float x = out[f * 2];
            re += x * Math.cos(2 * Math.PI * 1_000 * f / 48_000.0);
            im += x * Math.sin(2 * Math.PI * 1_000 * f / 48_000.0);
            power += x * x;
            assertTrue("sample " + x, Math.abs(x) < 1f);
        }
        double fundamental = 2 * (re * re + im * im) / n;
        double thd = Math.sqrt(Math.max(0, power - fundamental) / fundamental);
        assertTrue("distortion " + thd * 100 + " %", thd < 0.01);
    }

    @Test
    public void cinemaOnFullScaleSoundNeverClips() throws Exception {
        MeeTuneEq.setPlaying(true);
        MeeTuneSpatial.setAmount(1.3f);
        MeeTuneSpatial.setBass(1f);
        float[] out = run(loudStereo());
        for (int i = 0; i < out.length; i++) {
            assertTrue("sample " + i + " = " + out[i], Math.abs(out[i]) < 1f);
        }
    }

    @Test
    public void theHeadModelKeepsACentredSongCentredAndAsLoud() throws Exception {
        MeeTuneEq.setPlaying(true);
        MeeTuneSpatial.setAmount(1f);
        float[] in = new float[FRAMES * 2];
        for (int f = 0; f < FRAMES; f++) {
            in[f * 2] = in[f * 2 + 1] = 0.3f * (float) Math.sin(2 * Math.PI * 1_000 * f / 48_000.0);
        }
        float[] out = run(in);
        double inPower = 0;
        double leftPower = 0;
        double rightPower = 0;
        for (int i = FRAMES; i < out.length; i += 2) { // the second half: the glide is done
            inPower += in[i] * in[i];
            leftPower += out[i] * out[i];
            rightPower += out[i + 1] * out[i + 1];
        }
        // The room differs per ear by design, so centred means equally loud, not identical.
        double balance = 10 * Math.log10(leftPower / rightPower);
        double db = 10 * Math.log10(leftPower / inPower);
        assertTrue("balance " + balance + " dB", Math.abs(balance) < 1);
        assertTrue("level " + db + " dB", db > -6 && db < 1);
    }

    @Test
    public void offCopiesTheSoundUntouched() throws Exception {
        MeeTuneEq.setPlaying(true);
        MeeTuneSpatial.setAmount(0f);
        float[] in = loudStereo();
        float[] out = run(in);
        for (int i = 0; i < in.length; i++) {
            assertEquals(in[i], out[i], 0f);
        }
    }

    @Test
    public void strongOnFullScaleSoundNeverClipsAndChangesIt() throws Exception {
        MeeTuneEq.setPlaying(true);
        MeeTuneSpatial.setAmount(1f);
        float[] in = loudStereo();
        float[] out = run(in);
        boolean changed = false;
        for (int i = 0; i < out.length; i++) {
            assertTrue("sample " + i + " = " + out[i], Math.abs(out[i]) < 1f);
            changed |= out[i] != in[i];
        }
        assertTrue(changed);
    }

    @Test
    public void aMeeTubeVideoFollowsItsOwnSetting() throws Exception {
        MeeTuneEq.setPlaying(false);
        MeeTuneSpatial.setAmount(1f); // MeeTune's pick is not the video's
        MeeTuneSpatial.setVideoLevel(MeeTuneSpatial.OFF);
        float[] in = loudStereo();
        float[] out = run(in);
        for (int i = 0; i < in.length; i++) {
            assertEquals(in[i], out[i], 0f);
        }
        MeeTuneSpatial.setVideoLevel(MeeTuneSpatial.WIDE);
        out = run(in);
        boolean changed = false;
        for (int i = 0; i < in.length; i++) {
            assertTrue(Math.abs(out[i]) < 1f);
            changed |= out[i] != in[i];
        }
        assertTrue(changed);
    }

    /** A loud kick in the middle, levelled first: Wide leaves its shape and level alone, no limiter dip. */
    @Test
    public void aLevelledSongKeepsItsBeatsInWide() throws Exception {
        MeeTuneEq.setPlaying(true);
        MeeTuneSpatial.setWide(true);
        com.newtube.mobile.player.BassSwap knob = new com.newtube.mobile.player.BassSwap();
        knob.setTrim(0.5f);
        float[] in = new float[FRAMES * 2];
        for (int f = 0; f < FRAMES; f++) {
            in[f * 2] = in[f * 2 + 1] = (float) Math.sin(2 * Math.PI * 60 * f / 48_000.0);
        }
        float[] out = run(in, knob);
        for (int i = FRAMES; i < out.length; i++) {
            assertEquals(in[i] * 0.5f, out[i], 0.001f);
        }
    }

    /** 8D: a centred tone passes the right ear a quarter lap in and the left at three, as loud all the way round. */
    @Test
    public void orbitGoesRoundTheHeadAtOneLoudness() throws Exception {
        MeeTuneEq.setPlaying(true);
        MeeTuneSpatial.setOrbit(true);
        float[] in = new float[MeeTuneSpatial.LAP_SECONDS * FRAMES * 2];
        for (int f = 0; f < in.length / 2; f++) {
            in[f * 2] = in[f * 2 + 1] = 0.2f * (float) Math.sin(2 * Math.PI * 1_000 * f / 48_000.0);
        }
        float[] out = run(in);
        double inPower = 0.2 * 0.2; // both ears together, a sine's half each
        double[] balance = new double[8];
        for (int eighth = 0; eighth < 8; eighth++) {
            int at = (int) (in.length / 2 * (long) eighth / 8) + (eighth == 0 ? FRAMES / 2 : 0);
            double left = 0;
            double right = 0;
            int n = FRAMES / 10;
            for (int f = at; f < at + n; f++) {
                left += out[f * 2] * out[f * 2];
                right += out[f * 2 + 1] * out[f * 2 + 1];
            }
            balance[eighth] = 10 * Math.log10(right / left);
            double db = 10 * Math.log10((left + right) / n / inPower);
            assertTrue("eighth " + eighth + ": " + db + " dB", Math.abs(db) < 3);
        }
        assertTrue("right " + balance[2] + " dB", balance[2] > 6);
        assertTrue("left " + balance[6] + " dB", balance[6] < -6);
        assertTrue("behind " + balance[4] + " dB", Math.abs(balance[4]) < 2);
    }

    /** Automix's second player takes the song over where its circle is, not at the front. */
    @Test
    public void orbitGoesOnWhereTheOtherPlayerLeftIt() throws Exception {
        MeeTuneEq.setPlaying(true);
        MeeTuneSpatial.setOrbit(true);
        float[] in = new float[FRAMES * 2];
        for (int f = 0; f < FRAMES; f++) {
            in[f * 2] = in[f * 2 + 1] = 0.2f * (float) Math.sin(2 * Math.PI * 1_000 * f / 48_000.0);
        }
        com.newtube.mobile.player.BassSwap knob = new com.newtube.mobile.player.BassSwap();
        knob.setOrbit(MeeTuneSpatial.orbit(MeeTuneSpatial.LAP_SECONDS * 250L)); // a quarter round: on the right
        float[] out = run(in, knob);
        double left = 0;
        double right = 0;
        for (int f = FRAMES / 2; f < FRAMES / 2 + 4_800; f++) {
            left += out[f * 2] * out[f * 2];
            right += out[f * 2 + 1] * out[f * 2 + 1];
        }
        assertTrue("right " + right + " left " + left, right > 4 * left);
    }

    @Test
    public void orbitOnFullScaleSoundNeverClipsAndLeavesVideosAlone() throws Exception {
        MeeTuneEq.setPlaying(true);
        MeeTuneSpatial.setOrbit(true);
        float[] in = new float[MeeTuneSpatial.LAP_SECONDS * FRAMES * 2];
        for (int f = 0; f < in.length / 2; f++) {
            in[f * 2] = in[f * 2 + 1] = (float) Math.sin(2 * Math.PI * 440 * f / 48_000.0);
        }
        for (float sample : run(in)) {
            assertTrue("sample " + sample, Math.abs(sample) <= 1f);
        }
        MeeTuneEq.setPlaying(false);
        float[] video = loudStereo();
        float[] out = run(video);
        for (int i = 0; i < video.length; i++) {
            assertEquals(video[i], out[i], 0f);
        }
    }

    @Test
    public void returningToWideAfterBypassDoesNotReplayOldAudio() throws Exception {
        MeeTuneEq.setPlaying(false);
        MeeTuneSpatial.setVideoLevel(MeeTuneSpatial.WIDE);
        AudioProcessor processor = MeeTuneSpatial.processor();
        processor.configure(new AudioProcessor.AudioFormat(FRAMES, 2, C.ENCODING_PCM_FLOAT));
        processor.flush();
        float[] centred = new float[2 * FRAMES];
        java.util.Arrays.fill(centred, 0.25f);
        process(processor, centred);
        MeeTuneSpatial.setVideoLevel(MeeTuneSpatial.OFF);
        process(processor, centred); // allow the fade to finish
        float[] silence = new float[2 * FRAMES];
        process(processor, silence); // bypass for longer than every delay line
        MeeTuneSpatial.setVideoLevel(MeeTuneSpatial.WIDE);
        assertArrayEquals(silence, process(processor, silence), 0f);
    }

    @Test
    public void videoOffCopiesPcm16Exactly() throws Exception {
        MeeTuneEq.setPlaying(false);
        MeeTuneSpatial.setVideoLevel(MeeTuneSpatial.OFF);
        for (int rate : new int[]{44_100, 48_000}) {
            AudioProcessor processor = MeeTuneSpatial.processor();
            processor.configure(new AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT));
            processor.flush();
            ByteBuffer input = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder());
            input.putShort(Short.MIN_VALUE).putShort(Short.MAX_VALUE).putShort((short) 1).putShort((short) 1);
            input.flip();
            ByteBuffer expected = input.duplicate();
            processor.queueInput(input);
            assertEquals(expected, processor.getOutput());
        }
    }

    @Test
    public void invalidVideoModePreservesStereo() throws Exception {
        MeeTuneEq.setPlaying(false);
        MeeTuneSpatial.setVideoLevel(-1);
        float[] in = loudStereo();
        assertArrayEquals(in, run(in), 0f);
    }

    /** Full-scale, different in each ear: a 440 Hz left and a 3 kHz right. */
    private static float[] loudStereo() {
        float[] pcm = new float[FRAMES * 2];
        for (int f = 0; f < FRAMES; f++) {
            pcm[f * 2] = (float) Math.sin(2 * Math.PI * 440 * f / 48_000.0);
            pcm[f * 2 + 1] = (float) Math.sin(2 * Math.PI * 3_000 * f / 48_000.0);
        }
        return pcm;
    }

    private static float[] run(float[] in) throws Exception {
        return run(in, new com.newtube.mobile.player.BassSwap());
    }

    private static float[] run(float[] in, com.newtube.mobile.player.BassSwap knob) throws Exception {
        AudioProcessor processor = MeeTuneSpatial.processor(knob);
        processor.configure(new AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT));
        processor.flush();
        return process(processor, in);
    }

    private static float[] process(AudioProcessor processor, float[] in) {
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
        assertEquals(in.length, out.length);
        return out;
    }
}
