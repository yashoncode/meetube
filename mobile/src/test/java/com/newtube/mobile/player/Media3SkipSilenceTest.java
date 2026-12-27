package com.newtube.mobile.player;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Context;

import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.listener.PlayerEventListener;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class Media3SkipSilenceTest {
    private final List<Boolean> skipCalls = new ArrayList<>();
    private Context context;
    private Media3PlayerController controller;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("meetube_audio", Context.MODE_PRIVATE).edit().clear().commit();
        PlayerEventListener listener = (PlayerEventListener) Proxy.newProxyInstance(
                PlayerEventListener.class.getClassLoader(), new Class<?>[] {PlayerEventListener.class},
                (proxy, method, args) -> null);
        controller = new Media3PlayerController(context, listener);
        ExoPlayer player = (ExoPlayer) Proxy.newProxyInstance(ExoPlayer.class.getClassLoader(),
                new Class<?>[] {ExoPlayer.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "setSkipSilenceEnabled": skipCalls.add((Boolean) args[0]); return null;
                        case "getAudioSessionId": return 0;
                        case "getPlaybackState": return Player.STATE_IDLE;
                        case "getPlayWhenReady": return false;
                        case "addListener": case "addAnalyticsListener":
                        case "removeListener": case "removeAnalyticsListener":
                        case "clearMediaItems": case "clearVideoSurface":
                        case "stop": case "release": return null;
                        case "isPlaying": return false;
                        default: throw new AssertionError("Unexpected player call: " + method.getName());
                    }
                });
        controller.setPlayer(player);
    }

    @After
    public void tearDown() {
        controller.release();
    }

    private static Video video(boolean live, boolean shorts) {
        Video v = new Video();
        v.videoId = "abc";
        v.isLive = live;
        v.isShorts = shorts;
        return v;
    }

    @Test
    public void togglingWhileAVideoPlaysAppliesAtOnce() {
        controller.setVideo(video(false, false));
        assertEquals(java.util.Arrays.asList(false, false), skipCalls); // setPlayer + setVideo, default off
        AudioPreferences.setSkipSilenceEnabled(context, true);
        assertEquals(Boolean.TRUE, skipCalls.get(skipCalls.size() - 1));
    }

    @Test
    public void liveShortsAndVoiceOverTurnItOff() {
        AudioPreferences.setSkipSilenceEnabled(context, true);
        controller.setVideo(video(false, false));
        assertEquals(Boolean.TRUE, skipCalls.get(skipCalls.size() - 1));
        controller.setVideo(video(true, false));
        assertEquals(Boolean.FALSE, skipCalls.get(skipCalls.size() - 1));
        controller.setVideo(video(false, true));
        assertEquals(Boolean.FALSE, skipCalls.get(skipCalls.size() - 1));
        controller.setVideo(video(false, false));
        assertEquals(Boolean.TRUE, skipCalls.get(skipCalls.size() - 1));
        controller.setVideo(video(true, false));
        assertEquals(Boolean.FALSE, skipCalls.get(skipCalls.size() - 1));
        controller.setVideo(video(false, true));
        assertEquals(Boolean.FALSE, skipCalls.get(skipCalls.size() - 1));
        controller.setVideo(video(false, false));
        assertEquals(Boolean.TRUE, skipCalls.get(skipCalls.size() - 1));
        controller.setVoiceOverActive(true);
        assertEquals(Boolean.FALSE, skipCalls.get(skipCalls.size() - 1));
        controller.setVoiceOverActive(false);
        assertEquals(Boolean.TRUE, skipCalls.get(skipCalls.size() - 1));
    }
}
