package com.newtube.mobile.ui.notifications;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;

import android.app.Application;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** A "new post" notification's link resolves to the channel's posts page and that post. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 27, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class NotificationPostTest {
    // Real browse params YouTube gives /post/UgkxTjkV3IhDaoI8DzbtUogClH8AQwaUQFr4 (Dhruv Rathee).
    private static final String PARAMS = "wgNaEhhVQy1DU3l5aTQ3VlgxbEQ5enllQUJXM3caJFVna3hUamtWM0loRGFvSThEemJ0VW9nQ2xIOEFRd2FVUUZyNFoYVUMtQ1N5eWk0N1ZYMWxEOXp5ZUFCVzN3";

    @Test
    public void postUrlTakesChannelFromParams() {
        assertArrayEquals(new String[] {"UC-CSyyi47VX1lD9zyeABW3w", "UgkxTjkV3IhDaoI8DzbtUogClH8AQwaUQFr4"},
                MobileNotificationsActivity.post("/post/UgkxTjkV3IhDaoI8DzbtUogClH8AQwaUQFr4", PARAMS));
    }

    @Test
    public void communityUrl() {
        assertArrayEquals(new String[] {"UC-CSyyi47VX1lD9zyeABW3w", "UgkxABC"},
                MobileNotificationsActivity.post("/channel/UC-CSyyi47VX1lD9zyeABW3w/community?lb=UgkxABC", null));
    }

    @Test
    public void otherLinksAreNotPosts() {
        assertNull(MobileNotificationsActivity.post("/watch?v=abc", PARAMS));
        assertNull(MobileNotificationsActivity.post("/post/UgkxABC", null));
        assertNull(MobileNotificationsActivity.post("", null));
    }
}
