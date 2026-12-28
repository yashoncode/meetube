package com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView;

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

/** A video paused while it was stuck started by itself when the internet came back. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class PausedWhileStuckTest {
    @Test
    public void neitherPauseNorTheReturningNetworkRetriesIt() {
        List<String> notices = new ArrayList<>();
        PlaybackView player = (PlaybackView) Proxy.newProxyInstance(PlaybackView.class.getClassLoader(),
                new Class<?>[]{PlaybackView.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getPlayWhenReady": return false;
                        case "getVideo": return null;
                        case "showPlaybackNotice": notices.add(String.valueOf(args[0])); return null;
                        default: throw new AssertionError("Unexpected recovery call: " + method.getName());
                    }
                });
        ErrorFixerController controller = new ErrorFixerController() {
            @Override public Context getContext() { return RuntimeEnvironment.getApplication(); }
            @Override public PlaybackView getPlayer() { return player; }
        };
        ReflectionHelpers.setField(controller, "mErrorCapped", true);
        ReflectionHelpers.setField(controller, "mAutoRetryAttempt", 5); // spent: opening the app would retry

        controller.onPauseClicked();
        controller.onViewResumed();
        ReflectionHelpers.callInstanceMethod(controller, "requestAutoRetry",
                ReflectionHelpers.ClassParameter.from(String.class, "network"),
                ReflectionHelpers.ClassParameter.from(boolean.class, true));

        assertTrue(controller.waitsForPlay()); // still stuck, so Play retries it
        assertEquals(5, (int) ReflectionHelpers.getField(controller, "mAutoRetryAttempt"));
        assertEquals(1, notices.size());
    }
}
