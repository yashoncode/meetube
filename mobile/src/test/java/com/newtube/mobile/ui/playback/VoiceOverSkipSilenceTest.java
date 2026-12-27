package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Context;

import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.listener.PlayerEventListener;
import com.newtube.mobile.player.AudioPreferences;
import com.newtube.mobile.player.Media3PlayerController;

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

/**
 * MEETUBE(skip silence): VoiceOver's states must suppress silence cutting while its second player is
 * in step with the video, and give it back on stop, fail and release.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class VoiceOverSkipSilenceTest {
    private final List<Boolean> skipCalls = new ArrayList<>();
    private Context context;
    private Media3PlayerController controller;
    private VoiceOver voiceOver;
    /** Media3PlayerController keeps the current video weakly; hold the only strong reference. */
    private Video shown;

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
        shown = new Video();
        shown.videoId = "abc";
        controller.setVideo(shown);
        AudioPreferences.setSkipSilenceEnabled(context, true);
        assertEquals(Boolean.TRUE, skipCalls.get(skipCalls.size() - 1));
        voiceOver = new VoiceOver(context, new VoiceOver.Host() {
            @Override public Media3PlayerController controller() { return controller; }
            @Override public MediaItemFormatInfo formatInfo() { return null; }
            @Override public String videoId() { return "abc"; }
            @Override public void onVoiceOverChanged() {}
        });
    }

    @After
    public void tearDown() {
        voiceOver.release();
        controller.release();
    }

    @Test
    public void activeStatesSuppressSkippingAndEndRestoresIt() {
        int[] active = {VoiceOver.ASKING, VoiceOver.SENDING_AUDIO, VoiceOver.TRANSLATING,
                VoiceOver.PLAYING, VoiceOver.PLAYING_PART};
        for (int state : active) {
            voiceOver.setState(state, -1);
            assertEquals("state " + state, Boolean.FALSE, skipCalls.get(skipCalls.size() - 1));
        }
        voiceOver.stop();
        assertEquals(Boolean.TRUE, skipCalls.get(skipCalls.size() - 1));
        voiceOver.setState(VoiceOver.ASKING, -1);
        assertEquals(Boolean.FALSE, skipCalls.get(skipCalls.size() - 1));
        voiceOver.setState(VoiceOver.FAILED, -1);
        assertEquals(Boolean.TRUE, skipCalls.get(skipCalls.size() - 1));
        voiceOver.setState(VoiceOver.PLAYING, -1);
        assertEquals(Boolean.FALSE, skipCalls.get(skipCalls.size() - 1));
        voiceOver.release();
        assertEquals(Boolean.TRUE, skipCalls.get(skipCalls.size() - 1));
    }
}
