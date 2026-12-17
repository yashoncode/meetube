package com.newtube.mobile;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import com.liskovsoft.mediaserviceinterfaces.oauth.Account;
import com.liskovsoft.youtubeapi.channelgroups.ChannelGroupServiceImpl;
import com.liskovsoft.youtubeapi.channelgroups.PhoneSubs;
import com.liskovsoft.sharedutils.prefs.GlobalPreferences;
import com.liskovsoft.youtubeapi.service.internal.MediaServicePrefs;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.lang.reflect.Proxy;

/** MEETUBE(phone subs): one list for the phone, the signed-out one, whichever account is picked. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class PhoneSubsTest {
    @Test
    public void accountsShareThePhonesListAndKeepTheirOwn() {
        GlobalPreferences.instance(RuntimeEnvironment.getApplication());
        int[] changes = {0};
        PhoneSubs.listener = () -> changes[0]++;

        pick("Ann");
        PhoneSubs.set(true, "UC1", "One", "icon");
        assertEquals(1, changes[0]);
        assertTrue(PhoneSubs.contains("UC1"));
        assertFalse(ChannelGroupServiceImpl.INSTANCE.isSubscribed("UC1")); // not the account's

        pick("Bob");
        PhoneSubs.set(true, "UC2", "Two", "icon");
        assertArrayEquals(new String[] {"UC2", "UC1"}, PhoneSubs.getIds());

        pick(null); // signed out it is the Subscriptions page's own list
        assertTrue(ChannelGroupServiceImpl.INSTANCE.isSubscribed("UC1"));
        assertEquals("Two", PhoneSubs.getChannels().getMediaItems().get(0).getTitle());

        pick("Ann");
        PhoneSubs.set(false, "UC1", null, null);
        assertArrayEquals(new String[] {"UC2"}, PhoneSubs.getIds());
        PhoneSubs.listener = null;
    }

    private static void pick(String name) {
        MediaServicePrefs.INSTANCE.onAccountChanged(name == null ? null : (Account) Proxy.newProxyInstance(
                Account.class.getClassLoader(), new Class<?>[] {Account.class},
                (proxy, method, args) -> method.getName().equals("getName") ? name : null));
    }
}
