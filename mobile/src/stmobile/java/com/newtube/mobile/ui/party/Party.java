package com.newtube.mobile.ui.party;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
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

import com.liskovsoft.sharedutils.okhttp.PublicDnsResolver;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.menu.VideoMenuPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.MobileSnackbar;
import com.newtube.mobile.ui.meetune.MeeTune;
import com.newtube.mobile.ui.playback.MobilePlaybackActivity;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Dns;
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
    /** A video the guest opened, or a player closed, for this long: they went their own way. */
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
    /** Only the host has it; a guest gets one when the host stays away and the party goes on with them. */
    @Nullable private String mKey;
    @Nullable private WebSocket mSocket;
    private int mRetries;
    boolean mConnected;
    int mPeople;
    /** Everyone's, "" for who gave none; the host first when it is here. */
    List<String> mNames = Collections.emptyList();
    boolean mHostHere = true;

    /** One of the party's up next list. */
    static final class Choice {
        String id, videoId, title, artist, by;
        boolean music, mine;
        /** Made when it goes into the host's own queue. */
        @Nullable Video video;
    }

    /** What was written, oldest first; null until the relay says it has the chat. */
    @Nullable List<PartyChat.Line> mChat;
    /** This phone's number in the chat, and the last message its viewer saw. */
    int mYou = -1;
    private int mSeenLine;
    private final java.util.ArrayDeque<Long> mSaid = new java.util.ArrayDeque<>();
    /** The chat, while it shows: told of every change. */
    @Nullable static Runnable sChat;

    List<Choice> mChoices = Collections.emptyList();
    /** Friends may add to the list too, not only the host. */
    boolean mOpenToAll = true;
    /** The relay knows this phone's choices by it, across reconnects. */
    private final String mMe;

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
    /** When the player was first seen without the party's video, 0 while it has it. */
    private long mOpenedAt, mAwayAt;
    private boolean mStarted, mNudging;
    /** A guest who opened something else, or closed the player: still in the party, not following it. */
    boolean mAway;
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
        SharedPreferences prefs = prefs(context);
        String me = prefs.getString("me", null);
        if (me == null) prefs.edit().putString("me", me = java.util.UUID.randomUUID().toString()).apply();
        mMe = me;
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

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("party", Context.MODE_PRIVATE);
    }

    /** What friends see this phone's viewer as; "" until they were asked. */
    static String name(Context context) {
        return prefs(context).getString("name", "");
    }

    static void setName(Context context, String name) {
        prefs(context).edit().putString("name", name).apply();
    }

    /** The code of the party the app was in when it was closed or killed, else null. */
    @Nullable
    static String unfinished(Context context) {
        SharedPreferences prefs = prefs(context);
        return sParty == null && System.currentTimeMillis() - prefs.getLong("at", 0) < 24 * 60 * 60_000L ? prefs.getString("code", null) : null;
    }

    static void rejoin(Context context) {
        String code = unfinished(context);
        if (code != null) enter(new Party(context, code, prefs(context).getString("key", null)));
    }

    private void remember() {
        prefs(mApp).edit().putString("code", mCode).putString("key", mKey).putLong("at", System.currentTimeMillis()).apply();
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
        start(context.getApplicationContext(), true);
    }

    private static void start(Context app, boolean again) {
        Request request = new Request.Builder().url(RELAY + "/new").post(RequestBody.create(new byte[0], null)).build();
        client().newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                Log.w(TAG, "start: " + e);
                sPublicDns = !sPublicDns;
                if (again) MAIN.postDelayed(() -> start(app, false), 1_500); // a network that just dropped
                else MAIN.post(() -> changed(app, R.string.party_failed));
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
                    MAIN.post(() -> changed(app, R.string.party_busy)); // it was reached, and said no
                }
            }
        });
    }

    static void join(Context context, String code) {
        enter(new Party(context, code, null));
    }

    private static void enter(Party party) {
        if (sParty != null) sParty.leave(0);
        sParty = party;
        party.remember();
        party.roles();
        party.connect();
        MAIN.post(party.mTick);
        changed(party.mApp, 0);
    }

    /** The host ends the party for everyone, a guest only goes. {@code message}: why, 0 when they chose to. */
    void leave(int message) {
        if (sParty != this) return;
        Log.i(TAG, "leave: " + (message != 0 ? mApp.getResources().getResourceEntryName(message) : "chosen")
                + " host=" + isHost() + " connected=" + mConnected + " people=" + mPeople);
        sParty = null;
        prefs(mApp).edit().remove("code").remove("key").remove("at").apply();
        roles();
        dropQueued(Collections.emptyList());
        MAIN.removeCallbacks(mTick);
        MAIN.removeCallbacks(mConnect);
        WebSocket socket = mSocket;
        mSocket = null;
        if (socket != null) {
            if (isHost() && message == 0) socket.send("{\"t\":\"end\"}");
            socket.close(1000, null);
        }
        ownSpeed();
        changed(mApp, message);
    }

    private void ownSpeed() {
        ExoPlayer exo = exo(player());
        if (mOwnSpeed != null && exo != null) exo.setPlaybackParameters(mOwnSpeed);
        mOwnSpeed = null;
    }

    /** Tells the app what this phone is in the party now. */
    private void roles() {
        boolean on = sParty == this;
        PlaybackPresenter.sPartyGuest = on && !isHost() && !mAway;
        VideoMenuPresenter.sPartyAddTitle = mApp.getString(R.string.party_add);
        VideoMenuPresenter.sPartyAdd = on && canAdd() ? video ->
                add(video.videoId, video.getTitle(), video.getAuthor(), MeeTune.isMusic(video)) : null;
    }

    private void setAway(boolean away) {
        mAway = away;
        if (away) ownSpeed();
        else mOpened = null; // follow() opens what plays there now
        mAwayAt = 0;
        roles();
        tell("away", "on", away);
        changed(mApp, 0);
    }

    /** Back to what the host plays. */
    void catchUp() {
        if (mAway) setAway(false);
    }

    // ------------------------------------------------------------------ the chat

    /** False when too much was written just now: the relay would drop it. */
    boolean say(String text) {
        if (text.isEmpty() || !mConnected || !mayChat()) return false;
        tell("say", "text", text);
        return true; // it shows once the relay sends it to everyone
    }

    void react(PartyChat.Line line, String emoji) {
        if (!mayChat()) return;
        try {
            send(new JSONObject().put("t", "react").put("id", line.id).put("e", emoji));
        } catch (JSONException e) {
            Log.w(TAG, "react: " + e);
        }
    }

    void unsay(PartyChat.Line line) {
        if (mayChat()) tell("unsay", "id", line.id);
    }

    private boolean mayChat() {
        long now = now();
        while (!mSaid.isEmpty() && now - mSaid.peek() > 11_000) mSaid.poll();
        if (mSaid.size() >= 10) return false; // the relay drops what comes after 12 in 10 seconds
        mSaid.add(now);
        return true;
    }

    void chatSeen() {
        if (mChat != null && !mChat.isEmpty()) mSeenLine = Math.max(mSeenLine, mChat.get(mChat.size() - 1).id);
        lightParty();
    }

    /** Written by others since the chat was last open. */
    public static int unread() {
        int unread = 0;
        if (sParty != null && sParty.mChat != null) {
            for (PartyChat.Line line : sParty.mChat) if (line.id > sParty.mSeenLine && line.by != sParty.mYou) unread++;
        }
        return unread;
    }

    private static PartyChat.Line line(JSONObject m) throws JSONException {
        PartyChat.Line line = new PartyChat.Line();
        line.id = m.getInt("id");
        line.by = m.getInt("p");
        line.name = m.optString("name");
        line.text = m.getString("text");
        line.reactions = reactions(m.optJSONObject("r"));
        return line;
    }

    private static java.util.Map<String, List<Integer>> reactions(@Nullable JSONObject r) throws JSONException {
        java.util.Map<String, List<Integer>> all = new java.util.LinkedHashMap<>();
        for (java.util.Iterator<String> i = r != null ? r.keys() : Collections.<String>emptyIterator(); i.hasNext(); ) {
            String emoji = i.next();
            List<Integer> who = new ArrayList<>();
            for (int k = 0; k < r.getJSONArray(emoji).length(); k++) who.add(r.getJSONArray(emoji).getInt(k));
            all.put(emoji, who);
        }
        return all;
    }

    private void hearChat(JSONObject m) throws JSONException {
        String type = m.getString("t");
        if (type.equals("chat")) {
            boolean first = mChat == null;
            mYou = m.getInt("you");
            mChat = new ArrayList<>();
            org.json.JSONArray items = m.getJSONArray("items");
            for (int i = 0; i < items.length(); i++) mChat.add(line(items.getJSONObject(i)));
            if (first) chatSeen(); // said before this phone came: no news
        } else if (mChat == null) {
            return;
        } else if (type.equals("say")) {
            PartyChat.Line line = line(m);
            mChat.add(line);
            if (mChat.size() > 200) mChat.remove(0);
            if (sChat == null && line.by != mYou) PartyChat.bubble(line);
        } else {
            for (int i = 0; i < mChat.size(); i++) {
                if (mChat.get(i).id != m.getInt("id")) continue;
                if (type.equals("react")) mChat.get(i).reactions = reactions(m.getJSONObject("r"));
                else mChat.remove(i);
                break;
            }
        }
        if (sChat != null && MobileSnackbar.front() != null) chatSeen();
        changed(mApp, 0);
    }

    // ------------------------------------------------------------------ the up next list

    boolean canAdd() {
        return isHost() || mOpenToAll;
    }

    /** From MeeTune's song menu. */
    public static boolean addSong(String videoId, String title, @Nullable String artist) {
        return sParty != null && sParty.add(videoId, title, artist, true);
    }

    /** Whether the menus offer Add to party. */
    public static boolean takesSongs() {
        return sParty != null && sParty.canAdd();
    }

    private boolean add(String videoId, String title, @Nullable String artist, boolean music) {
        int why = R.string.party_added;
        if (videoId == null || !VIDEO_ID.matcher(videoId).matches()) why = R.string.party_only_here;
        else if (!canAdd()) why = R.string.party_host_chooses;
        else if (!mConnected) why = R.string.party_connecting;
        else if (mChoices.size() >= 50) why = R.string.party_list_full;
        for (Choice choice : mChoices) if (choice.videoId.equals(videoId)) why = R.string.party_added_before;
        if (why == R.string.party_added) {
            try {
                send(new JSONObject().put("t", "add").put("videoId", videoId).put("title", cut(title))
                        .put("artist", cut(artist)).put("music", music));
            } catch (JSONException e) {
                Log.w(TAG, "add: " + e);
            }
        }
        MobileSnackbar.show(mApp, why);
        return why == R.string.party_added;
    }

    void remove(Choice choice) {
        tell("remove", "id", choice.id);
    }

    /** The host: only they choose what plays next, or everyone. */
    void openToAll(boolean open) {
        tell("lock", "on", !open);
    }

    /** The host plays one of the list right away. */
    void play(Choice choice) {
        PlaybackPresenter.instance(mApp).openVideo(video(choice));
    }

    private Video video(Choice choice) {
        if (choice.video == null) {
            if (choice.music && !MeeTune.off(mApp)) {
                choice.video = MeeTune.partyNext(mApp, choice.videoId, choice.title, choice.artist);
            } else {
                choice.video = Video.from(choice.videoId);
                choice.video.title = choice.title;
                choice.video.author = choice.artist;
            }
            choice.video.fromQueue = true;
        }
        return choice.video;
    }

    /** What the party put into this phone's own queue. */
    private final List<Video> mQueued = new ArrayList<>();

    private void dropQueued(List<Choice> kept) {
        Playlist playlist = Playlist.instance();
        for (Video video : new ArrayList<>(mQueued)) {
            boolean stays = false;
            for (Choice choice : kept) stays |= choice.videoId.equals(video.videoId);
            if (stays) continue;
            mQueued.remove(video);
            if (playlist.containsAfterCurrent(video)) playlist.remove(video); // not the one that plays now
        }
    }

    /** The host: the list's first is the player's next, as with Play next in a video's menu; its own queue goes on after. */
    private void queueNext(String playing) {
        Choice next = null;
        for (Choice choice : mChoices) {
            if (!choice.videoId.equals(playing)) {
                next = choice;
                break;
            }
        }
        Playlist playlist = Playlist.instance();
        Video current = playlist.getCurrent(), after = playlist.getNext();
        if (next == null || current == null || !playing.equals(current.videoId)
                || after != null && next.videoId.equals(after.videoId)) return;
        playlist.preserveCurrentNextForQueue();
        playlist.next(video(next));
        mQueued.add(video(next));
    }

    private static void lightParty() {
        android.app.Activity front = MobileSnackbar.front();
        if (front != null) com.newtube.mobile.ui.playback.WatchLook.lightParty(front);
    }

    private static void changed(Context context, int message) {
        lightParty();
        com.newtube.mobile.ui.playback.MiniPlayerBridge.applySkipSilence(); // off in a party, back after it
        if (sParty == null) PartyChat.hideBubble();
        if (sChat != null) sChat.run();
        if (sSheet != null) sSheet.accept(message); // a snackbar would lie under it
        else if (message != 0 && sChat != null) android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show(); // and under the chat
        else if (message != 0) MobileSnackbar.show(context, message);
    }

    // ------------------------------------------------------------------ the socket

    /** Some networks answer wrongly for the relay's name: every failed try asks the other way next time. */
    private static volatile boolean sPublicDns;

    private static OkHttpClient client() {
        if (sClient == null) {
            sClient = new OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS)
                    .dns(host -> {
                        if (!sPublicDns) {
                            try {
                                return Dns.SYSTEM.lookup(host);
                            } catch (UnknownHostException e) {
                                Log.w(TAG, "dns: " + e);
                            }
                        }
                        return PublicDnsResolver.cloudflare().lookup(host);
                    }).build();
        }
        return sClient;
    }

    private void send(JSONObject message) {
        if (mSocket != null) mSocket.send(message.toString());
    }

    private void tell(String type, String key, Object value) {
        try {
            send(new JSONObject().put("t", type).put(key, value));
        } catch (JSONException e) {
            Log.w(TAG, type + ": " + e);
        }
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
                        socket.send(new JSONObject().put("t", "name").put("name", name(mApp))
                                .put("v", 2).put("me", mMe).put("chat", 1).toString());
                    } catch (JSONException e) {
                        Log.w(TAG, "name: " + e);
                    }
                    if (mAway) tell("away", "on", true);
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
                    else {
                        if (response == null) sPublicDns = !sPublicDns;
                        retry();
                    }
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
                mNames = new ArrayList<>();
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
            case "queue":
                List<Choice> choices = new ArrayList<>();
                org.json.JSONArray items = m.getJSONArray("items");
                for (int i = 0; i < items.length(); i++) {
                    JSONObject item = items.getJSONObject(i);
                    Choice choice = new Choice();
                    choice.id = item.getString("id");
                    choice.videoId = item.getString("videoId");
                    if (!VIDEO_ID.matcher(choice.videoId).matches()) continue;
                    choice.title = item.optString("title");
                    choice.artist = item.optString("artist");
                    choice.by = item.optString("by");
                    choice.music = item.optBoolean("music");
                    choice.mine = mMe.equals(item.optString("me"));
                    choices.add(choice);
                }
                mChoices = choices;
                mOpenToAll = m.optBoolean("open", true);
                if (isHost()) dropQueued(choices);
                roles();
                changed(mApp, 0);
                break;
            case "host":
                boolean lead = m.getBoolean("on");
                Log.i(TAG, "host: " + lead);
                mKey = lead ? m.getString("key") : null;
                remember();
                mAway = false;
                mSent = null;
                mAwayAt = 0;
                if (lead) ownSpeed();
                else {
                    mOpened = null; // the party went on: to where it is now
                    dropQueued(Collections.emptyList());
                }
                roles();
                changed(mApp, lead ? R.string.party_you_host : R.string.party_not_host);
                break;
            case "chat":
            case "say":
            case "react":
            case "unsay":
                hearChat(m);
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
        if (state != null) queueNext(state.videoId);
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
        if (state == null || mAway) return;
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
            if (mAwayAt == 0) mAwayAt = now;
            if (now - mAwayAt > (exo == null || video == null ? CLOSED_MS : LEFT_MS)) {
                Log.i(TAG, "away: player=" + (exo != null) + " video=" + (video != null ? video.videoId : null));
                setAway(true);
                if (sSheet == null) MobileSnackbar.show(mApp, mApp.getString(R.string.party_away),
                        mApp.getString(R.string.party_catch_up), this::catchUp);
            }
            return;
        }
        mAwayAt = 0;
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
        mAwayAt = 0;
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
