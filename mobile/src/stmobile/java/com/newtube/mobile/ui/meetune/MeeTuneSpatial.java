package com.newtube.mobile.ui.meetune;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Build;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;

import com.newtube.mobile.player.BassSwap;

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * MEETUNE(issue #262): Spatial sound for MeeTune songs on headphones, in software so it works on any
 * phone. All on stereo: the stereo image is widened above ~200 Hz (the bass stays in the middle), a
 * head model (MIT KEMAR, {@link MeeTuneHrtf}) plays it as two speakers in front of you rather than
 * inside your head, and a few early reflections that differ per ear give it a room. Cinema adds a
 * deeper bass. Loudness is kept level with the dry sound and peaks are softly held, and changes glide
 * in over ~50 ms so switching never clicks. Off: an untouched copy. MeeTube videos get the same
 * sound from their own setting (Settings > Audio preferences), off by default.
 *
 * <p>Wide (the default for songs) is Auris's simpler, brighter trick instead of the head model: the stereo
 * difference times 2.5 and a dulled 15 ms crossfeed from the other ear, at 0.82 to make room.
 * That is for MeeTube videos. A MeeTune song gets a cleaner one: the difference times 1.8 above
 * ~200 Hz only, the middle and the bass as recorded, and its level matching ({@link BassSwap#setTrim})
 * done first, so the peak limiter has room and the beats keep their punch.
 *
 * <p>8D (issue #835, songs only): the song circles your head once every {@link #LAP_SECONDS} s. Its left and right
 * are two sources 70 degrees apart that go round together, louder in the ear they pass and duller behind you;
 * the bass stays in the middle and the room stands still, which is what makes the rest seem to move.
 *
 * <p>Head tracking (Android 13+): when it is on and the phone's own spatial audio would take this
 * song, the song is handed over as 5.1 (the room in the back channels) and Android renders it for the
 * ears and follows the head, so the head model is skipped. Decided when a song's audio starts.
 */
public final class MeeTuneSpatial {
    public static final int OFF = 0;
    public static final int LIGHT = 1;
    public static final int STRONG = 2;
    public static final int CINEMA = 3;
    public static final int WIDE = 4;
    /** 8D: MeeTune's songs only, MeeTube's own list ends at Wide. */
    static final int ORBIT = 5;
    private static final float[] AMOUNTS = {0f, 0.5f, 1f, 1.3f, 0f, 0f};
    private static final float[] BASS = {0f, 0f, 0f, 1f, 0f, 0f};
    static final int LAP_SECONDS = 10;
    /** How much wider the stereo gets: a song's Wide, and the head model's modes per amount. */
    private static final float SONG_WIDE = 1.8f;
    private static final float WIDER = 0.9f;

    /** The wanted amount, 0..1.3, and bass, 0..1, read on the audio thread. */
    private static volatile float sAmount = -1f;
    private static volatile float sBass;
    private static volatile boolean sWide;
    private static volatile boolean sOrbit;
    private static volatile boolean sHeadTracking;
    /** The same three for MeeTube videos, from MeeTube's own Spatial sound setting. */
    private static volatile float sVideoAmount;
    private static volatile float sVideoBass;
    private static volatile boolean sVideoWide;
    private static Context sContext;

    private MeeTuneSpatial() {
    }

    public static AudioProcessor processor(Context context, BassSwap knob) {
        if (sAmount < 0f) {
            int level = level(context);
            sAmount = AMOUNTS[level];
            sBass = BASS[level];
            sWide = level == WIDE;
            sOrbit = level == ORBIT;
            sHeadTracking = headTracking(context);
            setVideoLevel(com.newtube.mobile.player.AudioPreferences.getSpatialLevel(context));
        }
        sContext = context.getApplicationContext();
        return new Processor(knob);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences("meetune", Context.MODE_PRIVATE);
    }

    static int level(Context context) {
        int level = prefs(context).getInt("spatial", WIDE);
        return level >= OFF && level <= ORBIT ? level : WIDE;
    }

    /** A mode's stereo width for songs (1 as recorded), room (0..1) and bass (0..1), for its picture. */
    static float width(int level) {
        return level == WIDE ? SONG_WIDE : 1f + WIDER * AMOUNTS[level];
    }

    static float room(int level) {
        return AMOUNTS[level] / AMOUNTS[CINEMA];
    }

    static float bass(int level) {
        return BASS[level];
    }

    /** How far round 8D goes in {@code ms}, in radians. */
    public static double orbit(long ms) {
        return 2 * Math.PI * ms / 1000 / LAP_SECONDS;
    }

    /** Songs play in Wide or 8D, whose louder peaks need the limiter's room. */
    public static boolean isWide(Context context) {
        return level(context) >= WIDE;
    }

    static void setLevel(Context context, int level) {
        prefs(context).edit().putInt("spatial", level).apply();
        sBass = BASS[level];
        sWide = level == WIDE;
        sOrbit = level == ORBIT;
        setAmount(AMOUNTS[level]);
    }

    /** MeeTube videos' level (AudioPreferences keeps it). */
    public static void setVideoLevel(int level) {
        if (level < OFF || level > WIDE) level = OFF;
        sVideoBass = BASS[level];
        sVideoWide = level == WIDE;
        sVideoAmount = AMOUNTS[level];
    }

    static void setWide(boolean on) {
        sWide = on;
    }

    static void setOrbit(boolean on) {
        sOrbit = on;
    }

    static void setAmount(float amount) {
        sAmount = amount;
    }

    static void setBass(float bass) {
        sBass = bass;
    }

    static boolean headTracking(Context context) {
        return prefs(context).getBoolean("head_tracking", false);
    }

    static void setHeadTracking(Context context, boolean on) {
        prefs(context).edit().putBoolean("head_tracking", on).apply();
        sHeadTracking = on;
    }

    /** The phone's spatial audio is on and would take 5.1 at this rate on the current output. */
    static boolean systemSpatializes(Context context, int rate) {
        if (Build.VERSION.SDK_INT < 33 || context == null) {
            return false;
        }
        try {
            android.media.Spatializer spatializer =
                    ((AudioManager) context.getSystemService(Context.AUDIO_SERVICE)).getSpatializer();
            return spatializer.getImmersiveAudioLevel() != android.media.Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE
                    && spatializer.isAvailable() && spatializer.isEnabled()
                    && spatializer.canBeSpatialized(new android.media.AudioAttributes.Builder()
                                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build(),
                            new android.media.AudioFormat.Builder()
                                    .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                                    .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_5POINT1)
                                    .setSampleRate(rate).build());
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** A processor with no settings read (tests). */
    static AudioProcessor processor() {
        return processor(new BassSwap());
    }

    static AudioProcessor processor(BassSwap knob) {
        return new Processor(knob);
    }

    private static final class Processor extends BaseAudioProcessor {
        private static final float[] TAPS_L_MS = {8.3f, 14.9f, 22.1f, 33.7f};
        private static final float[] TAPS_R_MS = {10.1f, 17.3f, 26.9f, 38.9f};
        private static final float[] TAP_GAINS = {0.30f, 0.22f, 0.16f, 0.11f};
        /** Cinema's bass: +5 dB below ~110 Hz. */
        private static final float BASS_GAIN = 0.78f;
        /** 8D: its two sources' half angle, how far a source leaves the far ear, its loudness and its room. */
        private static final float APART_SIN = (float) Math.sin(Math.toRadians(35));
        private static final float APART_COS = (float) Math.cos(Math.toRadians(35));
        private static final float ORBIT_PAN = 0.95f;
        private static final float ORBIT_GAIN = 0.8f;
        private static final float ORBIT_ROOM = 0.5f;

        private final BassSwap mKnob;
        /** The song's level matching, gliding to the knob's. */
        private float mTrim = 1f;
        /** 1: a MeeTune song's Wide, 0: a video's. */
        private float mSong;
        /** The bass of the stereo difference, which a song's Wide leaves alone. */
        private float mWideLow;
        private boolean mFloat;
        private boolean mConfigured;
        private boolean mHasHistory;
        /** Hand Android 5.1 for its spatial audio (head tracking) instead of rendering for the ears here. */
        private boolean mSurround;
        private boolean mPendingSurround;
        private float mWet;
        private float mBassWet;
        private float mWideWet;
        private float mOrbitWet;
        /** Where 8D's circle is, as the sine and cosine of its angle: front, right, behind, left. */
        private double mOrbitSin;
        private double mOrbitCos = 1;
        private double mStepSin;
        private double mStepCos = 1;
        private float mOrbitLowL;
        private float mOrbitLowR;
        private float mOrbitDullL;
        private float mOrbitDullR;
        /** Wide's crossfeed: the last 15 ms of each ear, and the dulled copy of the other one. */
        private float[] mDelayL = new float[1];
        private float[] mDelayR = new float[1];
        private int mDelayPos;
        private float mFeedL;
        private float mFeedR;
        /** Wide's peak control: one gain for both ears, so loud peaks dip in level instead of bending the wave. */
        private float mLimit = 1f;
        private int mHold;
        private int mHoldSamples;
        private float mRelease;
        private float mGlide;
        private float mBassCoef;
        private float mLowCoef;
        private float mRoomCoef;
        private float mSideLow;
        private float mBassLow;
        private float mRoomLow;
        /** The head model, and its mid and side inputs, each written twice so a window never wraps. */
        private float[] mMidTaps = MeeTuneHrtf.MID_48000;
        private float[] mSideTaps = MeeTuneHrtf.SIDE_48000;
        private float[] mMidRing = new float[2];
        private float[] mSideRing = new float[2];
        private int mRingPos;
        /** The room's mono feed, long enough for the latest tap. */
        private float[] mHistory = new float[1];
        private int mHistoryPos;
        private int[] mTapsL = new int[0];
        private int[] mTapsR = new int[0];

        Processor(BassSwap knob) {
            mKnob = knob;
        }

        @Override
        protected AudioFormat onConfigure(AudioFormat format) {
            if (format.channelCount != 2
                    || format.encoding != C.ENCODING_PCM_16BIT && format.encoding != C.ENCODING_PCM_FLOAT) {
                return AudioFormat.NOT_SET; // inactive: passes through untouched
            }
            // ponytail: decided per song; turning head tracking or earbuds on mid-song applies from the next one.
            mPendingSurround = sHeadTracking && MeeTuneEq.isPlaying()
                    && systemSpatializes(sContext, format.sampleRate);
            mConfigured = true;
            return mPendingSurround ? new AudioFormat(format.sampleRate, 6, format.encoding) : format;
        }

        @Override
        protected void onFlush() {
            // Media3 flushes on every speed change (Automix nudges it ~5x/s): a flush on the same stream
            // keeps the delay lines, filters and peak gain, or each one is a click and a level jump.
            if (!mConfigured) return;
            mConfigured = false;
            int rate = inputAudioFormat.sampleRate;
            mFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT;
            mSurround = mPendingSurround; // the new format is in force from here
            mGlide = 1f - (float) Math.exp(-1.0 / (0.05 * rate));
            mBassCoef = onePole(rate, 200);
            mLowCoef = onePole(rate, 110);
            mRoomCoef = onePole(rate, 4000);
            mMidTaps = rate == 44100 ? MeeTuneHrtf.MID_44100 : MeeTuneHrtf.MID_48000;
            mSideTaps = rate == 44100 ? MeeTuneHrtf.SIDE_44100 : MeeTuneHrtf.SIDE_48000;
            mMidRing = new float[2 * mMidTaps.length];
            mSideRing = new float[2 * mSideTaps.length];
            mRingPos = 0;
            mTapsL = samples(TAPS_L_MS, rate);
            mTapsR = samples(TAPS_R_MS, rate);
            mHistory = new float[samples(TAPS_R_MS, rate)[TAPS_R_MS.length - 1] + 1];
            mHistoryPos = 0;
            mSideLow = mBassLow = mRoomLow = mWideLow = 0f;
            mTrim = mKnob.getTrim(); // a new song starts at its own level
            mOrbitSin = Math.sin(mKnob.getOrbit());
            mOrbitCos = Math.cos(mKnob.getOrbit());
            mSong = MeeTuneEq.isPlaying() ? 1f : 0f;
            mDelayL = new float[Math.max(1, Math.round(0.015f * rate))];
            mDelayR = new float[mDelayL.length];
            mDelayPos = 0;
            mFeedL = mFeedR = 0f;
            mStepSin = Math.sin(2 * Math.PI / (LAP_SECONDS * (double) rate));
            mStepCos = Math.cos(2 * Math.PI / (LAP_SECONDS * (double) rate));
            mOrbitLowL = mOrbitLowR = mOrbitDullL = mOrbitDullR = 0f;
            mLimit = 1f;
            mHold = 0;
            mHoldSamples = Math.round(0.03f * rate); // longer than a 40 Hz cycle, so a steady tone gets no ripple
            mRelease = 1f - (float) Math.exp(-1.0 / (0.15 * rate));
        }

        @Override
        protected void onReset() {
            mWet = 0f;
            mBassWet = 0f;
            mWideWet = 0f;
            mOrbitWet = 0f;
            mKnob.setOrbit(0); // the next one starts in front
            mSurround = mPendingSurround = false;
        }

        private static float onePole(int rate, double hz) {
            return (float) Math.exp(-2.0 * Math.PI * hz / rate);
        }

        private static int[] samples(float[] ms, int rate) {
            int[] out = new int[ms.length];
            for (int i = 0; i < ms.length; i++) {
                out[i] = Math.round(ms[i] / 1000f * rate);
            }
            return out;
        }

        // Bypass stops advancing the delay lines. Drop their contents once, after the
        // fade, so switching back on cannot replay samples from before the bypass.
        private void clearHistory() {
            if (!mHasHistory) return;
            mHasHistory = false;
            Arrays.fill(mDelayL, 0f);
            Arrays.fill(mDelayR, 0f);
            Arrays.fill(mMidRing, 0f);
            Arrays.fill(mSideRing, 0f);
            Arrays.fill(mHistory, 0f);
            mFeedL = mFeedR = mWideLow = 0f;
            mSideLow = mBassLow = mRoomLow = 0f;
            mOrbitLowL = mOrbitLowR = mOrbitDullL = mOrbitDullR = 0f;
            mLimit = 1f;
            mHold = 0;
        }

        @Override
        public void queueInput(ByteBuffer input) {
            int size = input.remaining();
            if (size == 0) {
                return;
            }
            int frameBytes = mFloat ? 8 : 4;
            ByteBuffer output = replaceOutputBuffer(mSurround ? size / frameBytes * frameBytes * 3 : size);
            boolean music = MeeTuneEq.isPlaying();
            float goal = Math.max(0f, music ? sAmount : sVideoAmount);
            float bassGoal = music ? sBass : sVideoBass;
            float trim = mKnob.getTrim();
            if (Math.abs(mTrim - trim) < 1e-4f) mTrim = trim;
            float songGoal = music ? 1f : 0f;
            float wideGoal = (music ? sWide : sVideoWide) ? 1f : 0f;
            float orbitGoal = music && sOrbit ? 1f : 0f;
            double lap = Math.hypot(mOrbitSin, mOrbitCos); // the steps' rounding, taken out
            mOrbitSin /= lap;
            mOrbitCos /= lap;
            mKnob.setOrbit(Math.atan2(mOrbitSin, mOrbitCos));
            if (goal == 0f && mWet < 1e-4f && bassGoal == 0f && mBassWet < 1e-4f
                    && wideGoal == 0f && mWideWet < 1e-4f
                    && orbitGoal == 0f && mOrbitWet < 1e-4f && trim == 1f && mTrim == 1f) {
                clearHistory();
                mWet = 0f;
                mBassWet = 0f;
                mWideWet = 0f;
                mOrbitWet = 0f;
                if (!mSurround) {
                    output.put(input);
                } else {
                    while (input.remaining() >= frameBytes) { // the song as front left and right
                        float l = read(input);
                        float r = read(input);
                        put(output, l);
                        put(output, r);
                        put(output, 0f);
                        put(output, 0f);
                        put(output, 0f);
                        put(output, 0f);
                    }
                }
                output.flip();
                return;
            }
            mHasHistory = true;
            int taps = mMidTaps.length;
            while (input.remaining() >= frameBytes) {
                mWet += (goal - mWet) * mGlide;
                mBassWet += (bassGoal - mBassWet) * mGlide;
                float w = mWet;
                mTrim += (trim - mTrim) * mGlide;
                mSong += (songGoal - mSong) * mGlide;
                float l = read(input) * mTrim;
                float r = read(input) * mTrim;

                // Wide: a video's stereo difference x2.5, plus 0.2 of the other ear 15 ms late and dulled;
                // a song's x1.8 above the bass.
                mWideWet += (wideGoal - mWideWet) * mGlide;
                mFeedL += 0.3f * (mDelayR[mDelayPos] - mFeedL);
                mFeedR += 0.3f * (mDelayL[mDelayPos] - mFeedR);
                mDelayL[mDelayPos] = l;
                mDelayR[mDelayPos] = r;
                mDelayPos = mDelayPos + 1 == mDelayL.length ? 0 : mDelayPos + 1;
                float diff = (l - r) * 0.5f;
                mWideLow = diff + (mWideLow - diff) * mBassCoef;
                if (mWideWet > 0f) {
                    float m = (l + r) * 0.5f;
                    float s = diff * 2.5f;
                    float songSide = mWideLow + (diff - mWideLow) * SONG_WIDE;
                    float wideL = (m + s + 0.2f * mFeedL) * 0.82f;
                    float wideR = (m - s + 0.2f * mFeedR) * 0.82f;
                    wideL += (m + songSide - wideL) * mSong;
                    wideR += (m - songSide - wideR) * mSong;
                    l += (wideL - l) * mWideWet;
                    r += (wideR - r) * mWideWet;
                }

                // 8D: left and right go round you.
                mOrbitWet += (orbitGoal - mOrbitWet) * mGlide;
                if (mOrbitWet > 0f) {
                    double sin = mOrbitSin * mStepCos + mOrbitCos * mStepSin;
                    mOrbitCos = mOrbitCos * mStepCos - mOrbitSin * mStepSin;
                    mOrbitSin = sin;
                    mOrbitLowL = l + (mOrbitLowL - l) * mBassCoef;
                    mOrbitLowR = r + (mOrbitLowR - r) * mBassCoef;
                    float a = l - mOrbitLowL;
                    float b = r - mOrbitLowR;
                    mOrbitDullL = a + (mOrbitDullL - a) * mRoomCoef;
                    mOrbitDullR = b + (mOrbitDullR - b) * mRoomCoef;
                    float os = (float) mOrbitSin;
                    float oc = (float) mOrbitCos;
                    // ponytail: level and tone only; a delay between the ears (0.6 ms) would place it sharper.
                    a += (mOrbitDullL - a) * 0.6f * Math.max(0f, -(oc * APART_COS + os * APART_SIN));
                    b += (mOrbitDullR - b) * 0.6f * Math.max(0f, -(oc * APART_COS - os * APART_SIN));
                    float panA = ORBIT_PAN * (os * APART_COS - oc * APART_SIN); // -1 left .. 1 right
                    float panB = ORBIT_PAN * (os * APART_COS + oc * APART_SIN);
                    float orbitL = mOrbitLowL + ORBIT_GAIN * (a * root(1f - panA) + b * root(1f - panB));
                    float orbitR = mOrbitLowR + ORBIT_GAIN * (a * root(1f + panA) + b * root(1f + panB));
                    l += (orbitL - l) * mOrbitWet;
                    r += (orbitR - r) * mOrbitWet;
                }

                // Wider above the bass.
                float mid = (l + r) * 0.5f;
                float side = (l - r) * 0.5f;
                mSideLow = side + (mSideLow - side) * mBassCoef;
                float wide = mSideLow + (side - mSideLow) * (1f + WIDER * w);

                // The head model: two speakers at +-30 degrees, on mid and side.
                mMidRing[mRingPos] = mMidRing[mRingPos + taps] = mid;
                mSideRing[mRingPos] = mSideRing[mRingPos + taps] = wide;
                float head = mSurround ? 0f : Math.min(1f, 2f * w);
                if (head > 0f) {
                    float hm = 0f;
                    float hs = 0f;
                    for (int k = 0, i = mRingPos + taps; k < taps; k++, i--) {
                        hm += mMidTaps[k] * mMidRing[i];
                        hs += mSideTaps[k] * mSideRing[i];
                    }
                    mid += (hm - mid) * head;
                    wide += (hs - wide) * head;
                }
                mRingPos = mRingPos + 1 == taps ? 0 : mRingPos + 1;

                // Cinema: a deeper bass, in the middle.
                mBassLow = mid + (mBassLow - mid) * mLowCoef;
                mid += mBassLow * BASS_GAIN * mBassWet;

                // A small room: different early reflections in each ear.
                mRoomLow = mid + (mRoomLow - mid) * mRoomCoef;
                mHistory[mHistoryPos] = mRoomLow;
                float roomL = 0f;
                float roomR = 0f;
                for (int t = 0; t < TAP_GAINS.length; t++) {
                    roomL += mHistory[wrap(mHistoryPos - mTapsL[t])] * TAP_GAINS[t];
                    roomR += mHistory[wrap(mHistoryPos - mTapsR[t])] * TAP_GAINS[t];
                }
                mHistoryPos = mHistoryPos + 1 == mHistory.length ? 0 : mHistoryPos + 1;

                w += ORBIT_ROOM * mOrbitWet; // from here on w is only the room
                float level = 1f / (1f + 0.3f * w + 0.3f * mBassWet);
                if (mSurround) { // a centre for the voice, the room behind
                    put(output, soft((mid * 0.65f + wide) * level));
                    put(output, soft((mid * 0.65f - wide) * level));
                    put(output, soft(mid * 0.5f * level));
                    put(output, 0f);
                    put(output, soft(roomL * 0.9f * w * level));
                    put(output, soft(roomR * 0.9f * w * level));
                } else {
                    float outL = (mid + wide + roomL * 0.6f * w) * level;
                    float outR = (mid - wide + roomR * 0.6f * w) * level;
                    // ponytail: no lookahead, so a peak's first sample steps the gain down at once; a 1-2 ms
                    // lookahead delay would smooth that if it is ever heard. 5.1 still uses soft() per channel.
                    float peak = Math.max(Math.abs(outL), Math.abs(outR)) * mLimit;
                    float ceiling = 0.9f + 0.085f * mSong; // a song's peaks stay straight nearly to full scale
                    boolean limited = mWideWet > 0f || mOrbitWet > 0f;
                    if (limited && peak > ceiling) {
                        mLimit *= ceiling / peak;
                        mHold = mHoldSamples;
                    } else if (mHold > 0) {
                        mHold--;
                    } else {
                        mLimit += (1f - mLimit) * mRelease;
                    }
                    float straight = limited ? mSong : 0f;
                    outL *= mLimit;
                    outR *= mLimit;
                    put(output, soft(outL) + (outL - soft(outL)) * straight);
                    put(output, soft(outR) + (outR - soft(outR)) * straight);
                }
            }
            output.flip();
        }

        /** Half of {@code x} as a gain: the two ears' powers always add up to the source's. */
        private static float root(float x) {
            return (float) Math.sqrt(0.5f * x);
        }

        private float read(ByteBuffer input) {
            return mFloat ? input.getFloat() : input.getShort() / 32768f;
        }

        private void put(ByteBuffer output, float sample) {
            if (mFloat) {
                output.putFloat(sample);
            } else {
                output.putShort((short) Math.round(sample * 32767f));
            }
        }

        private int wrap(int index) {
            return index < 0 ? index + mHistory.length : index;
        }

        /** Untouched up to 0.9, then bent so it never passes 1. */
        static float soft(float x) {
            float a = Math.abs(x);
            if (a <= 0.9f) {
                return x;
            }
            float over = a - 0.9f;
            float y = 0.9f + over / (1f + over * 10f);
            return x < 0 ? -y : y;
        }
    }
}
