package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Application;
import android.app.Notification;
import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** A paused video's notification stayed for good, and a Motorola's shade kept an empty media card. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class PausedNotificationTest {
    @Test
    public void thePausedNotificationExpiresAndIsOtherwiseTheSame() {
        Context context = RuntimeEnvironment.getApplication();
        Notification paused = new Notification.Builder(context, "channel")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("title")
                .setStyle(new Notification.MediaStyle().setShowActionsInCompactView(0))
                .addAction(new Notification.Action.Builder(null, "play", null).build())
                .build();

        Notification posted = MobilePlaybackService.expiring(context, paused, 60_000);

        assertEquals(60_000, posted.getTimeoutAfter());
        // Its time is up: gone at once. 0 would leave it up for good.
        assertEquals(1, MobilePlaybackService.expiring(context, paused, -5).getTimeoutAfter());
        assertEquals("title", posted.extras.getString(Notification.EXTRA_TITLE));
        assertEquals(Notification.MediaStyle.class.getName(), posted.extras.getString(Notification.EXTRA_TEMPLATE));
        assertNotNull(posted.extras.getIntArray(Notification.EXTRA_COMPACT_ACTIONS));
        assertEquals(1, posted.actions.length);
        assertEquals("channel", posted.getChannelId());
    }
}
