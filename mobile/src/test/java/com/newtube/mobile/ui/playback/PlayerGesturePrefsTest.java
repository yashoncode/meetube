package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** The per-Short long-press action defaults to 2x and remembers the clean-screen alternative. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class PlayerGesturePrefsTest {
    private Context mContext;

    @Before
    public void clearPreferences() {
        mContext = RuntimeEnvironment.getApplication();
        mContext.getSharedPreferences("newtube_gestures", Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit();
    }

    @Test
    public void shortsLongPressDefaultsToTwoTimesSpeed() {
        assertEquals(PlayerGesturePrefs.SHORTS_HOLD_SPEED, PlayerGesturePrefs.shortsHoldAction(mContext));
    }

    @Test
    public void selectedCleanScreenActionIsPersisted() {
        PlayerGesturePrefs.setShortsHoldAction(mContext, PlayerGesturePrefs.SHORTS_HOLD_CLEAN);

        assertEquals(PlayerGesturePrefs.SHORTS_HOLD_CLEAN, PlayerGesturePrefs.shortsHoldAction(mContext));
    }

    @Test
    public void holdSpeedOffHidesTheButtonsAndKeepsTheChoice() {
        PlayerGesturePrefs.setHoldSpeedOn(mContext, false);
        assertEquals(PlayerGesturePrefs.SHORTS_HOLD_CLEAN, PlayerGesturePrefs.shortsHoldAction(mContext));

        PlayerGesturePrefs.setHoldSpeedOn(mContext, true);
        assertEquals(PlayerGesturePrefs.SHORTS_HOLD_SPEED, PlayerGesturePrefs.shortsHoldAction(mContext));
    }

    @Test
    public void invalidActionFallsBackToTwoTimesSpeed() {
        PlayerGesturePrefs.setShortsHoldAction(mContext, 42);

        assertEquals(PlayerGesturePrefs.SHORTS_HOLD_SPEED, PlayerGesturePrefs.shortsHoldAction(mContext));
    }
}
