package com.newtube.mobile.ui.meetune;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;

import com.liskovsoft.smartyoutubetv2.tv.R;

import java.nio.ByteBuffer;
import java.util.Locale;

/**
 * MEETUNE: MeeTune's own equalizer, for MeeTune songs only (MeeTube's equalizer is MeeTube's and is
 * left alone). Seven bands (60 Hz to 14 kHz) run as biquads in the player's audio sink, so the curve
 * is exact and the same on every phone. Two ways to shape it:
 * <ul>
 *     <li>Dynamic: one point on a pad. Left/right tilts the sound warmer or brighter, down scoops the
 *     middle and up brings it forward; Broad moves wide stretches, Focused only the ends.</li>
 *     <li>Manual: the seven bands one by one, or twelve (32 Hz to 16 kHz), from a preset or your own.</li>
 * </ul>
 * Balance quietens one ear. Off, or a MeeTube video playing: the processor copies the sound untouched.
 *
 * <p>MEETUNE(issue #835): with "Separate for each device" on (off until the user turns it on), the phone's
 * speaker and every pair of headphones or speaker connected to it keep settings of their own, switched to as
 * the sound moves there. A new one starts as the phone's are then. Off, one equalizer is for everything.
 */
public final class MeeTuneEq {
    static final int[] FREQUENCIES = {60, 150, 400, 1000, 2500, 6000, 14000};
    static final String[] LABELS = {"60", "150", "400", "1k", "2.5k", "6k", "14k"};
    /** Manual's twelve bands, for those who want finer steps. */
    static final int[] FINE_FREQUENCIES = {32, 64, 125, 250, 500, 1000, 2000, 4000, 6000, 8000, 12000, 16000};
    private static final String[] FINE_LABELS = {"32", "64", "125", "250", "500", "1k", "2k", "4k", "6k", "8k", "12k", "16k"};
    static final float MAX_DB = 12f;
    /** The pad's points each way from its centre: -5..5 on both axes. */
    static final int TONE_STEPS = 5;
    static final int DYNAMIC = 0;
    static final int MANUAL = 1;
    static final int CUSTOM = -1;
    /** Gains per preset, in the order of the {@code meetune_eq_presets} names: Flat first. */
    static final float[][] PRESETS = {
            {0, 0, 0, 0, 0, 0, 0},       // Flat
            {6, 4, 1, 0, 0, 0, 0},       // Bass boost
            {-6, -4, -1, 0, 0, 0, 0},    // Bass reducer
            {0, 0, 0, 0, 2, 4, 6},       // Treble boost
            {-2, -1, 1, 3, 3, 1, 0},     // Vocal
            {4, 2, -1, -1, 1, 3, 4},     // Rock
            {-1, 1, 3, 3, 1, -1, -1},    // Pop
            {3, 2, 0, 1, -1, 2, 3},      // Jazz
            {3, 2, -1, 0, 0, 2, 3},      // Classical
            {5, 3, 0, -1, 1, 3, 4},      // Electronic
            {5, 4, 1, -1, 0, 1, 2},      // Hip hop
            {3, 1, 1, 2, 2, 2, 1},       // Acoustic
            {5, 2, 0, -1, 0, 2, 5},      // Loudness
    };

    private static final double DB_PER_STEP = 1.2;

    /** The curve; null = off. Read on the audio thread, swapped from the UI. */
    @Nullable
    private static volatile Curve sCurve;
    /** A MeeTune song is playing (set by the music player); MeeTube videos keep their sound. */
    private static volatile boolean sPlaying;
    private static boolean sLoaded;
    /** Where songs play now: "" the phone itself, else the ending of that output's keys (see {@link #outputKey}). */
    private static volatile String sOutput = "";
    @Nullable private static volatile CharSequence sOutputName;
    /** Main thread: the Equalizer page open now, told when the output changes. */
    private static final java.util.List<Runnable> sOutputListeners = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static Context sContext;

    private MeeTuneEq() {
    }

    /** A processor for one audio sink; it follows every change here live. */
    public static AudioProcessor processor(Context context) {
        synchronized (MeeTuneEq.class) {
            if (!sLoaded) {
                sLoaded = true;
                apply(context);
            }
        }
        return new Processor();
    }

