package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.view.WindowManager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** MEETUBE(issue #591): on Android 8 the player's window stays under the screens opened after it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 26, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class CoveringScreensTest {
    private final Application.ActivityLifecycleCallbacks[] mCallbacks = new Application.ActivityLifecycleCallbacks[1];

    @Test
    public void onlyScreensOpenedAfterThePlayerStepAsideAndComeBack() {
        CoveringScreens.install(new Application() {
            @Override public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback) {
                mCallbacks[0] = callback;
            }
        });
        Activity home = Robolectric.buildActivity(Activity.class).get();
        MobilePlaybackActivity player = Robolectric.buildActivity(MobilePlaybackActivity.class).get();
        Activity search = Robolectric.buildActivity(Activity.class).get();
        for (Activity activity : new Activity[] {home, player, search}) {
            mCallbacks[0].onActivityCreated(activity, null);
        }

        mCallbacks[0].onActivityResumed(player);
        assertShown(home, true);
        assertShown(player, true);
        assertShown(search, false);

        mCallbacks[0].onActivityResumed(search);
        assertShown(search, true);
    }

    private static void assertShown(Activity activity, boolean shown) {
        WindowManager.LayoutParams attrs = activity.getWindow().getAttributes();
        int noInput = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        assertEquals(shown ? 1f : 0f, attrs.alpha, 0f);
        assertEquals(shown ? 0 : noInput, attrs.flags & noInput);
    }
}
