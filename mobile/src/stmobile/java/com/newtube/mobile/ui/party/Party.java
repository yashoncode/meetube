package com.newtube.mobile.ui.party;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.SeekParameters;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.MobileSnackbar;
import com.newtube.mobile.ui.meetune.MeeTune;
import com.newtube.mobile.ui.playback.MobilePlaybackActivity;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/**
 * MEETUBE(party): friends watch a video or hear a song together. The host's phone says what plays and
 * where; the guests' phones play the same from YouTube themselves and keep in step. The relay between
 * them is {@code party-relay/} (its protocol is at the top of src/index.js).
 * Everything here runs on the main thread; the socket's callbacks are posted to it.
 */
public final class Party {
    static final String RELAY = "https://party.meetubeapp.workers.dev";
    private static final String TAG = "Party";
    private static final Pattern VIDEO_ID = Pattern.compile("[\\w-]{11}");
    private static final long TICK_MS = 500, HEARTBEAT_MS = 10_000, CLOCK_MS = 60_000;
    /** The host's player may stop this long to load without its guests stopping too. */
    private static final long STALL_MS = 1_000;
    /** The old song may still fade out this long under the new one's name. */
    private static final long SWITCH_MS = 1_000;
    /** A video the guest opened, or a player closed, this long after ours was opened: they left. */
    private static final long LEFT_MS = 5_000, CLOSED_MS = 12_000;
    /** A jump lands about this much later. */
    private static final long LEAD_MS = 300;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    @Nullable private static OkHttpClient sClient;
    @Nullable private static Party sParty;
    /** The sheet, while it shows: told of every change, with why (a string) or 0. */
    @Nullable static java.util.function.IntConsumer sSheet;

    private static final class State {
        String videoId;
        boolean music;
        String title, artist;
        long position, at;
        boolean playing;
        float speed;
    }

    private final Context mApp;
    final String mCode;
    /** Only the host has it. */
    @Nullable private final String mKey;
    @Nullable private WebSocket mSocket;
    private int mRetries;
    boolean mConnected;
    int mPeople;
    /** Everyone's, "" for who gave none; the host first when it is here. */
    java.util.List<String> mNames = java.util.Collections.emptyList();
    boolean mHostHere = true;

    /** The server's clock minus this phone's, by the quickest ping of the last round. */
    private long mClock;
    private long mBestTrip = Long.MAX_VALUE, mTrip;
    private long mPingedAt;

    // host
    @Nullable private State mSent;
    private long mStalledAt;
    @Nullable private String mToldAbout, mSeen;
    private long mSeenAt;

    // guest
    @Nullable private State mState;
    @Nullable String mOpened;
    private long mOpenedAt;
    private boolean mStarted, mNudging;
    @Nullable private PlaybackParameters mOwnSpeed;
    private long mJumpedAt, mJumpWait = 4_000;

    private final Runnable mConnect = this::connect;
    private final Runnable mTick = new Runnable() {
        @Override
        public void run() {
            MAIN.postDelayed(this, TICK_MS);
            if (mConnected && now() - mPingedAt > CLOCK_MS) pingRound();
            if (mKey != null) lead();
            else follow();
        }
    };

    private Party(Context context, String code, @Nullable String key) {
        mApp = context.getApplicationContext();
        mCode = code;
        mKey = key;
    }

    // ------------------------------------------------------------------ in and out

    @Nullable
    static Party current() {
        return sParty;
    }

    /** In a party, as host or guest: songs play one after the other then, without a blend. */
    public static boolean isOn() {
        return sParty != null;
    }

    boolean isHost() {
        return mKey != null;
    }

    /** What friends see this phone's viewer as; "" until they were asked. */
    static String name(Context context) {
        return context.getSharedPreferences("party", Context.MODE_PRIVATE).getString("name", "");
    }

    static void setName(Context context, String name) {
        context.getSharedPreferences("party", Context.MODE_PRIVATE).edit().putString("name", name).apply();
    }

    static String link(String code) {
        return RELAY + "/j/" + code;
    }

    /** A meetube://party/CODE link: asks before joining. False for any other link. */
    public static boolean openLink(Context context, @Nullable Intent intent) {
        Uri uri = intent != null ? intent.getData() : null;
        if (uri == null || !"meetube".equalsIgnoreCase(uri.getScheme()) || !"party".equalsIgnoreCase(uri.getHost())) return false;
        String code = PartySync.code(uri.toString());
        com.liskovsoft.smartyoutubetv2.common.app.views.ViewManager.instance(context).startDefaultView();
        invite(code, 20);
        return true;
    }

    /** Over the first screen that comes up; the app itself may still be opening. */
    private static void invite(@Nullable String code, int tries) {
        MAIN.postDelayed(() -> {
            android.app.Activity front = MobileSnackbar.front();
            if (front != null) PartySheet.show(front, code);
            else if (tries > 0) invite(code, tries - 1);
        }, 500);
    }

