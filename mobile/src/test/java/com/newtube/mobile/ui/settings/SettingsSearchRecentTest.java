package com.newtube.mobile.ui.settings;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.Arrays;

@RunWith(RobolectricTestRunner.class) // SettingsSearch holds a main-looper Handler
@Config(sdk = 34, application = android.app.Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class SettingsSearchRecentTest {
    @Test
    public void newestFirstOnceAndFiveAtMost() {
        assertEquals(Arrays.asList("Theme", "dns", "a", "b", "c"),
                SettingsSearch.withNewest(Arrays.asList("dns", "theme", "a", "b", "c", "d"), " Theme "));
    }
}