    /** How many bands the player's glow beats with, 60 Hz to 10 kHz. */
    public static final int BANDS = 10;
    /** The output heard last (a crossfade has two). */
    @Nullable private static volatile Processor sHeard;

    /** Each band's loudness in the sound heard right now (the bars and the pulse beat with them); 0 when unknown. */
    public static void bands(float[] out) {
        Processor heard = sHeard;
        if (heard == null || !heard.mLevels.at(heard.heardUs(), out)) java.util.Arrays.fill(out, 0f);
    }

    /**
     * {@code sink} telling {@code eq} where its sound is: a buffer is measured as it is queued, up to a second
     * before it is heard (more on Bluetooth), so its levels wait for the position the sink reports.
     */
    public static androidx.media3.exoplayer.audio.AudioSink withClock(AudioProcessor eq,
            androidx.media3.exoplayer.audio.AudioSink sink) {
        Processor processor = (Processor) eq;
        return new androidx.media3.exoplayer.audio.ForwardingAudioSink(sink) {
            private boolean mStart = true;

            @Override
            public boolean handleBuffer(ByteBuffer buffer, long presentationTimeUs, int accessUnits)
                    throws InitializationException, WriteException {
                if (mStart) {
                    mStart = false;
                    processor.mQueuedUs = presentationTimeUs;
                }
                return super.handleBuffer(buffer, presentationTimeUs, accessUnits);
            }

            @Override
            public long getCurrentPositionUs(boolean sourceEnded) {
                long us = super.getCurrentPositionUs(sourceEnded);
                if (us != CURRENT_POSITION_NOT_SET && sPlaying) processor.heard(us);
                return us;
            }

            @Override
            public void handleDiscontinuity() {
                mStart = true;
                super.handleDiscontinuity();
            }

            @Override
            public void flush() {
                mStart = true;
                processor.mLevels.clear();
                super.flush();
            }

            @Override
            public void reset() {
                mStart = true;
                processor.mLevels.clear();
                super.reset();
            }
        };
    }

    /** The last seconds' band levels by when they are heard: written as sound is queued, read as it plays. */
    static final class Levels {
        private static final int SIZE = 512; // 20 ms each: 10 s, more than any output holds
        private final long[] mUs = new long[SIZE];
        private final float[][] mBands = new float[SIZE][BANDS];
        private int mCount;

        synchronized void add(long us, double[] power, int frames) {
            int i = mCount++ % SIZE;
            mUs[i] = us;
            for (int b = 0; b < BANDS; b++) mBands[i][b] = (float) Math.sqrt(power[b] / frames);
        }

        synchronized void clear() {
            mCount = 0;
        }

        /** The levels that start last before {@code us}; false when none cover it. */
        synchronized boolean at(long us, float[] out) {
            for (int n = mCount - 1; n >= 0 && n >= mCount - SIZE; n--) {
                int i = n % SIZE;
                if (mUs[i] > us) continue;
                if (us - mUs[i] > 200_000) return false; // the sound stopped coming
                System.arraycopy(mBands[i], 0, out, 0, BANDS);
                return true;
            }
            return false;
        }
    }

    /** The player says whether what plays now is a MeeTune song. */
    public static void setPlaying(boolean playing) {
        sPlaying = playing;
        // ponytail: the output picked in Android's own switcher with both still connected is seen here, at the
        // next song (or on the Equalizer page): apps get no callback for that move.
        if (playing && sContext != null) followOutput(sContext);
    }

    /** Whether the player skips silence now: MeeTune songs only, and never in a party (everyone hears the same second). */
    public static boolean skipsSilence(boolean on, boolean party) {
        return sPlaying && on && !party;
    }

    /** A MeeTune song is playing now (MeeTuneSpatial follows it too). */
    static boolean isPlaying() {
        return sPlaying;
    }

