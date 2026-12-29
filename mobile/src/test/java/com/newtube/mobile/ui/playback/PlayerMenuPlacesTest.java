package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;

import android.app.Application;

import com.liskovsoft.smartyoutubetv2.tv.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** Where the gear menu's rows start, and that a row someone hid before places existed stays hidden. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class PlayerMenuPlacesTest {
    private final Application mApp = RuntimeEnvironment.getApplication();

    @Test
    public void rowsStartInTheirPlace() {
        for (boolean shorts : new boolean[] {false, true}) {
            assertEquals(WatchLook.MENU_MAIN, WatchLook.menuPlace(mApp, shorts, R.string.mobile_player_quality));
            for (int label : new int[] {R.string.mobile_player_pip, R.string.mobile_player_sleep_timer,
                    R.string.mobile_player_speed_mode, R.string.mobile_ask_title, R.string.mobile_menu_stats}) {
                assertEquals(WatchLook.MENU_MORE, WatchLook.menuPlace(mApp, shorts, label));
            }
        }
    }

    @Test
    public void aRowHiddenByTheOldSwitchStaysHidden() {
        WatchLook.setShown(mApp, WatchLook.menuKey(mApp, false, R.string.mobile_player_pip), false);
        assertEquals(WatchLook.MENU_HIDDEN, WatchLook.menuPlace(mApp, false, R.string.mobile_player_pip));
        assertEquals(WatchLook.MENU_MORE, WatchLook.menuPlace(mApp, true, R.string.mobile_player_pip));
    }

    @Test
    public void everyPlaceIsKept() {
        for (int place : new int[] {WatchLook.MENU_MAIN, WatchLook.MENU_HIDDEN, WatchLook.MENU_MORE}) {
            WatchLook.setMenuPlace(mApp, false, R.string.mobile_player_pip, place);
            assertEquals(place, WatchLook.menuPlace(mApp, false, R.string.mobile_player_pip));
        }
    }
}
