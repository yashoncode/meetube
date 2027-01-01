package com.newtube.mobile.player;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;

/** Studio only protects peaks. Voice gently trims rumble, adds presence and tames strong sibilants. */
final class ListeningProcessor extends BaseAudioProcessor {
    private final boolean voice;
    private final PeakGuard guard = new PeakGuard();
    private double[] bass, low, high, frame;
    private double bassStep, lowStep, highStep, attack, release, reduction;

    ListeningProcessor(boolean voice) {
        this.voice = voice;
    }

    @Override
    protected AudioFormat onConfigure(AudioFormat format) {
        if (format.channelCount < 1 || (format.encoding != C.ENCODING_PCM_16BIT
                && format.encoding != C.ENCODING_PCM_FLOAT)) return AudioFormat.NOT_SET;
        return format;
    }

    private double step(double hz) {
        return -Math.expm1(-2 * Math.PI * hz / inputAudioFormat.sampleRate);
    }

    @Override
    protected void onFlush() {
        int channels = inputAudioFormat.channelCount;
        frame = new double[channels];
        bass = new double[channels];
        low = new double[channels];
        high = new double[channels];
        bassStep = step(100);
        lowStep = step(1200);
        highStep = step(5200);
        int rate = inputAudioFormat.sampleRate;
        attack = -Math.expm1(-1000.0 / rate);
        release = -Math.expm1(-20.0 / rate);
        guard.configure(rate);
        reduction = 0;
    }

    @Override
    public void queueInput(ByteBuffer input) {
        if (!input.hasRemaining()) return;
        ByteBuffer output = replaceOutputBuffer(input.remaining());
        boolean floats = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT;
        boolean speech = voice && frame.length <= 2 && inputAudioFormat.sampleRate >= 16000;
        while (input.remaining() >= inputAudioFormat.bytesPerFrame) {
            double top = 0;
            double full = 0;
            for (int c = 0; c < frame.length; c++) {
                double x = floats ? input.getFloat() : input.getShort() / 32768.0;
                frame[c] = x;
                if (speech) {
                    bass[c] += bassStep * (x - bass[c]);
                    low[c] += lowStep * (x - low[c]);
                    high[c] += highStep * (x - high[c]);
                    top = Math.max(top, Math.abs(x - high[c]));
                    full = Math.max(full, Math.abs(x));
                }
            }
            if (speech) {
                // Linked detector avoids moving the stereo image on a one-sided consonant.
                double target = Math.min(0.55, Math.max(0, (top - 0.25 * full - 0.025) * 6));
                reduction += (target - reduction) * (target > reduction ? attack : release);
            }
            double peak = 0;
            for (int c = 0; c < frame.length; c++) {
                if (speech) {
                    frame[c] += 0.35 * (high[c] - low[c]) - 0.28 * bass[c]
                            - reduction * (frame[c] - high[c]);
                }
                peak = Math.max(peak, Math.abs(frame[c]));
            }
            double gain = guard.gain(peak);
            for (double sample : frame) {
                if (floats) output.putFloat((float) (sample * gain));
                else output.putShort((short) Math.round(sample * gain * 32768));
            }
        }
        output.flip();
    }
}