    private static SharedPreferences prefs(Context context) {
        start(context);
        return context.getApplicationContext().getSharedPreferences("meetune", Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------------------------ the output's own settings

    private static final String[] KEYS = {"eq_enabled", "eq_mode", "eq_tone_x", "eq_tone_y", "eq_tone_focused",
            "eq_preset", "eq_bands", "eq_balance"};

    /** The current output's name for a setting. */
    private static String key(String name) {
        return name + sOutput;
    }

    /** "" for the phone; the same earbuds get the same key over classic Bluetooth and LE. */
    static String outputKey(int type, @Nullable CharSequence name) {
        switch (type) {
            case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
            case AudioDeviceInfo.TYPE_WIRED_HEADSET:
                return "@wired"; // a plug has no name
            case AudioDeviceInfo.TYPE_USB_HEADSET:
            case AudioDeviceInfo.TYPE_USB_DEVICE:
                return "@usb:" + name;
            default:
                return "@bt:" + name;
        }
    }

    /** Follows the output from the first use on: headphones coming and going swap the curve at once. */
    private static void start(Context context) {
        synchronized (MeeTuneEq.class) {
            if (sContext != null) return;
            sContext = context.getApplicationContext();
        }
        Context app = sContext;
        followOutput(app);
        AudioManager audio = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        if (audio == null) return;
        audio.registerAudioDeviceCallback(new android.media.AudioDeviceCallback() {
            @Override
            public void onAudioDevicesAdded(AudioDeviceInfo[] added) {
                followOutput(app);
            }

            @Override
            public void onAudioDevicesRemoved(AudioDeviceInfo[] removed) {
                followOutput(app);
            }
        }, new android.os.Handler(android.os.Looper.getMainLooper()));
    }

    static boolean isPerDevice(Context context) {
        return context.getApplicationContext().getSharedPreferences("meetune", Context.MODE_PRIVATE)
                .getBoolean("eq_per_device", false);
    }

    /** Off, every output is back on the phone's settings; the devices' own wait for it to be on again. */
    static void setPerDevice(Context context, boolean on) {
        prefs(context).edit().putBoolean("eq_per_device", on).apply();
        followOutput(context);
    }

    static void followOutput(Context context) {
        AudioDeviceInfo device = !isPerDevice(context) ? null : com.newtube.mobile.ui.playback.MeeTunePlayerSkin.output(
                (AudioManager) context.getSystemService(Context.AUDIO_SERVICE));
        String output = device == null ? "" : outputKey(device.getType(), device.getProductName());
        synchronized (MeeTuneEq.class) {
            if (output.equals(sOutput)) return;
            adopt(context.getApplicationContext().getSharedPreferences("meetune", Context.MODE_PRIVATE), output);
            sOutputName = device == null ? null : device.getProductName();
            sOutput = output;
            apply(context);
        }
        for (Runnable listener : sOutputListeners) listener.run();
    }

    /** An output heard for the first time gets a copy of the phone's settings, its own from then on. */
    static void adopt(SharedPreferences prefs, String output) {
        if (output.isEmpty() || prefs.contains("eq_enabled" + output)) return;
        java.util.Map<String, ?> all = prefs.getAll();
        SharedPreferences.Editor edit = prefs.edit().putBoolean("eq_enabled" + output, false);
        for (String key : KEYS) {
            Object value = all.get(key);
            if (value instanceof Boolean) edit.putBoolean(key + output, (Boolean) value);
            else if (value instanceof Integer) edit.putInt(key + output, (Integer) value);
            else if (value instanceof Float) edit.putFloat(key + output, (Float) value);
            else if (value instanceof String) edit.putString(key + output, (String) value);
        }
        edit.apply();
    }

    /** What the settings shown are for: "This phone", "Wired headphones" or the device's name. */
    static String outputName(Context context) {
        start(context);
        CharSequence name = sOutputName;
        if (sOutput.isEmpty()) return context.getString(R.string.meetune_this_phone);
        return "@wired".equals(sOutput) || name == null || name.length() == 0 ? context.getString(R.string.meetune_eq_wired) : name.toString();
    }

    /** Runs {@code changed} on the main thread when the output changes, while {@code view} is on screen. */
    static void watchOutput(android.view.View view, Runnable changed) {
        view.addOnAttachStateChangeListener(new android.view.View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(android.view.View v) {
                sOutputListeners.add(changed);
            }

            @Override
            public void onViewDetachedFromWindow(android.view.View v) {
                sOutputListeners.remove(changed);
            }
        });
    }

    // ------------------------------------------------------------------------------ settings

    static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(key("eq_enabled"), false);
    }

    static void setEnabled(Context context, boolean on) {
        prefs(context).edit().putBoolean(key("eq_enabled"), on).apply();
        apply(context);
    }

    static int mode(Context context) {
        return prefs(context).getInt(key("eq_mode"), DYNAMIC);
    }

