package com.newtube.mobile.ui.meetune;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;

import com.newtube.mobile.player.BassSwap;

import java.nio.ByteBuffer;

/**
 * MEETUNE: Enhance sound, off by default, MeeTune songs only: an equalizer that sets itself for each song.
 * It measures the bass, middle and treble of the first minute heard, then keeps that setting to the end, so
 * a quiet part is not retuned. Treble well under what most records have is lifted by up to 5 dB, with a
 * little new harmonic air made from the upper middle where compression cut the top off; weak bass is lifted
 * by up to 4 dB; boomy bass and harsh treble come down by up to 3 dB. A balanced song plays as it is. It
 * never touches the user's own equalizer.
 *
 * <p>First in the chain, so it judges the song and not the user's equalizer, and before Wide's level
 * matching. Its room for the lift is one slow level: the song's own peaks stay as high as they were, so no
 * later limiter works harder. Off, or a video: an untouched copy. Bit-perfect USB output skips it.
 */
public final class MeeTuneEnhance {
    /** Treble and bass against the middle, dB: a lift starts below these, half a dB for each dB missing. */
    private static final double DULL_DB = -18;
    private static final double THIN_DB = -7;
    private static final double MAX_TREBLE_DB = 5;
    private static final double MAX_BASS_DB = 4;
    /** And over these they are too much: a cut, again half a dB for each dB. */
    private static final double HARSH_DB = -8;
    private static final double BOOMY_DB = 6;
    private static final double MAX_CUT_DB = 3;
    /** Seconds of sound until the setting counts in full, and until it is final. */
    private static final double SURE_SECONDS = 8;
    private static final double HEARD_SECONDS = 60;
    /** How much of the lifted treble is new harmonics. */
    private static final double AIR = 0.4;
    /** Peaks under this have room above them: a quiet song is not turned down for its lift. */
    private static final double ROOM = 0.5;

    private static volatile boolean sOn;
    @Nullable private static Context sContext;

    private MeeTuneEnhance() {
    }

    public static AudioProcessor processor(Context context, BassSwap knob) {
        sContext = context.getApplicationContext();
        sOn = isEnabled(context);
        return new Processor(knob);
    }

