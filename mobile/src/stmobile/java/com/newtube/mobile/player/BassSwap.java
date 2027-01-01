package com.newtube.mobile.player;

import android.media.AudioTimestamp;
import android.media.AudioTrack;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.exoplayer.audio.DefaultAudioSink;

import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * MEETUNE(automix): a DJ mixer's bass knob for one player. {@link #setLowGain} 1 plays the sound as it is;
 * 0 cuts what is under ~200 Hz (kick and bass line: a 24 dB/octave high-pass, about -40 dB at 60 Hz), so two
 * songs' bass never plays at once while Automix blends them. Each audio sink the player's renderers factory
 * builds gets its own {@link #processor}, all following the one knob; a plain copy while it is at 1.
 */
public final class BassSwap {
    private static final double CUTOFF_HZ = 200;

    private volatile float mTarget = 1f;
    private volatile long mRampMs;
    volatile boolean sourceDrc;
    private volatile float mTrim = 1f;

    /**
     * MEETUNE(loudness): the song's level matching, applied by this player's Wide before its peak limiter,
     * so a loud song's beats have room and are not squashed. 1: matched by the player's volume, or not at all.
     */
    public void setTrim(float gain) {
        mTrim = gain;
    }

    public float getTrim() {
        return mTrim;
    }

    private volatile float mTreble;
    private volatile float mBass;
    private volatile float mLevel = 1f;

    /**
     * MEETUNE: the lift Enhance sound has reached on this player's song, kept here so a seek, or the
     * crossfade's second player, goes on from it. 0, 0, 1: none.
     */
    public void setEnhance(float treble, float bass, float level) {
        mTreble = treble;
        mBass = bass;
        mLevel = level;
    }

    public float getTreble() {
        return mTreble;
    }

    public float getBass() {
        return mBass;
    }

    public float getLevel() {
        return mLevel;
    }

    private volatile double mOrbit;

    /** MEETUNE: how far round 8D's circle this player's song is, in radians: the crossfade's second player goes on from it. */
    public void setOrbit(double angle) {
        mOrbit = angle;
    }

    public double getOrbit() {
        return mOrbit;
    }

    private volatile double[] mHeard;

    /** What Enhance sound has heard of this song so far (its own numbers), null for nothing yet. */
    public void setHeard(double[] heard) {
        mHeard = heard;
    }

    public double[] getHeard() {
        return mHeard;
    }

    /** The low end's level, 1 (as is) to 0 (cut), reached over {@code rampMs}. Any thread. */
    public void setLowGain(float gain, long rampMs) {
        mRampMs = Math.max(0, rampMs);
        mTarget = Math.max(0f, Math.min(1f, gain));
    }

    private static final long MAX_AHEAD_MS = 1500;
    private volatile WeakReference<AudioTrack> mTrack = new WeakReference<>(null);

    volatile Runnable routeChanged;

    android.media.AudioDeviceInfo routedDevice() {
        AudioTrack track = mTrack.get();
        return track != null ? track.getRoutedDevice() : null;
    }

    /** The stock provider, remembering the track this player's sound goes to. */
    DefaultAudioSink.AudioTrackProvider trackProvider() {
        return (config, attributes, sessionId, context) -> {
            AudioTrack track = DefaultAudioSink.AudioTrackProvider.DEFAULT.getAudioTrack(config, attributes, sessionId, context);
            mTrack = new WeakReference<>(track);
            android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
            track.addOnRoutingChangedListener((android.media.AudioRouting.OnRoutingChangedListener) router -> {
                if (router != mTrack.get()) return;
                Runnable listener = routeChanged;
                if (listener != null) listener.run();
            }, main);
            return track;
        };
    }

    /**
     * How much of this player's sound the phone has mixed but is not heard yet, in ms: some 600 over Bluetooth.
     * A player's position is what is heard, while its volume, and another player's start, act where the phone
     * mixes. 0 when the phone does not say.
     */
    public long aheadMs() {
        AudioTrack track = mTrack.get();
        AudioTimestamp heard = new AudioTimestamp();
        try {
            if (track == null || !track.getTimestamp(heard)) return 0;
            return aheadMs(track.getPlaybackHeadPosition(), heard.framePosition,
                    System.nanoTime() - heard.nanoTime, track.getSampleRate());
        } catch (IllegalStateException e) {
            return 0; // released meanwhile
        }
    }

    /** {@code heardFrame} was heard {@code agoNs} ago. The head is a counter that wraps at 32 bits. */
    static long aheadMs(int head, long heardFrame, long agoNs, int rate) {
        if (rate <= 0) return 0;
        long ahead = (head - (int) heardFrame) * 1000L / rate - agoNs / 1_000_000;
        return Math.max(0, Math.min(MAX_AHEAD_MS, ahead));
    }

    /** How much of its sound the phone has mixed since this player last started afresh, in ms. */
    public long mixedMs() {
        AudioTrack track = mTrack.get();
        try {
            return track == null ? 0 : (track.getPlaybackHeadPosition() & 0xffffffffL) * 1000 / Math.max(1, track.getSampleRate());
        } catch (IllegalStateException e) {
            return 0;
        }
    }

    AudioProcessor processor() {
        return new Processor();
    }

    private final class Processor extends BaseAudioProcessor {
        private float mGain = 1f;
        /** Two Butterworth high-pass sections share b0 b1 b2 a1 a2. */
        private double[] mCoefficients = new double[5];
        /** Per channel: both sections' x1, x2, y1, y2. */
        private double[] mState = new double[0];

        @Override
        protected AudioFormat onConfigure(AudioFormat format) throws AudioProcessor.UnhandledAudioFormatException {
            if (format.encoding != C.ENCODING_PCM_16BIT && format.encoding != C.ENCODING_PCM_FLOAT) {
                return AudioFormat.NOT_SET; // inactive: passes through untouched
            }
            double w = Math.tan(Math.PI * CUTOFF_HZ / format.sampleRate);
            double q = Math.sqrt(0.5);
            double norm = 1 / (1 + w / q + w * w);
            mCoefficients = new double[] {norm, -2 * norm, norm, 2 * (w * w - 1) * norm, (1 - w / q + w * w) * norm};
            mState = new double[format.channelCount * 8];
            return format;
        }

        @Override
        protected void onFlush() {
            // Kept: Media3 flushes on every speed change (Automix), and a zeroed filter clicks.
            // onConfigure starts a new format from zero.
        }

        @Override
        protected void onReset() {
            mGain = 1f;
            Arrays.fill(mState, 0);
        }

        @Override
        public void queueInput(ByteBuffer input) {
            int size = input.remaining();
            if (size == 0) return;
            ByteBuffer output = replaceOutputBuffer(size);
            float target = mTarget;
            if (mGain == 1f && target == 1f) {
                Arrays.fill(mState, 0); // the next cut starts from rest
                output.put(input);
                output.flip();
                return;
            }
            boolean isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT;
            int channels = inputAudioFormat.channelCount;
            long rampMs = mRampMs;
            float step = rampMs == 0 ? 1f : 1000f / (rampMs * inputAudioFormat.sampleRate);
            double[] c = mCoefficients;
            int channel = 0;
            while (input.hasRemaining()) {
                if (channel == 0 && mGain != target) {
                    mGain = mGain < target ? Math.min(target, mGain + step) : Math.max(target, mGain - step);
                }
                double x = isFloat ? input.getFloat() : input.getShort() / 32768.0;
                double high = x;
                for (int section = 0, s = channel * 8; section < 2; section++, s += 4) {
                    double y = c[0] * high + c[1] * mState[s] + c[2] * mState[s + 1]
                            - c[3] * mState[s + 2] - c[4] * mState[s + 3];
                    mState[s + 1] = mState[s];
                    mState[s] = high;
                    mState[s + 3] = mState[s + 2];
                    mState[s + 2] = y;
                    high = y;
                }
                double sample = mGain * x + (1 - mGain) * high;
                if (isFloat) {
                    output.putFloat((float) sample);
                } else {
                    long pcm = Math.round(sample * 32768.0);
                    output.putShort((short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, pcm)));
                }
                channel = channel + 1 == channels ? 0 : channel + 1;
            }
            output.flip();
        }
    }
}