    static void setMode(Context context, int mode) {
        prefs(context).edit().putInt(key("eq_mode"), mode).apply();
        apply(context);
    }

    static int toneX(Context context) {
        return prefs(context).getInt(key("eq_tone_x"), 0);
    }

    static int toneY(Context context) {
        return prefs(context).getInt(key("eq_tone_y"), 0);
    }

    static void setTone(Context context, int x, int y) {
        prefs(context).edit().putInt(key("eq_tone_x"), clampStep(x)).putInt(key("eq_tone_y"), clampStep(y)).apply();
        apply(context);
    }

    static boolean isFocused(Context context) {
        return prefs(context).getBoolean(key("eq_tone_focused"), false);
    }

    static void setFocused(Context context, boolean focused) {
        prefs(context).edit().putBoolean(key("eq_tone_focused"), focused).apply();
        apply(context);
    }

    /** The Manual preset, or {@link #CUSTOM}. */
    static int preset(Context context) {
        int preset = prefs(context).getInt(key("eq_preset"), 0);
        return preset >= 0 && preset < PRESETS.length ? preset : CUSTOM;
    }

    static void setPreset(Context context, int preset) {
        prefs(context).edit().putInt(key("eq_preset"), preset).apply();
        apply(context);
    }

    /** Manual shows twelve bands, not seven. One choice for every output: it is how the curve is drawn, not its sound. */
    static boolean isFine(Context context) {
        return prefs(context).getBoolean("eq_twelve_bands", false);
    }

    static void setFine(Context context, boolean fine) {
        prefs(context).edit().putBoolean("eq_twelve_bands", fine).apply();
        apply(context);
    }

    private static int[] frequencies(int bands) {
        return bands == FINE_FREQUENCIES.length ? FINE_FREQUENCIES : FREQUENCIES;
    }

    static String[] labels(int bands) {
        return bands == FINE_LABELS.length ? FINE_LABELS : LABELS;
    }

    /** The same curve read at the other set of bands: straight lines between its points, by octave. */
    static float[] resample(float[] gains, int bands) {
        if (gains.length == bands) return gains.clone();
        int[] from = frequencies(gains.length), to = frequencies(bands);
        float[] result = new float[bands];
        for (int i = 0; i < bands; i++) {
            int above = 0;
            while (above < from.length && from[above] < to[i]) above++;
            if (above == 0) result[i] = gains[0];
            else if (above == from.length) result[i] = gains[above - 1];
            else {
                double share = Math.log(to[i] / (double) from[above - 1]) / Math.log(from[above] / (double) from[above - 1]);
                result[i] = clampDb((float) (gains[above - 1] + share * (gains[above] - gains[above - 1])));
            }
        }
        return result;
    }

    /** The Manual gains in dB, for the seven or twelve bands shown: the preset's, or your own. */
    static float[] bands(Context context) {
        int shown = frequencies(isFine(context) ? FINE_FREQUENCIES.length : 0).length;
        int preset = preset(context);
        if (preset != CUSTOM) {
            return resample(PRESETS[preset], shown);
        }
        String[] stored = prefs(context).getString(key("eq_bands"), "").split(",");
        float[] gains = new float[frequencies(stored.length).length]; // as many as were shown when it was set
        for (int i = 0; i < Math.min(gains.length, stored.length); i++) {
            try {
                gains[i] = clampDb(Float.parseFloat(stored[i]));
            } catch (NumberFormatException ignored) {
                // a missing band starts flat
            }
        }
        return resample(gains, shown);
    }

    /** Moving a band leaves the preset behind: the curve becomes your own. */
    static void setBands(Context context, float[] gains) {
        StringBuilder stored = new StringBuilder();
        for (float gain : gains) {
            if (stored.length() > 0) {
                stored.append(',');
            }
            stored.append(String.format(Locale.US, "%.1f", clampDb(gain)));
        }
        prefs(context).edit().putInt(key("eq_preset"), CUSTOM).putString(key("eq_bands"), stored.toString()).apply();
        apply(context);
    }

    /** -1 (left only) .. 0 (centre) .. 1 (right only). */
    static float balance(Context context) {
        return Math.max(-1f, Math.min(1f, prefs(context).getFloat(key("eq_balance"), 0f)));
    }

    static void setBalance(Context context, float balance) {
        prefs(context).edit().putFloat(key("eq_balance"), Math.max(-1f, Math.min(1f, balance))).apply();
        apply(context);
    }

