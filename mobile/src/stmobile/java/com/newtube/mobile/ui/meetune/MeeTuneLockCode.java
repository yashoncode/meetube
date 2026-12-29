package com.newtube.mobile.ui.meetune;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.biometrics.BiometricManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Base64;

import androidx.annotation.NonNull;
import androidx.core.util.Consumer;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * MEETUNE(lock screen music): the lock screen's own passcode, nothing to do with the phone's. Only a salted
 * hash of it is kept, in a file of its own; the code itself is never stored or logged. The screen that asks
 * for it is {@link MeeTuneLockKeypad}.
 * MEETUBE(profiles): a profile's PIN is the same thing in another file ({@code file}, ProfilePin).
 */
public final class MeeTuneLockCode {
    static final String FILE = "meetune_lock_code";
    private static final String ALGORITHM = "algorithm";
    private static final String ITERATIONS = "iterations";
    private static final String SALT = "salt";
    private static final String HASH = "hash";
    private static final String LENGTH = "length";
    private static final String FINGERPRINT = "fingerprint";
    /** Wrong tries in a row, and when the last one was: time since boot, and which boot. */
    private static final String TRIES = "tries";
    private static final String TRIED_AT = "tried_at";
    private static final String TRIED_BOOT = "tried_boot";

    private static final String SHA256 = "PBKDF2WithHmacSHA256";
    /** Android 7 has no SHA-256 one. */
    private static final String SHA1 = "PBKDF2WithHmacSHA1";
    private static final int ROUNDS = 120_000;
    private static final int HASH_BITS = 256;
    private static final int FREE_TRIES = 5;
    private static final long[] WAITS_MS = {30_000, 60_000, 5 * 60_000, 15 * 60_000};

    private MeeTuneLockCode() {
    }

    private static SharedPreferences prefs(Context context, String file) {
        return context.getApplicationContext().getSharedPreferences(file, Context.MODE_PRIVATE);
    }

    public static boolean isSet(@NonNull Context context) {
        return isSet(context, FILE);
    }

    public static boolean isSet(@NonNull Context context, @NonNull String file) {
        return prefs(context, file).contains(HASH);
    }

    /** 4 or 6. */
    public static int length(@NonNull Context context) {
        return length(context, FILE);
    }

    static int length(Context context, String file) {
        return prefs(context, file).getInt(LENGTH, 4);
    }

    /** Keeps a new code; {@code done} runs on the main thread once it is on disk. */
    public static void set(@NonNull Context context, @NonNull String code, @NonNull Runnable done) {
        set(context, FILE, code, done);
    }

