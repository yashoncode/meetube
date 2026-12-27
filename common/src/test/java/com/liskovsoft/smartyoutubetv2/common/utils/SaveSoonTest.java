package com.liskovsoft.smartyoutubetv2.common.utils;

import static org.junit.Assert.assertEquals;

import android.app.Application;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.shadows.ShadowLooper;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Issue #769: a setting changed right before the app is closed was never written. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class SaveSoonTest {
    private final AtomicInteger writes = new AtomicInteger();
    private final Runnable save = writes::incrementAndGet;

    @Test
    public void leavingTheAppWritesAWaitingChangeOnce() {
        Utils.saveSoon(save);
        Utils.saveSoon(save);
        assertEquals(0, writes.get());
        Utils.flushSaves();
        assertEquals(1, writes.get());

        // nothing waiting: files imported meanwhile are not written over
        Utils.flushSaves();
        ShadowLooper.idleMainLooper(11, TimeUnit.SECONDS);
        assertEquals(1, writes.get());
    }

    @Test
    public void aChangeStillWritesByItselfAndCanBeDropped() {
        Utils.saveSoon(save);
        ShadowLooper.idleMainLooper(11, TimeUnit.SECONDS);
        assertEquals(1, writes.get());

        Utils.saveSoon(save);
        Utils.removeCallbacks(save); // another account's settings are loaded
        Utils.flushSaves();
        assertEquals(1, writes.get());
    }
}
