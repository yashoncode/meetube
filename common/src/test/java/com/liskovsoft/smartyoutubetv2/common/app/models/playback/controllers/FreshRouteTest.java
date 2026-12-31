package com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Context;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/** MEETUBE(issue #845): the first long stall of a video leaves its connection and links; the next lowers the quality. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class FreshRouteTest {
    private final List<String> calls = new ArrayList<>();
    private final Video video = new Video();
    private boolean playing = true;
    private final PlaybackView player = (PlaybackView) Proxy.newProxyInstance(PlaybackView.class.getClassLoader(),
            new Class<?>[] {PlaybackView.class}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "leaveSlowRoute": case "getVideoFormats": // asked for first when lowering the quality
                        calls.add(method.getName());
                        return null;
                    case "allowsAutomaticSourceRecovery": return true;
                    case "getPlayWhenReady": return playing;
                    case "getHistoryPositionMs": return 1_500_000L;
                }
                Class<?> type = method.getReturnType();
                return type == boolean.class ? (Object) false : type == int.class ? (Object) 0
                        : type == long.class ? (Object) 0L : type == float.class ? (Object) 0f : null;
            });
    private final ErrorFixerController controller = new ErrorFixerController() {
        @Override public Context getContext() { return RuntimeEnvironment.getApplication(); }
        @Override public PlaybackView getPlayer() { return player; }
        @Override public Video getVideo() { return video; }
    };

    @Before
    public void setUp() {
        video.videoId = "slow-4k";
        ReflectionHelpers.setField(controller, "mVideoLoaderController", new VideoLoaderController() {
            @Override public void reloadVideoAfterUrlRemint() { calls.add("reload"); }
        });
    }

    @Test
    public void onlyTheSecondStallLowersTheQuality() {
        controller.onLongBuffering();
        assertEquals(List.of("leaveSlowRoute", "reload"), calls);

        controller.onNewVideo(video); // that reload landing
        controller.onPlay();
        controller.onLongBuffering();
        assertEquals(List.of("leaveSlowRoute", "reload", "getVideoFormats"), calls);
    }

    @Test
    public void theReloadGoesOnFromTheSameSpot() {
        controller.onLongBuffering();
        assertEquals(1_500_000L, video.pendingPosMs);
    }

    @Test
    public void oneThatWasPausedStaysPaused() {
        playing = false;
        controller.onLongBuffering();
        assertEquals(List.of(), calls);
    }

    @Test
    public void openedAgainByTheUserItHasItsTurnAgain() {
        controller.onLongBuffering();
        controller.onNewVideo(video);
        controller.onPlay();
        calls.clear();

        controller.onNewVideo(video);
        controller.onLongBuffering();
        assertEquals(List.of("leaveSlowRoute", "reload"), calls);
    }

    @Test
    public void aLiveStreamGoesStraightToTheQuality() {
        video.isLive = true;
        controller.onLongBuffering();
        assertEquals(List.of("getVideoFormats"), calls);
    }
}