    @SuppressLint("ApplySharedPref")
    static void set(Context context, String file, String code, Runnable done) {
        if (!code.matches("[0-9]{4}|[0-9]{6}")) {
            throw new IllegalArgumentException("A passcode is 4 or 6 digits");
        }
        SharedPreferences prefs = prefs(context, file);
        inBackground(() -> {
            byte[] salt = new byte[16];
            new SecureRandom().nextBytes(salt);
            String algorithm = SHA256;
            byte[] hash;
            try {
                try {
                    hash = hash(algorithm, code, salt, ROUNDS);
                } catch (NoSuchAlgorithmException e) {
                    algorithm = SHA1;
                    hash = hash(algorithm, code, salt, ROUNDS);
                }
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException(e); // every Android has the SHA-1 one
            }
            prefs.edit()
                    .putString(ALGORITHM, algorithm)
                    .putInt(ITERATIONS, ROUNDS)
                    .putString(SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
                    .putString(HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
                    .putInt(LENGTH, code.length())
                    .remove(TRIES).remove(TRIED_AT).remove(TRIED_BOOT)
                    .commit();
            onMain(done);
        });
    }

    /** No passcode any more, and no fingerprint. */
    public static void clear(@NonNull Context context) {
        clear(context, FILE);
    }

    public static void clear(@NonNull Context context, @NonNull String file) {
        prefs(context, file).edit().clear().apply();
    }

    /** Whether this is the code, told on the main thread. Always false during a wait ({@link #waitMs}). */
    public static void check(@NonNull Context context, @NonNull String code, @NonNull Consumer<Boolean> done) {
        check(context, FILE, code, done);
    }

    @SuppressLint("ApplySharedPref")
    static void check(Context context, String file, String code, Consumer<Boolean> done) {
        Context app = context.getApplicationContext();
        inBackground(() -> {
            boolean right = false;
            if (isSet(app, file) && waitMs(app, file) == 0) {
                SharedPreferences prefs = prefs(app, file);
                // Counted before the check, so closing the app halfway doesn't give a free try.
                prefs.edit()
                        .putInt(TRIES, prefs.getInt(TRIES, 0) + 1)
                        .putLong(TRIED_AT, SystemClock.elapsedRealtime())
                        .putInt(TRIED_BOOT, boot(app))
                        .commit();
                right = matches(prefs, code);
                if (right) {
                    forgetTries(app, file);
                }
            }
            boolean result = right;
            onMain(() -> done.accept(result));
        });
    }

    /** The owner got in: the wrong tries before that no longer count. */
    static void forgetTries(Context context, String file) {
        prefs(context, file).edit().remove(TRIES).remove(TRIED_AT).remove(TRIED_BOOT).apply();
    }

    /** How long until the next try is allowed, 0 when it is now. */
    public static long waitMs(@NonNull Context context) {
        return waitMs(context, FILE);
    }

    static long waitMs(Context context, String file) {
        SharedPreferences prefs = prefs(context, file);
        long wait = waitAfter(prefs.getInt(TRIES, 0));
        return wait == 0 ? 0 : remaining(wait, prefs.getLong(TRIED_AT, 0), prefs.getInt(TRIED_BOOT, 0),
                SystemClock.elapsedRealtime(), boot(context));
    }

    /** The wait that this many wrong tries in a row bring. */
    static long waitAfter(int tries) {
        return tries < FREE_TRIES ? 0 : WAITS_MS[Math.min(tries - FREE_TRIES, WAITS_MS.length - 1)];
    }

    /**
     * What is left of a wait. Counted in time since boot, which changing the phone's clock doesn't touch; after a
     * restart of the phone the wait starts again from that boot.
     */
    static long remaining(long wait, long since, int sinceBoot, long now, int boot) {
        long start = boot != sinceBoot || now < since ? 0 : since;
        return Math.max(0, wait - (now - start));
    }

    public static boolean fingerprint(@NonNull Context context) {
        return fingerprint(context, FILE);
    }

    static boolean fingerprint(Context context, String file) {
        return prefs(context, file).getBoolean(FINGERPRINT, false);
    }

    public static void setFingerprint(@NonNull Context context, boolean on) {
        prefs(context, FILE).edit().putBoolean(FINGERPRINT, on).apply();
    }

    /** The phone has a reader with a finger enrolled, and the system prompt for it (Android 9). */
    @SuppressLint("MissingPermission")
    @SuppressWarnings("deprecation")
    public static boolean canFingerprint(@NonNull Context context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                BiometricManager manager = context.getSystemService(BiometricManager.class);
                return manager != null && BiometricManager.BIOMETRIC_SUCCESS
                        == (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                        ? manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
                        : manager.canAuthenticate());
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                // Android 9 has no way left to ask for enrolled fingers: its prompt says so itself.
                return context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_FINGERPRINT);
            }
        } catch (RuntimeException ignored) {
            // some phones throw here instead of answering
        }
        return false;
    }

    private static boolean matches(SharedPreferences prefs, String code) {
        try {
            byte[] salt = Base64.decode(prefs.getString(SALT, ""), Base64.NO_WRAP);
            byte[] hash = Base64.decode(prefs.getString(HASH, ""), Base64.NO_WRAP);
            return MessageDigest.isEqual(hash,
                    hash(prefs.getString(ALGORITHM, SHA256), code, salt, prefs.getInt(ITERATIONS, ROUNDS)));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return false;
        }
    }

    private static byte[] hash(String algorithm, String code, byte[] salt, int rounds)
            throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(code.toCharArray(), salt, rounds, HASH_BITS);
        try {
            return SecretKeyFactory.getInstance(algorithm).generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    private static int boot(Context context) {
        return Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 0);
    }

    private static void onMain(Runnable work) {
        new Handler(Looper.getMainLooper()).post(work);
    }

    /** One at a time, so two checks can't share a try. */
    private static void inBackground(Runnable work) {
        new Thread(() -> {
            synchronized (MeeTuneLockCode.class) {
                work.run();
            }
        }, "MeeTuneLockCode").start();
    }
}
