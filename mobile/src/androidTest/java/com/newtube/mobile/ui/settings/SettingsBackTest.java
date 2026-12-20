package com.newtube.mobile.ui.settings;

import static org.junit.Assert.assertEquals;

import android.app.Instrumentation;
import android.content.Intent;
import android.os.SystemClock;
import android.view.ViewGroup;

import androidx.activity.BackEventCompat;
import androidx.activity.OnBackPressedDispatcher;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;

import com.liskovsoft.smartyoutubetv2.tv.R;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Back swipes on Settings > Customization > Theme, sent the way {@code BackFeed} sends them. A quick
 * flick is let go before the slide has drawn its first frame: the page then stayed on screen for good.
 */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 34)
public class SettingsBackTest {
    /** Longer than any slide, shorter than the second a Back once waited for one that never ended. */
    private static final long SLIDE_MS = 900;

    private final Instrumentation mTest = InstrumentationRegistry.getInstrumentation();
    private MobileSettingsActivity mScreen;

    @Before
    public void openTwoPagesDeep() {
        Intent intent = MobileSettingsActivity.intent(mTest.getTargetContext(), SettingsPages.CUSTOMIZE);
        Instrumentation.ActivityMonitor opened = mTest.addMonitor(MobileSettingsActivity.class.getName(), null, false);
        mTest.getTargetContext().startActivity(intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK));
        mScreen = (MobileSettingsActivity) opened.waitForActivityWithTimeout(5_000);
        mTest.removeMonitor(opened);
        SystemClock.sleep(SLIDE_MS); // on screen
        onMain(() -> mScreen.openPage(page(), SettingsPages.CUSTOMIZE_THEME));
        SystemClock.sleep(SLIDE_MS); // the page's own way in is over
        settles(2);
    }

    @After
    public void close() {
        onMain(() -> mScreen.finishAndRemoveTask()); // not finish(): that brings Home up over the next test
    }

    @Test
    public void quickFlickGoesBackOnePage() {
        onMain(() -> {
            swipe();
            back().onBackPressed();
        });
        settles(1);
        SystemClock.sleep(1500);
        settles(1); // and no second page went with it
    }

    @Test
    public void twoQuickFlicksGoBackTwoPages() {
        onMain(() -> {
            swipe();
            back().onBackPressed();
        });
        SystemClock.sleep(60);
        onMain(() -> {
            swipe();
            back().onBackPressed();
        });
        SystemClock.sleep(SLIDE_MS);
        settles(0);
    }

    @Test
    public void secondFlickWhileTheFirstPageSlidesOff() {
        for (int i = 0; i < 2; i++) {
            onMain(this::swipe);
            SystemClock.sleep(150); // the slide is up and follows the finger
            onMain(() -> {
                back().dispatchOnBackProgressed(event(0.2f));
                back().onBackPressed();
            });
            SystemClock.sleep(50);
        }
        SystemClock.sleep(SLIDE_MS);
        settles(0);
    }

    @Test
    public void twoTapsOnTheArrowGoBackTwoPages() {
        onMain(() -> back().onBackPressed());
        SystemClock.sleep(60);
        onMain(() -> back().onBackPressed());
        SystemClock.sleep(SLIDE_MS);
        settles(0);
    }

    @Test
    public void backWorksAfterASwipeLetGo() {
        onMain(this::swipe);
        SystemClock.sleep(200);
        onMain(() -> {
            back().dispatchOnBackProgressed(event(0.3f));
            back().dispatchOnBackProgressed(event(0f)); // Android takes it back to 0 before it says cancelled
            back().dispatchOnBackCancelled();
        });
        settles(2);
        SystemClock.sleep(SLIDE_MS);
        onMain(() -> back().onBackPressed());
        settles(1);
    }

    @Test
    public void backWorksAfterAQuickSwipeLetGo() {
        onMain(() -> {
            swipe();
            back().dispatchOnBackCancelled();
        });
        settles(2);
        SystemClock.sleep(SLIDE_MS);
        onMain(() -> back().onBackPressed());
        settles(1);
    }

    private void swipe() {
        back().dispatchOnBackStarted(event(0f));
    }

    private static BackEventCompat event(float progress) {
        return new BackEventCompat(0f, 0f, progress, BackEventCompat.EDGE_LEFT);
    }

    private OnBackPressedDispatcher back() {
        return mScreen.getOnBackPressedDispatcher();
    }

    private Fragment page() {
        return mScreen.getSupportFragmentManager().findFragmentById(R.id.settings_container);
    }

    private void onMain(Runnable run) {
        mTest.runOnMainSync(run);
    }

    /** Soon {@code depth} pages deep with that page alone on screen, where it belongs. */
    private void settles(int depth) {
        String expected = depth + " deep, 1 on screen, at 0.0";
        long limit = SystemClock.uptimeMillis() + SLIDE_MS;
        String[] now = new String[1];
        do {
            onMain(() -> {
                FragmentManager pages = mScreen.getSupportFragmentManager();
                ViewGroup container = mScreen.findViewById(R.id.settings_container);
                now[0] = pages.getBackStackEntryCount() + " deep, " + container.getChildCount() + " on screen, at "
                        + container.getChildAt(0).getTranslationX();
            });
            SystemClock.sleep(16);
        } while (!expected.equals(now[0]) && SystemClock.uptimeMillis() < limit);
        assertEquals(expected, now[0]);
    }
}
