package com.newtube.mobile.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.audio.AudioProcessingPipeline;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.audio.SonicAudioProcessor;
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor;

import com.google.common.collect.ImmutableList;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;

/** Automix eases a song back to its own tempo in small speed changes; each one drains the chain, and must end. */
public class OneEndSonicChainTest {
    @Test
    public void everyDrainEnds() throws Exception {
        int stockStuck = 0;
        int stuck = 0;
        for (int seed = 0; seed < 800; seed++) {
            if (!drains(seed, false)) stockStuck++;
            if (!drains(seed, true)) stuck++;
        }
        assertEquals(0, stuck);
        // When this fails after a media3 update, the library fixed it and OneEndSonicChain can go.
        assertTrue("stock Sonic always ends now", stockStuck > 0);
    }

    private static boolean drains(int seed, boolean fixed) throws Exception {
        Random random = new Random(seed);
        SonicAudioProcessor sonic = new SonicAudioProcessor();
        sonic.setSpeed(1 + random.nextFloat() * 0.05f);
        sonic.setPitch(0.97f);
        AudioProcessor[] chain = fixed
                ? new OneEndSonicChain(new AudioProcessor[] {new Copy()}, new SilenceSkippingAudioProcessor(), sonic).getAudioProcessors()
                : new AudioProcessor[] {new Copy(), sonic};
        AudioProcessingPipeline pipeline = new AudioProcessingPipeline(ImmutableList.copyOf(chain));
        pipeline.configure(new AudioProcessor.AudioFormat(48_000, 2, 2));
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT);
        ByteBuffer song = ByteBuffer.allocateDirect((2000 + random.nextInt(6000)) * 4).order(ByteOrder.nativeOrder());
        for (double phase = 0; song.hasRemaining(); ) {
            short sample = (short) (8000 * Math.sin(phase += 0.05) + random.nextInt(1000));
            song.putShort(sample).putShort(sample);
        }
        song.flip();
        while (song.hasRemaining()) {
            pipeline.queueInput(song);
            while (takeOutput(pipeline)) { /* played */ }
        }
        pipeline.queueEndOfStream();
        for (int pass = 0; pass < 1000 && !pipeline.isEnded(); pass++) takeOutput(pipeline);
        return pipeline.isEnded();
    }

    /** Stands for the app's own processors: the pipeline repeats the end only to what comes after the first. */
    private static final class Copy extends BaseAudioProcessor {
        @Override
        protected AudioFormat onConfigure(AudioFormat format) {
            return format;
        }

        @Override
        public void queueInput(ByteBuffer input) {
            if (input.hasRemaining()) replaceOutputBuffer(input.remaining()).put(input).flip();
        }
    }

    private static boolean takeOutput(AudioProcessingPipeline pipeline) {
        ByteBuffer output = pipeline.getOutput();
        boolean any = output.hasRemaining();
        output.position(output.limit());
        return any;
    }
}
