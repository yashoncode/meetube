package com.newtube.mobile.player;

import androidx.annotation.OptIn;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.SonicAudioProcessor;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor;

import java.nio.ByteBuffer;

/**
 * The stock chain, with the end of the stream told to its tempo processor once instead of on every pass.
 *
 * <p>A speed change drains the chain before it applies. While draining, media3's pipeline signals the end again on
 * each pass, and Sonic can answer each signal with a few more frames (its leftover rounding error, seen with a pitch
 * other than 1). Then the drain never ends: the song stands still until the player is declared stuck, 10 s later.
 */
@OptIn(markerClass = UnstableApi.class)
final class OneEndSonicChain extends DefaultAudioSink.DefaultAudioProcessorChain {
    OneEndSonicChain(AudioProcessor[] processors, SilenceSkippingAudioProcessor silence, SonicAudioProcessor sonic) {
        super(processors, silence, sonic);
        AudioProcessor[] all = super.getAudioProcessors();
        all[all.length - 1] = oneEnd(sonic); // the stock chain keeps Sonic last, and hands out its own array
    }

    static AudioProcessor oneEnd(AudioProcessor processor) {
        return new AudioProcessor() {
            private boolean mEnded;

            @Override
            public void queueEndOfStream() {
                if (mEnded) return;
                mEnded = true;
                processor.queueEndOfStream();
            }

            @Override
            public void flush(StreamMetadata streamMetadata) {
                mEnded = false;
                processor.flush(streamMetadata);
            }

            @Override
            public void reset() {
                mEnded = false;
                processor.reset();
            }

            @Override
            public AudioFormat configure(AudioFormat format) throws UnhandledAudioFormatException {
                return processor.configure(format);
            }

            @Override
            public long getDurationAfterProcessorApplied(long durationUs) {
                return processor.getDurationAfterProcessorApplied(durationUs);
            }

            @Override
            public boolean isActive() {
                return processor.isActive();
            }

            @Override
            public void queueInput(ByteBuffer input) {
                processor.queueInput(input);
            }

            @Override
            public ByteBuffer getOutput() {
                return processor.getOutput();
            }

            @Override
            public boolean isEnded() {
                return processor.isEnded();
            }
        };
    }
}
