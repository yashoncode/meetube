package com.newtube.mobile.voice;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * MEETUBE(offline voice search): speech to text on the phone, by tinyasr (Apache-2.0,
 * github.com/dkaraush/tinyasr). One language at a time, 16 kHz mono. The engine is in the app
 * ({@code native/tinyasr}); its languages are downloaded ({@link VoicePack}). One thread at a time.
 */
public final class TinyAsr implements AutoCloseable {
    /** The two fastest cores: more threads wait for the slow ones. */
    private static final int THREADS = 2;

    private long mModel;
    private long mSession;

    /** The engine is built for ARM phones only. */
    public static boolean supported(@NonNull Context context) {
        String dir = context.getApplicationInfo().nativeLibraryDir;
        return dir != null && new File(dir, "libtinyasr.so").isFile();
    }

    public TinyAsr(@NonNull File model, @NonNull File vad, @NonNull String lang) throws IOException {
        System.loadLibrary("tinyasr");
        mModel = load(model.getPath(), vad.getPath(), THREADS);
        try {
            mSession = open(mModel, lang);
        } catch (IOException e) {
            close();
            throw e;
        }
    }

    /** What the next samples (-1..1) told, as the engine's JSON events. */
    @NonNull
    public String push(@NonNull float[] pcm, int n) {
        return text(push(mSession, pcm, n));
    }

    /** The audio is over: the last words. */
    @NonNull
    public String finish() {
        return text(finish(mSession));
    }

    @Override
    public void close() {
        if (mSession != 0) close(mSession);
        if (mModel != 0) free(mModel);
        mSession = mModel = 0;
    }

    /** Which of the languages in {@code among} (comma separated) is spoken; null when that isn't clear. */
    @Nullable
    public static String spoken(@NonNull byte[] model, @NonNull byte[] vad, @NonNull float[] pcm, int n, @NonNull String among) {
        System.loadLibrary("tinyasr");
        byte[] lang = language(model, vad, pcm, n, among);
        return lang == null ? null : text(lang);
    }

    private static String text(@Nullable byte[] utf8) {
        return utf8 == null ? "[]" : new String(utf8, StandardCharsets.UTF_8);
    }

    private static native long load(String asr, String vad, int threads) throws IOException;

    private static native void free(long model);

    private static native long open(long model, String lang) throws IOException;

    private static native byte[] push(long session, float[] pcm, int n);

    private static native byte[] finish(long session);

    private static native void close(long session);

    private static native byte[] language(byte[] model, byte[] vad, float[] pcm, int n, String among);
}