    /** A processor with no settings read (tests). */
    static AudioProcessor processor(boolean on) {
        sOn = on;
        return new Processor(new BassSwap());
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences("meetune", Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean("enhance", false);
    }

    /** The switch, heard at once. */
    public static void setEnabled(Context context, boolean on) {
        prefs(context).edit().putBoolean("enhance", on).apply();
        sOn = on;
    }

    private static final class Processor extends BaseAudioProcessor {
        private final BassSwap mKnob;
        private boolean mConfigured;
        private boolean mFloat;
        private boolean mBitPerfect;
        /** The switch, 0..1, gliding over ~50 ms. */
        private double mOn;
        private double mGlide;
        /** What is added now, 0 = nothing, gliding to the goals over ~2 s. */
        private double mTreble;
        private double mBass;
        private double mTrebleGoal;
        private double mBassGoal;
        private double mSlow;
        /** The song's peak, falling over ~8 s, and the level that keeps the lifted sound under it. */
        private double mPeak;
        private double mLevel = 1;
        private double mRelease;
        private double mLowCoef;
        private double mUpperCoef;
        private double mEnvelopeCoef;
        /** The 5 kHz Butterworth high-pass: b0 (b1 = -2 b0, b2 = b0), a1, a2. */
        private double mB0;
        private double mA1;
        private double mA2;
        /** Per channel: the low end, the upper middle's low side and envelope, two high-passes of x1 x2 y1 y2. */
        private static final int STATE = 11;
        private double[] mState = new double[0];
        private double[] mDry = new double[0];
        private double[] mWet = new double[0];
        /** Power in the 20 ms being measured, and in all of the song heard so far. */
        private int mBlock;
        private int mFrames;
        private int mBlocks;
        private double mLowSum;
        private double mMidSum;
        private double mHighSum;
        private double mLowPower;
        private double mMidPower;
        private double mHighPower;

        Processor(BassSwap knob) {
            mKnob = knob;
        }

        @Override
        protected AudioFormat onConfigure(AudioFormat format) {
            if (format.channelCount > 2
                    || format.encoding != C.ENCODING_PCM_16BIT && format.encoding != C.ENCODING_PCM_FLOAT) {
                return AudioFormat.NOT_SET; // inactive: passes through untouched
            }
            mConfigured = true;
            return format;
        }

        @Override
        protected void onFlush() {
            // A flush on the same stream (every speed change) keeps the filters and the lift, or each one clicks.
            if (!mConfigured) return;
            mConfigured = false;
            int rate = inputAudioFormat.sampleRate;
            mFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT;
            mBitPerfect = sContext != null && MeeTuneBitPerfect.isActive(sContext); // decided per song, as the DAC is
            mGlide = 1 - Math.exp(-1 / (0.05 * rate));
            mSlow = 1 - Math.exp(-1 / (2.0 * rate));
            mRelease = 1 - Math.exp(-1 / (8.0 * rate));
            mLowCoef = Math.exp(-2 * Math.PI * 120 / rate);
            mUpperCoef = Math.exp(-2 * Math.PI * 3500 / rate);
            mEnvelopeCoef = Math.exp(-1 / (0.01 * rate));
            double w = Math.tan(Math.PI * Math.min(5000, rate * 0.45) / rate);
            double q = Math.sqrt(0.5);
            mB0 = 1 / (1 + w / q + w * w);
            mA1 = 2 * (w * w - 1) * mB0;
            mA2 = (1 - w / q + w * w) * mB0;
            mBlock = Math.max(1, rate / 50);
            int channels = inputAudioFormat.channelCount;
            mState = new double[channels * STATE];
            mDry = new double[channels];
            mWet = new double[channels];
            clear();
            // After a seek, or on the crossfade's second player, the song goes on with the lift it had.
            mTreble = mTrebleGoal = mKnob.getTreble();
            mBass = mBassGoal = mKnob.getBass();
            mLevel = mKnob.getLevel();
            double[] heard = mKnob.getHeard();
            if (heard != null) {
                mLowPower = heard[0];
                mMidPower = heard[1];
                mHighPower = heard[2];
                mBlocks = (int) heard[3];
                aim();
            }
            mOn = wanted() ? 1 : 0;
        }

        @Override
        protected void onReset() {
            mOn = 0;
            clear();
        }

        private boolean wanted() {
            return sOn && !mBitPerfect && MeeTuneEq.isPlaying();
        }

        /** As if nothing was heard yet. */
        private void clear() {
            java.util.Arrays.fill(mState, 0);
            mTreble = mBass = mTrebleGoal = mBassGoal = mPeak = 0;
            mLevel = 1;
            mFrames = mBlocks = 0;
            mLowSum = mMidSum = mHighSum = mLowPower = mMidPower = mHighPower = 0;
        }

        @Override
        public void queueInput(ByteBuffer input) {
            int size = input.remaining();
            if (size == 0) return;
            ByteBuffer output = replaceOutputBuffer(size);
            boolean on = wanted();
            if (!on && mOn < 1e-4) {
                if (mOn > 0) {
                    mOn = 0;
                    clear();
                    mKnob.setEnhance(0, 0, 1);
                }
                output.put(input);
                output.flip();
                return;
            }
            double goal = on ? 1 : 0;
            int channels = mDry.length;
            int frameBytes = channels * (mFloat ? 4 : 2);
            while (input.remaining() >= frameBytes) {
                mOn += (goal - mOn) * mGlide;
                mTreble = glide(mTreble, mTrebleGoal);
                mBass = glide(mBass, mBassGoal);
                double dryPeak = 0;
                double wetPeak = 0;
                for (int c = 0; c < channels; c++) {
                    double x = mFloat ? input.getFloat() : input.getShort() / 32768.0;
                    int s = c * STATE;
                    double low = mState[s] = x + (mState[s] - x) * mLowCoef;
                    double high = highPass(s + 3, x);
                    mLowSum += low * low;
                    mMidSum += (x - low) * (x - low);
                    mHighSum += high * high;

                    // Squaring the upper middle makes its octave above; over its envelope, so it stays in proportion.
                    mState[s + 1] = x + (mState[s + 1] - x) * mUpperCoef;
                    double upper = x - mState[s + 1];
                    double envelope = mState[s + 2] = Math.max(Math.abs(upper), mState[s + 2] * mEnvelopeCoef);
                    double air = highPass(s + 7, envelope > 1e-6 ? upper * upper / envelope : 0);

                    double y = x + mBass * low + mTreble * (mTreble > 0 ? high + AIR * air : upper); // the steep filter's phase would undo a cut
                    mDry[c] = x;
                    mWet[c] = y;
                    dryPeak = Math.max(dryPeak, Math.abs(x));
                    wetPeak = Math.max(wetPeak, Math.abs(y));
                }
                mPeak = Math.max(dryPeak, mPeak * (1 - mRelease));
                mLevel += (1 - mLevel) * mRelease;
                double ceiling = Math.min(1, Math.max(mPeak, ROOM));
                if (wetPeak * mLevel > ceiling) mLevel = ceiling / wetPeak;
                for (int c = 0; c < channels; c++) {
                    put(output, mDry[c] + (mWet[c] * mLevel - mDry[c]) * mOn);
                }
                if (++mFrames == mBlock) listen(channels);
            }
            output.flip();
            mKnob.setEnhance((float) mTreble, (float) mBass, (float) mLevel);
        }

        private double glide(double now, double goal) {
            return Math.abs(goal - now) < 1e-4 ? goal : now + (goal - now) * mSlow;
        }

        /** The last 20 ms into the averages, and what they ask for. Silence says nothing about a song. */
        private void listen(int channels) {
            if (mBlocks > 0 && mKnob.getHeard() == null) { // the next song, with no flush between them
                mBlocks = 0;
                mLowPower = mMidPower = mHighPower = 0;
            }
            if (mBlocks < HEARD_SECONDS * 50 && mMidSum > 1e-6 * mFrames * channels) {
                mLowPower += mLowSum;
                mMidPower += mMidSum;
                mHighPower += mHighSum;
                mBlocks++;
                aim();
                mKnob.setHeard(new double[] {mLowPower, mMidPower, mHighPower, mBlocks});
            }
            mFrames = 0;
            mLowSum = mMidSum = mHighSum = 0;
        }

        private void aim() {
            double sure = Math.min(1, mBlocks / (SURE_SECONDS * 50));
            mTrebleGoal = share(mHighPower / mMidPower, DULL_DB, MAX_TREBLE_DB, HARSH_DB, sure);
            mBassGoal = share(mLowPower / mMidPower, THIN_DB, MAX_BASS_DB, BOOMY_DB, sure);
        }

        /** The share of a band to add (or, below 0, take away) so one out of its range comes half way back. */
        private static double share(double ratio, double fromDb, double maxDb, double toDb, double sure) {
            double at = 10 * Math.log10(ratio + 1e-9);
            double db = at < fromDb ? Math.min(maxDb, (fromDb - at) / 2)
                    : at > toDb ? -Math.min(MAX_CUT_DB, (at - toDb) / 2) : 0;
            return db == 0 ? 0 : Math.pow(10, db * sure / 20) - 1;
        }

        private double highPass(int s, double x) {
            double[] z = mState;
            double y = mB0 * (x - 2 * z[s] + z[s + 1]) - mA1 * z[s + 2] - mA2 * z[s + 3];
            z[s + 1] = z[s];
            z[s] = x;
            z[s + 3] = z[s + 2];
            z[s + 2] = y;
            return y;
        }

        private void put(ByteBuffer output, double sample) {
            if (mFloat) {
                output.putFloat((float) sample);
            } else {
                output.putShort((short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(sample * 32768.0))));
            }
        }
    }
}
