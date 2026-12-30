package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** A held finger slides through Speed mode's stops. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, application = android.app.Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class SpeedModeViewTest {
    @Test
    public void slidesThroughTheSpeedsAndTurnsBackAtOnceFromPastTheEnd() {
        SpeedModeView view = new SpeedModeView(RuntimeEnvironment.getApplication(), null);
        float stop = 31 * RuntimeEnvironment.getApplication().getResources().getDisplayMetrics().density;

        assertEquals(2f, view.start(2f, 100, 0), 0);
        assertEquals("2x", view.label());
        assertFalse(view.slideTo(100 + stop * 0.4f, 0));
        assertTrue(view.slideTo(100 + stop, 0));
        assertEquals(2.5f, view.speed(), 0);

        view.slideTo(100 + stop * 40, 0); // far past 5x
        assertEquals(5f, view.speed(), 0);
        assertTrue(view.slideTo(100 + stop * 39, 0)); // one stop back is one speed back
        assertEquals(4f, view.speed(), 0);

        view.slideTo(-stop * 40, 0);
        assertEquals(0.25f, view.speed(), 0); // slower than normal too
        assertEquals(3f, view.start(3.25f, 0, 0), 0); // a video already faster than 2x
    }

    @Test
    public void openedFromTheMenuItTakesTheTouchesAndGoesBackToNormalSpeed() {
        android.content.Context context = RuntimeEnvironment.getApplication();
        SpeedModeView view = new SpeedModeView(context, null);
        new android.widget.FrameLayout(context).addView(view);
        float dp = context.getResources().getDisplayMetrics().density;
        view.start(2f, 0, 0);
        assertFalse(touch(view, 0, 0)); // a hold's touches are the video's

        int[] picks = {0};
        view.open(1.25f, (picked, up) -> picks[0] += picked ? 1 : 0);
        assertTrue(touch(view, 0, (32.5f + 31 * 6) * dp)); // tap a stop
        assertEquals(2.5f, view.speed(), 0);
        touch(view, 2, -500);
        assertEquals(0.25f, view.speed(), 0);
        touch(view, 1, -500);
        assertEquals(2, picks[0]);
        view.open(1.25f, (picked, up) -> picks[0] += picked ? 1 : 0);
        touch(view, 0, (32.5f + 31 * 3) * dp); // from between two stops, the nearest is a pick too
        assertEquals(3, picks[0]);
    }

    @Test
    public void pulledDownItLocksTheSpeedAndLetsGoOfItBackUp() {
        SpeedModeView view = new SpeedModeView(RuntimeEnvironment.getApplication(), null);
        float dp = RuntimeEnvironment.getApplication().getResources().getDisplayMetrics().density;
        view.start(2f, 100 * dp, 100 * dp);
        view.slideTo(131 * dp, 120 * dp); // a slide that sinks a little is no pull
        assertEquals(2.5f, view.speed(), 0);
        assertFalse(view.isLocking());

        assertFalse(view.slideTo(131 * dp, 180 * dp));
        assertFalse(view.slideTo(155 * dp, 220 * dp)); // drifting sideways on the way down
        assertTrue(view.isLocking());
        assertEquals(2.5f, view.speed(), 0);
        view.slideTo(155 * dp, 205 * dp);
        assertTrue(view.isLocking());
        view.slideTo(155 * dp, 170 * dp);
        assertFalse(view.isLocking());

        view.slideTo(155 * dp, 400 * dp);
        assertTrue(view.isLocking());
        view.start(2f, 0, 0); // the next hold starts unlocked
        assertFalse(view.isLocking());
    }

    private static boolean touch(SpeedModeView view, int action, float x) {
        return view.onTouchEvent(android.view.MotionEvent.obtain(0, 0, action, x, 10, 0));
    }
}