    static void start(Context context) {
        Context app = context.getApplicationContext();
        Request request = new Request.Builder().url(RELAY + "/new").post(RequestBody.create(new byte[0], null)).build();
        client().newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                Log.w(TAG, "start: " + e);
                MAIN.post(() -> failed());
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) {
                try (Response r = response) {
                    if (!r.isSuccessful()) throw new IOException("HTTP " + r.code());
                    JSONObject room = new JSONObject(r.body().string());
                    String code = room.getString("code"), key = room.getString("key");
                    MAIN.post(() -> enter(new Party(app, code, key)));
                } catch (IOException | JSONException e) {
                    Log.w(TAG, "start: " + e);
                    MAIN.post(() -> failed());
                }
            }

            private void failed() {
                changed(app, R.string.party_failed);
            }
        });
    }

    static void join(Context context, String code) {
        enter(new Party(context, code, null));
    }

    private static void enter(Party party) {
        if (sParty != null) sParty.leave(0);
        sParty = party;
        PlaybackPresenter.sPartyGuest = !party.isHost();
        party.connect();
        MAIN.post(party.mTick);
        changed(party.mApp, 0);
    }

    /** The host ends the party for everyone, a guest only goes. {@code message}: why, 0 when they chose to. */
    void leave(int message) {
        if (sParty != this) return;
        sParty = null;
        PlaybackPresenter.sPartyGuest = false;
        MAIN.removeCallbacks(mTick);
        MAIN.removeCallbacks(mConnect);
        WebSocket socket = mSocket;
        mSocket = null;
        if (socket != null) {
            if (isHost() && message == 0) socket.send("{\"t\":\"end\"}");
            socket.close(1000, null);
        }
        ExoPlayer exo = exo(player());
        if (mOwnSpeed != null && exo != null) exo.setPlaybackParameters(mOwnSpeed);
        changed(mApp, message);
    }

    private static void changed(Context context, int message) {
        android.app.Activity front = MobileSnackbar.front();
        if (front != null) com.newtube.mobile.ui.playback.WatchLook.lightParty(front);
        if (sSheet != null) sSheet.accept(message); // a snackbar would lie under it
        else if (message != 0) MobileSnackbar.show(context, message);
    }

    // ------------------------------------------------------------------ the socket

    private static OkHttpClient client() {
        if (sClient == null) sClient = new OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).build();
        return sClient;
    }

    private void connect() {
        Request.Builder request = new Request.Builder().url(RELAY + "/room/" + mCode);
        if (mKey != null) request.header("Authorization", "Bearer " + mKey);
        mSocket = client().newWebSocket(request.build(), new WebSocketListener() {
            @Override
            public void onOpen(@NonNull WebSocket socket, @NonNull Response response) {
                on(socket, () -> {
                    mConnected = true;
                    mRetries = 0;
                    mSent = null; // the relay hears again what plays
                    try {
                        socket.send(new JSONObject().put("t", "name").put("name", name(mApp)).toString());
                    } catch (JSONException e) {
                        Log.w(TAG, "name: " + e);
                    }
                    pingRound();
                    changed(mApp, 0);
                });
            }

            @Override
            public void onMessage(@NonNull WebSocket socket, @NonNull String text) {
                long at = now();
                on(socket, () -> {
                    try {
                        hear(new JSONObject(text), at);
                    } catch (JSONException e) {
                        Log.w(TAG, "message: " + e);
                    }
                });
            }

            @Override
            public void onClosing(@NonNull WebSocket socket, int code, @NonNull String reason) {
                socket.close(1000, null);
                on(socket, () -> {
                    if (code == 1000) leave(R.string.party_over);
                    else if (code == 4000) leave(R.string.party_elsewhere);
                    else retry();
                });
            }

            @Override
            public void onFailure(@NonNull WebSocket socket, @NonNull Throwable t, @Nullable Response response) {
                int code = response != null ? response.code() : 0;
                on(socket, () -> {
                    Log.w(TAG, "socket: " + t + " " + code);
                    if (code == 404 || code == 403) leave(mOpened != null || isHost() ? R.string.party_over : R.string.party_none);
                    else if (code == 409) leave(R.string.party_full);
                    else retry();
                });
            }

            /** Only for the socket still in use. */
            private void on(WebSocket socket, Runnable run) {
                MAIN.post(() -> {
                    if (sParty == Party.this && socket == mSocket) run.run();
                });
            }
        });
    }

    private void retry() {
        mSocket = null;
        mConnected = false;
        MAIN.postDelayed(mConnect, Math.min(15_000, 1_000L << Math.min(4, mRetries++)));
        changed(mApp, 0);
    }

    private void pingRound() {
        mPingedAt = now();
        mBestTrip = Long.MAX_VALUE;
        for (int i = 0; i < 5; i++) {
            MAIN.postDelayed(() -> {
                if (mSocket != null) mSocket.send("{\"t\":\"ping\",\"c\":" + now() + "}");
            }, i * 250L);
        }
    }

    private void hear(JSONObject m, long at) throws JSONException {
        switch (m.getString("t")) {
            case "pong":
                long trip = at - m.getLong("c");
                if (trip >= 0 && trip < mBestTrip) {
                    mBestTrip = mTrip = trip;
                    mClock = m.getLong("s") + trip / 2 - at;
                }
                break;
            case "people":
                mPeople = m.getInt("n");
                mHostHere = m.getBoolean("host");
                org.json.JSONArray names = m.optJSONArray("names");
                mNames = new java.util.ArrayList<>();
                for (int i = 0; names != null && i < names.length(); i++) mNames.add(names.optString(i));
                changed(mApp, 0);
                break;
            case "state":
                if (isHost()) return; // its own, back after a reconnect
                State state = new State();
                state.videoId = m.getString("videoId");
                if (!VIDEO_ID.matcher(state.videoId).matches()) return;
                state.music = m.optBoolean("music");
                state.title = m.optString("title");
                state.artist = m.optString("artist");
                state.position = m.getLong("position");
                state.at = m.getLong("at");
                state.playing = m.getBoolean("playing");
                state.speed = Math.min(4f, Math.max(0.25f, (float) m.getDouble("speed")));
                if (mState != null && Math.abs(state.position
                        - PartySync.target(mState.position, mState.at, state.at, mState.playing, mState.speed)) > PartySync.JUMP_MS) {
                    mJumpedAt = 0; // the host moved: follow at once, however the last jumps went
                    mJumpWait = 4_000;
                }
                mState = state;
                break;
            case "end":
                leave(R.string.party_over);
                break;
            default:
        }
    }

    // ------------------------------------------------------------------ the player

    private static long now() {
        return SystemClock.elapsedRealtime();
    }

    @Nullable
    private PlaybackView player() {
        return PlaybackPresenter.instance(mApp).getPlayer();
    }

    @Nullable
    private static ExoPlayer exo(@Nullable PlaybackView player) {
        return player instanceof MobilePlaybackActivity ? ((MobilePlaybackActivity) player).getSharedPlayer() : null;
    }

    /** The host: tells what plays when it changed, and every now and then. */
    private void lead() {
        if (!mConnected || mSocket == null) return;
        long now = now();
        State state = read(now);
        if (state == null) { // nothing plays any more, or nothing that friends can play: they wait
            if (mSent == null || !mSent.playing) return;
            state = new State();
            state.videoId = mSent.videoId;
            state.music = mSent.music;
            state.title = mSent.title;
            state.artist = mSent.artist;
            state.speed = mSent.speed;
            state.position = PartySync.target(mSent.position, mSent.at, now, true, mSent.speed);
            state.at = now;
        }
        if (mSent != null && now - mSent.at < HEARTBEAT_MS && mSent.videoId.equals(state.videoId)
                && mSent.playing == state.playing && Math.abs(mSent.speed - state.speed) < 0.001f
                && Math.abs(PartySync.target(mSent.position, mSent.at, now, mSent.playing, mSent.speed) - state.position) < 700) {
            return;
        }
        mSent = state;
        try {
            // The server stamps it when it arrives, half a round trip from now.
            mSocket.send(new JSONObject().put("t", "state").put("videoId", state.videoId).put("music", state.music)
                    .put("title", cut(state.title)).put("artist", cut(state.artist))
                    .put("position", PartySync.target(state.position, 0, mTrip / 2, state.playing, state.speed))
                    .put("playing", state.playing).put("speed", state.speed).toString());
        } catch (JSONException e) {
            Log.w(TAG, "send: " + e);
        }
    }

    private static String cut(@Nullable String text) {
        return text == null ? "" : text.length() > 120 ? text.substring(0, 120) : text;
    }

    @Nullable
    private State read(long now) {
        PlaybackView player = player();
        ExoPlayer exo = exo(player);
        Video video = player != null ? player.getVideo() : null;
        if (exo == null || video == null || video.videoId == null) return null;
        if (!VIDEO_ID.matcher(video.videoId).matches()) {
            if (!video.videoId.equals(mToldAbout)) MobileSnackbar.show(mApp, R.string.party_only_here);
            mToldAbout = video.videoId;
            return null;
        }
        mToldAbout = null;
        State state = new State();
        state.videoId = video.videoId;
        state.music = MeeTune.isMusic(video);
        state.title = video.getTitle();
        state.artist = video.getAuthor();
        state.at = now;
        state.speed = exo.getPlaybackParameters().speed;
        if (!video.videoId.equals(mSeen)) {
            mSeenAt = mSeen != null ? now : 0;
            mSeen = video.videoId;
        }
        if (exo.getPlaybackState() == Player.STATE_IDLE || now - mSeenAt < SWITCH_MS) { // the new video isn't in the player yet: guests can load too
            state.position = Math.max(0, video.pendingPosMs);
            return state;
        }
        state.position = exo.getCurrentPosition();
        if (exo.isPlaying()) {
            mStalledAt = 0;
            state.playing = true;
        } else if (exo.getPlayWhenReady() && exo.getPlaybackState() == Player.STATE_BUFFERING) {
            if (mStalledAt == 0) mStalledAt = now;
            state.playing = now - mStalledAt < STALL_MS;
        }
        return state;
    }

    /** A guest: opens what the host plays, and keeps in step with it. */
    private void follow() {
        State state = mState;
        if (state == null) return;
        long now = now();
        long target = PartySync.target(state.position, state.at, now + mClock, state.playing, state.speed);
        PlaybackView player = player();
        ExoPlayer exo = exo(player);
        if (!state.videoId.equals(mOpened)) {
            open(state, target, player, mOpened == null);
            return;
        }
        Video video = player != null ? player.getVideo() : null;
        if (exo == null || video == null || !state.videoId.equals(video.videoId)) {
            if (now - mOpenedAt > (exo == null || video == null ? CLOSED_MS : LEFT_MS)) leave(R.string.party_left);
            return;
        }
        if (exo.getPlaybackState() == Player.STATE_IDLE || now - mOpenedAt < SWITCH_MS) return; // still being fetched

        if (!state.playing) {
            if (player.getPlayWhenReady()) player.setPlayWhenReady(false);
            mStarted = false;
        } else if (!mStarted) { // once: a guest who pauses for themselves stays paused
            player.setPlayWhenReady(true);
            mStarted = true;
        }

        if (exo.getPlaybackState() != Player.STATE_READY && exo.getPlaybackState() != Player.STATE_ENDED) return;
        long length = exo.getDuration();
        if (video.isLive || exo.isCurrentMediaItemLive() || length <= 0) return; // each phone's own live edge
        long behind = target - exo.getCurrentPosition();
        if (Math.abs(behind) > PartySync.JUMP_MS) {
            mNudging = false;
            // Not past the end, and with a wait: a slow phone would jump, load, be late and jump again.
            if (target < length - 500 && now - mJumpedAt > mJumpWait) {
                mJumpWait = now - mJumpedAt < 2 * mJumpWait ? Math.min(30_000, mJumpWait * 2) : 4_000;
                mJumpedAt = now;
                SeekParameters own = exo.getSeekParameters();
                exo.setSeekParameters(SeekParameters.EXACT); // the player's own land on a keyframe, seconds early
                player.setPositionMs(state.playing ? target + Math.round(LEAD_MS * state.speed) : target);
                exo.setSeekParameters(own);
            }
            speed(exo, state.speed);
        } else if (state.playing && exo.isPlaying()) {
            float nudge = PartySync.nudge(behind, mNudging);
            mNudging = nudge != 1f;
            speed(exo, state.speed * nudge);
        }
    }

    /** On the player itself: the guest's own speeds stay as they set them. */
    private void speed(ExoPlayer exo, float speed) {
        PlaybackParameters now = exo.getPlaybackParameters();
        if (mOwnSpeed == null) mOwnSpeed = now;
        if (Math.abs(now.speed - speed) > 0.001f) exo.setPlaybackParameters(new PlaybackParameters(speed, now.pitch));
    }

    private void open(State state, long target, @Nullable PlaybackView player, boolean first) {
        mOpened = state.videoId;
        mOpenedAt = now();
        mStarted = mNudging = false;
        mJumpedAt = 0;
        mJumpWait = 4_000;
        Video playing = player != null ? player.getVideo() : null;
        if (playing != null && state.videoId.equals(playing.videoId)) return; // it plays here already
        Video video;
        if (state.music && !MeeTune.off(mApp)) {
            video = MeeTune.partySong(mApp, state.videoId, state.title, state.artist, target);
        } else {
            video = Video.from(state.videoId);
            video.title = state.title;
            video.author = state.artist;
            video.pendingPosMs = target;
        }
        PlaybackPresenter presenter = PlaybackPresenter.instance(mApp);
        // Later ones change in place, as the next video does: minimized or in the background it stays so.
        if (!first && player != null && player.isEngineInitialized()) presenter.onNewVideo(video);
        else presenter.openVideo(video);
        if (first) changed(mApp, 0);
    }
}