    // ------------------------------------------------------------------------------ the curve

    /**
     * Dynamic's gains in dB: a tilt about the middle of the spectrum ({@code x}, warm to bright) and a
     * bump round 1.3 kHz ({@code y}, scooped to forward). Focused bends the tilt so only the ends move
     * and narrows the bump.
     */
    static float[] toneGains(int x, int y, boolean focused) {
        float[] gains = new float[FREQUENCIES.length];
        double low = Math.log(FREQUENCIES[0]);
        double high = Math.log(FREQUENCIES[FREQUENCIES.length - 1]);
        double sigma = focused ? 0.28 : 0.6;
        for (int i = 0; i < gains.length; i++) {
            double u = 2 * (Math.log(FREQUENCIES[i]) - low) / (high - low) - 1; // -1 .. 1 across the bands
            double tilt = focused ? u * u * u : u;
            double bump = Math.exp(-(u - 0.1) * (u - 0.1) / (2 * sigma * sigma));
            gains[i] = (float) (x * DB_PER_STEP * tilt + y * DB_PER_STEP * bump);
        }
        return gains;
    }

    private static void apply(Context context) {
        if (!isEnabled(context)) {
            sCurve = null;
            return;
        }
        boolean manual = mode(context) == MANUAL;
        float[] gains = manual ? bands(context) : toneGains(toneX(context), toneY(context), isFocused(context));
        sCurve = new Curve(gains, !manual && isFocused(context), balance(context));
    }

    private static int clampStep(int step) {
        return Math.max(-TONE_STEPS, Math.min(TONE_STEPS, step));
    }

    private static float clampDb(float db) {
        return Math.max(-MAX_DB, Math.min(MAX_DB, Math.round(db * 2) / 2f));
    }

    /** How much {@code filters} together turn {@code hz} up. */
    static double response(double[][] filters, double hz, int sampleRate) {
        double cos = Math.cos(2 * Math.PI * hz / sampleRate), cos2 = 2 * cos * cos - 1, power = 1;
        for (double[] f : filters) {
            power *= (f[0] * f[0] + f[1] * f[1] + f[2] * f[2] + 2 * (f[0] * f[1] + f[1] * f[2]) * cos + 2 * f[0] * f[2] * cos2)
                    / (1 + f[3] * f[3] + f[4] * f[4] + 2 * (f[3] + f[3] * f[4]) * cos + 2 * f[4] * cos2);
        }
        return Math.sqrt(power);
    }

    /** Shelves at the ends, peaks between; the preamp takes the loudest boost back so nothing clips. */
    static final class Curve {
        final double[] gainDb;
        final boolean focused;
        final double preamp;
        final double left;
        final double right;

        Curve(float[] gains, boolean focused, float balance) {
            gainDb = new double[gains.length];
            double loudest = 0;
            for (int i = 0; i < gains.length; i++) {
                gainDb[i] = gains[i];
                loudest = Math.max(loudest, gains[i]);
            }
            this.focused = focused;
            preamp = Math.pow(10, -loudest / 20);
            left = balance > 0 ? 1 - balance : 1;
            right = balance < 0 ? 1 + balance : 1;
        }

