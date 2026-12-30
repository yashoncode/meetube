package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ProgressBar;

import androidx.media3.common.Player;

import com.liskovsoft.smartyoutubetv2.tv.R;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.lang.reflect.Proxy;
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

    /** The sound goes down only as the card leaves the screen, and comes back when it is let go short of closing. */
    @Test
    public void theSoundLeavesWithTheCard() {
        float[] sound = {1f, 1f}; // now, lowest
        mSwipe.mSound = (shown, ms) -> {
            sound[0] = shown;
            sound[1] = Math.min(sound[1], shown);
        };
        drag(LEFT, 0f); // to the other corner: on the screen all the way
        assertEquals(1f, sound[1], 0.01f);
        drag(-106f, 0f); // from 8 px in to a quarter of its width past the edge
        assertEquals(0.75f, sound[1], 0.02f);
        assertEquals(1f, sound[0], 0f);
    }

    /** A finger near the progress bar seeks; it neither moves the card nor leaves a tap to open the video. */
    @Test
    public void theProgressBarSeeks() {
        Application app = RuntimeEnvironment.getApplication();
        FrameLayout card = new FrameLayout(app);
        ProgressBar bar = new ProgressBar(app, null, android.R.attr.progressBarStyleHorizontal);
        bar.setId(R.id.mobile_mini_progress);
        bar.setMax(1000);
        card.addView(bar, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 2, Gravity.BOTTOM));
        ((FrameLayout) mCard.getParent()).addView(card, new FrameLayout.LayoutParams(400, 200));
        card.layout(0, 0, 400, 200);
        MiniCardSwipe swipe = MiniCardSwipe.attach(card, new MiniCardSwipe.Callback() {
            @Override
            public boolean canSwipe() {
                return true;
            }

            @Override
            public void onSwipedAway(float toTranslationX, long durationMs) {
                throw new AssertionError("a seek must not close the card");
            }

            @Override
            public float homeYAt(float x) {
                return 0f;
            }
        });
        long[] soughtTo = {-1};
        swipe.mPlayer = () -> (Player) Proxy.newProxyInstance(Player.class.getClassLoader(),
                new Class<?>[] {Player.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getDuration": return 100_000L;
                        case "isCurrentMediaItemSeekable": return true;
                        case "seekTo": soughtTo[0] = (long) args[0]; return null;
                        default: throw new AssertionError(method);
                    }
                });

        assertTrue(swipe.onTouch(card, at(MotionEvent.ACTION_DOWN, 100f, 190f)));
        assertTrue(swipe.isScrubbing());
        swipe.onTouch(card, at(MotionEvent.ACTION_MOVE, 300f, 120f)); // it may stray off the bar
        assertEquals(750, bar.getProgress());
        assertEquals(-1, soughtTo[0]);
        swipe.onTouch(card, at(MotionEvent.ACTION_UP, 300f, 120f));
        assertEquals(75_000, soughtTo[0]);
        assertFalse(swipe.isScrubbing());
        assertEquals(0f, card.getTranslationX(), 0f);

        assertFalse(swipe.onTouch(card, at(MotionEvent.ACTION_DOWN, 100f, 100f))); // the picture: a tap, as before
        assertFalse(swipe.isScrubbing());
    }

    private static MotionEvent at(int action, float x, float y) {
        return MotionEvent.obtain(0, SystemClock.uptimeMillis(), action, x, y, 0);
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
