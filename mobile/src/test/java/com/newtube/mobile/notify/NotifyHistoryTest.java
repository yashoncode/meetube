package com.newtube.mobile.notify;

import android.app.Application;
import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class NotifyHistoryTest {
    @Test public void badgeCountsOnlyVideosSinceTheLastLook() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        assertEquals(0, NotifyHistory.unseen(context));
        NotifyHistory.add(context, "a", "Channel", "One");
        NotifyHistory.add(context, "b", "Channel", "Two");
        assertEquals(2, NotifyHistory.unseen(context));
        NotifyHistory.markSeen(context);
        assertEquals(0, NotifyHistory.unseen(context));
        assertEquals(2, NotifyHistory.all(context).size()); // seen, not deleted
        Thread.sleep(5);
        NotifyHistory.add(context, "c", "Channel", "Three");
        assertEquals(1, NotifyHistory.unseen(context));
    }
}
