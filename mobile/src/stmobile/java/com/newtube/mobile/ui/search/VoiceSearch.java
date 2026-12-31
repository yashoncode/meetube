package com.newtube.mobile.ui.search;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.voice.Heard;
import com.newtube.mobile.voice.TinyAsr;
import com.newtube.mobile.voice.VoicePack;

import org.json.JSONException;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Consumer;

/**
 * MEETUBE(offline voice search): the mic button with the add-on. The words show while they are spoken, in the language
 * heard last; when more languages are on and it was another one, the same sound is read again in that one.
 */
final class VoiceSearch {
    private static final String TAG = "VoiceSearch";
    private static final int RATE = 16000;
    private static final int CHUNK = RATE / 10;
    private static final int MOST = 20 * RATE;
    /** No word at all for this long: nobody speaks. */
    private static final int SILENT = 7 * RATE;
    /** No new word for this long: that was the search. */
    private static final int QUIET = RATE * 3 / 2;
    private static final float[] END = {};

    private final Activity mActivity;
    private final Consumer<String> mOnQuery;
    private final AlertDialog mDialog;
    private final HumSearch.Bars mBars;
    private final TextView mMessage;
    private volatile boolean mStopRecording;
    private volatile boolean mCancelled;
    private volatile Thread mRun;

    static void start(Activity activity, Consumer<String> onQuery) {
        new VoiceSearch(activity, onQuery);
    }

    private VoiceSearch(Activity activity, Consumer<String> onQuery) {
        mActivity = activity;
        mOnQuery = onQuery;
        mBars = new HumSearch.Bars(activity);
        mMessage = new TextView(activity);
        mDialog = HumSearch.dialog(activity, R.string.mobile_search_voice, mBars, mMessage, this::attempt, () -> {
            mCancelled = true;
            mStopRecording = true;
        });
        attempt();
    }

    private void attempt() {
        Thread before = mRun; // still letting go of the mic
        mStopRecording = false;
        mMessage.setText(R.string.voice_offline_listening);
        mBars.setVisibility(View.VISIBLE);
        mBars.level = 0;
        mDialog.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(View.GONE);
        mRun = new Thread(() -> run(before), TAG);
        mRun.start();
    }

    private void run(Thread before) {
        String query = "";
        try {
            if (before != null) before.join();
            query = listen();
        } catch (IOException | JSONException | RuntimeException | InterruptedException | LinkageError e) {
            Log.w(TAG, "voice search failed", e);
        }
        String found = query;
        mActivity.runOnUiThread(() -> {
            if (mCancelled || mActivity.isFinishing()) return;
            if (!found.isEmpty()) {
                mDialog.dismiss();
                mOnQuery.accept(found);
            } else {
                mMessage.setText(R.string.voice_offline_none);
                mBars.setVisibility(View.GONE);
                mDialog.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(View.VISIBLE);
            }
        });
    }

    /** What was said, as a search; empty when nothing was. */
    private String listen() throws IOException, JSONException, InterruptedException {
        List<String> langs = VoicePack.ready(mActivity);
        if (langs.isEmpty()) return "";
        String lang = langs.get(0);
        BlockingQueue<float[]> sound = new LinkedBlockingQueue<>(); // the mic is on while the model still loads
        Thread recorder = new Thread(() -> record(sound), TAG + "-mic");
        recorder.start();
        float[] all = new float[MOST];
        int n = 0;
        Heard heard = new Heard();
        try (TinyAsr engine = engine(lang)) {
            for (int said = 0; !mCancelled; ) {
                float[] chunk = sound.take();
                if (chunk == END || n + chunk.length > MOST) break;
                System.arraycopy(chunk, 0, all, n, chunk.length);
                n += chunk.length;
                if (heard.take(engine.push(chunk, chunk.length))) {
                    said = n;
                    show(heard);
                }
                if (heard.ended() || n - said > (heard.query().isEmpty() ? SILENT : QUIET)) break;
            }
            mStopRecording = true;
            mBars.level = -1;
            if (!mCancelled) heard.take(engine.finish());
        } finally {
            mStopRecording = true;
            recorder.join(1000); // the mic is free again before Try again opens it
        }
        if (mCancelled) return "";
        String spoken = langs.size() < 2 ? null : TinyAsr.spoken(Files.readAllBytes(VoicePack.detector(mActivity).toPath()),
                Files.readAllBytes(VoicePack.vad(mActivity).toPath()), all, n, TextUtils.join(",", langs));
        List<String> others = new ArrayList<>();
        if (spoken != null && langs.contains(spoken)) {
            if (!spoken.equals(lang)) others.add(spoken);
        } else if (heard.query().isEmpty()) { // not clear which: the first that hears words
            others.addAll(langs.subList(1, langs.size()));
        }
        for (String other : others) {
            Heard again = read(other, all, n);
            if (again.query().isEmpty()) continue;
            heard = again;
            lang = other;
            break;
        }
        if (mCancelled) return "";
        if (!heard.query().isEmpty()) VoicePack.setLast(mActivity, lang);
        return heard.query();
    }

    private Heard read(String lang, float[] all, int n) throws IOException, JSONException {
        Heard heard = new Heard();
        try (TinyAsr engine = engine(lang)) {
            for (int at = 0; at < n && !mCancelled; at += CHUNK) {
                float[] chunk = Arrays.copyOfRange(all, at, Math.min(n, at + CHUNK));
                heard.take(engine.push(chunk, chunk.length));
            }
            heard.take(engine.finish());
        }
        return heard;
    }

    private TinyAsr engine(String lang) throws IOException {
        return new TinyAsr(VoicePack.model(mActivity, lang), VoicePack.vad(mActivity), lang);
    }

    private void show(Heard heard) {
        String text = heard.text();
        mActivity.runOnUiThread(() -> {
            if (!mCancelled) mMessage.setText(text.isEmpty() ? mActivity.getString(R.string.voice_offline_listening) : text);
        });
    }

    @SuppressLint("MissingPermission") // the activity asks before starting us
    private void record(BlockingQueue<float[]> to) {
        AudioRecord mic = null;
        try {
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, CHUNK * 8));
            mic.startRecording();
            byte[] bytes = new byte[CHUNK * 2];
            for (int total = 0; !mStopRecording && total < MOST; ) {
                int n = mic.read(bytes, 0, bytes.length) / 2;
                if (n <= 0) break;
                float[] chunk = new float[n];
                for (int i = 0; i < n; i++) chunk[i] = (short) ((bytes[2 * i] & 0xFF) | (bytes[2 * i + 1] << 8)) / 32768f;
                to.add(chunk);
                total += n;
                mBars.level = HumSearch.loudness(bytes, n * 2);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "mic stopped", e);
        } finally {
            to.add(END);
            if (mic != null) mic.release();
        }
    }
}