        /** Normalized biquads {b0, b1, b2, a1, a2} per band (RBJ Audio EQ Cookbook). */
        double[][] coefficients(int sampleRate) {
            int n = gainDb.length;
            int[] frequencies = frequencies(n);
            double[][] result = new double[n][];
            int count = 0;
            for (int i = 0; i < n; i++) {
                double fc = frequencies[i];
                if (fc >= sampleRate / 2.0) {
                    continue;
                }
                double q = i == 0 || i == n - 1 ? 0.7 : focused ? 1.6 : 1.0;
                if (n == FINE_FREQUENCIES.length && i > 0 && i < n - 1) { // as wide as the way to its neighbours
                    double width = Math.sqrt(frequencies[i + 1] / (double) frequencies[i - 1]);
                    q = Math.sqrt(width) / (width - 1);
                }
                double a = Math.pow(10, gainDb[i] / 40);
                double w0 = 2 * Math.PI * fc / sampleRate;
                double cos = Math.cos(w0);
                double alpha = Math.sin(w0) / (2 * q);
                double sq = 2 * Math.sqrt(a) * alpha;
                double b0, b1, b2, a0, a1, a2;
                if (i == 0) { // low shelf
                    b0 = a * ((a + 1) - (a - 1) * cos + sq);
                    b1 = 2 * a * ((a - 1) - (a + 1) * cos);
                    b2 = a * ((a + 1) - (a - 1) * cos - sq);
                    a0 = (a + 1) + (a - 1) * cos + sq;
                    a1 = -2 * ((a - 1) + (a + 1) * cos);
                    a2 = (a + 1) + (a - 1) * cos - sq;
                } else if (i == n - 1) { // high shelf
                    b0 = a * ((a + 1) + (a - 1) * cos + sq);
                    b1 = -2 * a * ((a - 1) + (a + 1) * cos);
                    b2 = a * ((a + 1) + (a - 1) * cos - sq);
                    a0 = (a + 1) - (a - 1) * cos + sq;
                    a1 = 2 * ((a - 1) - (a + 1) * cos);
                    a2 = (a + 1) - (a - 1) * cos - sq;
                } else { // peak
                    b0 = 1 + alpha * a;
                    b1 = -2 * cos;
                    b2 = 1 - alpha * a;
                    a0 = 1 + alpha / a;
                    a1 = -2 * cos;
                    a2 = 1 - alpha / a;
                }
                result[count++] = new double[] {b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0};
            }
            return java.util.Arrays.copyOf(result, count);
        }

        /** The preamp for these filters: twelve bands overlap, so theirs takes back the loudest point of the sum. */
        double preamp(double[][] filters, int sampleRate) {
            if (gainDb.length != FINE_FREQUENCIES.length) return preamp;
            double loudest = 1;
            for (double hz = 20; hz < Math.min(20000, sampleRate / 2.0); hz *= 1.02) {
                loudest = Math.max(loudest, response(filters, hz, sampleRate));
            }
            return 1 / loudest;
        }
    }

    /**
     * The bands on 16-bit or float PCM: always active for those, a plain copy while off or while a
     * MeeTube video plays, so switching needs no new audio track. A change of curve keeps the filters'
     * memory while the band count stays the same, so dragging on the pad doesn't click.
     */
    private static final class Processor extends BaseAudioProcessor {
        @Nullable private Curve mApplied;
        private boolean mPrepared;
        private boolean mConfigured;
        private double[][] mCoefficients = new double[0][];
        /** Per channel, per filter: x1, x2, y1, y2. */
        private double[][] mState = new double[0][];
        /** Per channel: the preamp times the balance. */
        private double[] mGain = new double[0];

        @Override
        protected AudioFormat onConfigure(AudioFormat format) {
            if (format.encoding != C.ENCODING_PCM_16BIT && format.encoding != C.ENCODING_PCM_FLOAT) {
                return AudioFormat.NOT_SET; // inactive: passes through untouched
            }
            mConfigured = true;
            return format;
        }

        @Override
        protected void onFlush() {
            // Media3 flushes on every speed change (Automix nudges it ~5x/s): a flush on the same
            // stream keeps the filters' state, or each one is a click. Rebuilt only after a new format.
            if (mConfigured) {
                mConfigured = false;
                mPrepared = false;
            }
        }

        @Override
        protected void onReset() {
            mPrepared = false;
        }

