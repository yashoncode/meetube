package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.time.Duration;

/**
 * MEETUBE(issue #632): the bar is away and one bubble is left at the right. The card rests over the
 * bubble on that side and at the bottom on the other, whichever side it was on when the bar left.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class MiniCardSwipeTest {
    private static final float LEFT = -592f; // the same 8 px margin from the other edge
    private static final float LOW = 100f;
    private static final float OVER_BUBBLE = 20f;

    private boolean mBarAway = true;
    private View mCard;
    private MiniCardSwipe mSwipe;

    @Before
    public void setUp() {
        Application app = RuntimeEnvironment.getApplication();
        MiniSize.setType(app, MiniSize.DEFAULT);
        FrameLayout parent = new FrameLayout(app);
        mCard = new View(app);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(392, 220);
        params.setMarginEnd(8);
        parent.addView(mCard, params);
        parent.layout(0, 0, 1000, 2000);
        mCard.layout(600, 1600, 992, 1820);
        mSwipe = MiniCardSwipe.attach(mCard, new MiniCardSwipe.Callback() {
            @Override
            public boolean canSwipe() {
                return true;
            }

            @Override
            public void onSwipedAway(float toTranslationX, long durationMs) {
                throw new AssertionError("a slow drag must not close the card");
            }

            @Override
            public float homeYAt(float x) {
                return !mBarAway ? 0f : x > -300f ? OVER_BUBBLE : LOW;
            }
        });
        mSwipe.followHome();
        settle();
    }

    @Test
    public void eachSideHasItsOwnHome() {
        assertRests(0f, OVER_BUBBLE);

        drag(LEFT, 0f); // straight across: not left hanging at the bubble's height
        assertRests(LEFT, LOW);

        drag(-LEFT, 0f); // let go on the bubble: up over it
        assertRests(0f, OVER_BUBBLE);
    }

    @Test
    public void theBarComingBackLiftsTheCardOffIt() {
        drag(LEFT, 0f);
        mBarAway = false;
        mSwipe.followHome();
        settle();
        assertRests(LEFT, 0f);
    }

    @Test
    public void aCardLeftHigherUpStaysThere() {
        drag(LEFT, -500f);
        assertRests(LEFT, OVER_BUBBLE - 500f);
        mBarAway = false;
        mSwipe.followHome();
        settle();
        assertRests(LEFT, OVER_BUBBLE - 500f);
    }

    private void assertRests(float x, float y) {
        assertEquals(x, mCard.getTranslationX(), 1f);
        assertEquals(y, mCard.getTranslationY(), 1f);
    }

    /** Drags by this much and holds still before letting go, so nothing is thrown. */
    private void drag(float dx, float dy) {
        long down = SystemClock.uptimeMillis();
        touch(down, MotionEvent.ACTION_DOWN, 700f, 1700f);
        for (int i = 1; i <= 10; i++) {
            touch(down, MotionEvent.ACTION_MOVE, 700f + dx * i / 10f, 1700f + dy * i / 10f);
        }
        for (int i = 0; i < 20; i++) {
            touch(down, MotionEvent.ACTION_MOVE, 700f + dx, 1700f + dy);
        }
        touch(down, MotionEvent.ACTION_UP, 700f + dx, 1700f + dy);
        settle();
    }

    private void touch(long down, int action, float x, float y) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        mSwipe.onTouch(mCard, event);
        event.recycle();
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));
    }
}