        @Override
        public void queueInput(ByteBuffer input) {
            int size = input.remaining();
            if (size == 0) {
                return;
            }
            meter(input);
            ByteBuffer output = replaceOutputBuffer(size);
            Curve curve = sPlaying ? sCurve : null;
            if (curve == null) {
                mApplied = null;
                output.put(input);
                output.flip();
                return;
            }
            if (!mPrepared || curve != mApplied) {
                prepare(curve);
            }
            boolean isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT;
            int channels = inputAudioFormat.channelCount;
            int channel = 0;
            while (input.hasRemaining()) {
                double sample = isFloat ? input.getFloat() : input.getShort() / 32768.0;
                sample = filter(mState[channel], sample) * mGain[channel];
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

        private double[][] mBandFilter; // per band: b0, b2 (b1 = 0), a1, a2
        private final double[][] mBandState = new double[BANDS][4];
        private int mBandRate;
        final Levels mLevels = new Levels();
        /** When the next sample queued is heard, in the sink's time. */
        volatile long mQueuedUs;
        private volatile long mHeardUs;
        private volatile long mHeardAt;
        private final double[] mPower = new double[BANDS];
        private int mPowerFrames;

        void heard(long us) {
            mHeardUs = us;
            mHeardAt = System.nanoTime();
            sHeard = this;
        }

        /** The sink is asked every few ms while it plays: between two answers the sound goes on. */
        long heardUs() {
            return mHeardUs + Math.min(500_000, (System.nanoTime() - mHeardAt) / 1000);
        }

        /** Each band's RMS every 20 ms: the mix through a band pass per band, read without consuming it. */
        private void meter(ByteBuffer input) {
            if (!sPlaying) { // a video: only the time goes on
                int frame = Math.max(1, inputAudioFormat.bytesPerFrame);
                mQueuedUs += input.remaining() / frame * 1_000_000L / Math.max(1, inputAudioFormat.sampleRate);
                return;
            }
            boolean isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT;
            int channels = Math.max(1, inputAudioFormat.channelCount);
            int bytes = isFloat ? 4 : 2;
            int rate = Math.max(1, inputAudioFormat.sampleRate);
            if (mBandFilter == null || mBandRate != rate) {
                mBandRate = rate;
                mBandFilter = new double[BANDS][];
                for (int b = 0; b < BANDS; b++) { // log spaced, a constant 0-dB-peak band pass, Q 1.4
                    double f = 60 * Math.pow(10000 / 60.0, b / (double) (BANDS - 1));
                    double w = 2 * Math.PI * Math.min(f, rate * 0.45) / rate, alpha = Math.sin(w) / (2 * 1.4), a0 = 1 + alpha;
                    mBandFilter[b] = new double[] {alpha / a0, -alpha / a0, -2 * Math.cos(w) / a0, (1 - alpha) / a0};
                }
            }
            double[] sum = mPower;
            int hop = Math.max(1, rate / 50), queued = 0;
            long startUs = mQueuedUs;
            for (int at = input.position(); at + channels * bytes <= input.limit(); at += channels * bytes) {
                double mix = 0;
                for (int c = 0; c < channels; c++) {
                    int i = at + c * bytes;
                    mix += isFloat ? input.getFloat(i) : input.getShort(i) / 32768.0;
                }
                mix /= channels;
                for (int b = 0; b < BANDS; b++) {
                    double[] k = mBandFilter[b], s = mBandState[b];
                    double y = k[0] * mix + k[1] * s[1] - k[2] * s[2] - k[3] * s[3];
                    s[1] = s[0];
                    s[0] = mix;
                    s[3] = s[2];
                    s[2] = y;
                    sum[b] += y * y;
                }
                queued++;
                if (++mPowerFrames >= hop) {
                    mLevels.add(startUs + (queued - mPowerFrames) * 1_000_000L / rate, sum, mPowerFrames);
                    java.util.Arrays.fill(sum, 0);
                    mPowerFrames = 0;
                }
            }
            mQueuedUs = startUs + queued * 1_000_000L / rate;
        }

        private double filter(double[] state, double x) {
            for (int i = 0; i < mCoefficients.length; i++) {
                double[] c = mCoefficients[i];
                int s = i * 4;
                double y = c[0] * x + c[1] * state[s] + c[2] * state[s + 1] - c[3] * state[s + 2] - c[4] * state[s + 3];
                state[s + 1] = state[s];
                state[s] = x;
                state[s + 3] = state[s + 2];
                state[s + 2] = y;
                x = y;
            }
            return x;
        }

        private void prepare(Curve curve) {
            boolean keepState = mPrepared && mApplied != null;
            mApplied = curve;
            mPrepared = true;
            int channels = Math.max(1, inputAudioFormat.channelCount);
            mCoefficients = curve.coefficients(inputAudioFormat.sampleRate);
            double preamp = curve.preamp(mCoefficients, inputAudioFormat.sampleRate);
            mGain = new double[channels];
            for (int c = 0; c < channels; c++) {
                // Balance only on stereo: channel 0 is left, 1 is right.
                mGain[c] = preamp * (channels != 2 ? 1 : c == 0 ? curve.left : curve.right);
            }
            if (!keepState || mState.length != channels || mState[0].length != mCoefficients.length * 4) {
                mState = new double[channels][mCoefficients.length * 4];
            }
        }
    }
}
