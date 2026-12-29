package com.newtube.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import com.liskovsoft.smartyoutubetv2.common.misc.ProfileSettings;
import com.liskovsoft.youtubeapi.app.ProfileScope;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.Arrays;
import java.util.List;

/** MEETUBE(profiles): the saved list, and that the main profile's names and limits are what they always were. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class ProfilesTest {
    @After
    public void backToMain() {
        ProfileScope.sKey = "";
        ProfileScope.sOwnFeed = false;
    }

    @Test
    public void whatIsSavedReadsBack() {
        Profiles.Profile kid = new Profiles.Profile("p1", Profiles.KIDS);
        kid.name = "Kid \"one\"";
        kid.color = 3;
        kid.approvedOnly = true;
        Profiles.Profile work = new Profiles.Profile("p2", Profiles.NORMAL);
        work.name = "Work";
        work.account = "Name\nname@example.com";

        List<Profiles.Profile> read = Profiles.parse(Profiles.write(Arrays.asList(kid, work)));

        assertEquals(2, read.size());
        assertEquals("p1", read.get(0).id);
        assertEquals(Profiles.KIDS, read.get(0).type);
        assertEquals(kid.name, read.get(0).name);
        assertEquals(3, read.get(0).color);
        assertTrue(read.get(0).approvedOnly);
        assertNull(read.get(0).account);
        assertEquals(work.account, read.get(1).account);
        assertFalse(read.get(1).approvedOnly);
        assertTrue(Profiles.parse(null).isEmpty());
        assertTrue(Profiles.parse("not a list").isEmpty());
    }

    @Test
    public void oneAccountServesManyProfiles() {
        Profiles.Profile main = new Profiles.Profile(Profiles.MAIN, Profiles.NORMAL);
        Profiles.Profile kid = new Profiles.Profile("p1", Profiles.KIDS);
        Profiles.Profile work = new Profiles.Profile("p2", Profiles.NORMAL);
        Profiles.Profile phoneOnly = new Profiles.Profile("p3", Profiles.NORMAL);
        main.account = kid.account = "Me\nme@example.com";
        work.account = "Work\nwork@example.com";
        List<Profiles.Profile> all = Arrays.asList(main, kid, work, phoneOnly);

        assertFalse(Profiles.sharesAccount(all, main)); // the account's history and Home stay the first one's
        assertTrue(Profiles.sharesAccount(all, kid));
        assertFalse(Profiles.sharesAccount(all, work));
        assertFalse(Profiles.sharesAccount(all, phoneOnly));
        main.account = null; // signed out: no account is no shared account
        assertFalse(Profiles.sharesAccount(all, phoneOnly));
    }

    @Test
    public void aSharedAccountNeverHearsWhatIsSearchedOrWatched() {
        assertFalse(ProfileScope.goesUnsigned("/youtubei/v1/search"));
        ProfileScope.sOwnFeed = true;
        assertTrue(ProfileScope.goesUnsigned("/youtubei/v1/search"));
        assertTrue(ProfileScope.goesUnsigned("/api/stats/watchtime"));
        assertTrue(ProfileScope.goesUnsigned("/youtubei/v1/history/clear_watch_history"));
        assertFalse(ProfileScope.goesUnsigned("/youtubei/v1/browse")); // subscriptions and playlists
        assertFalse(ProfileScope.goesUnsigned("/youtubei/v1/like/like"));
    }

    @Test
    public void theMainProfileIsAsBefore() {
        assertEquals("", Profiles.scope(new Profiles.Profile(Profiles.MAIN, Profiles.NORMAL)));
        assertEquals("last_session", Profiles.file("last_session"));
        assertFalse(Profiles.hidesHomeFeed() || Profiles.hidesShorts() || Profiles.hidesSuggestions()
                || Profiles.hidesComments() || Profiles.hidesLiveChat() || Profiles.hidesMeeTune()
                || Profiles.hidesBackgroundWork());
    }

    @Test
    public void anAddedProfileHasItsOwnSettings() {
        String defaults = "io.yash.meetube_preferences";
        for (String name : Arrays.asList(defaults, "newtube_downloads", "meetune", "last_session", "meetube_profiles")) {
            assertEquals(name, ProfileSettings.file(name)); // the main profile keeps its files
        }
        ProfileScope.sKey = "p1~";
        for (String name : Arrays.asList(defaults, "newtube_downloads", "meetune", "last_session")) {
            assertEquals("p1~" + name, ProfileSettings.file(name));
        }
        // the phone's, and a library's
        for (String name : Arrays.asList("meetube_profiles", "newtube_network", "newtube_app_updates", "WebViewPrefs")) {
            assertEquals(name, ProfileSettings.file(name));
        }
        assertEquals("p1~newtube_downloads", ProfileSettings.file(ProfileSettings.file("newtube_downloads")));
    }

    @Test
    public void thePinIsAskedAgainAfterFiveMinutesAway() {
        assertFalse(ProfileLock.isLongAway(-1, 10_000_000)); // never left
        assertFalse(ProfileLock.isLongAway(1_000, 1_000 + 5 * 60_000));
        assertTrue(ProfileLock.isLongAway(1_000, 1_001 + 5 * 60_000));
    }

    @Test
    public void anAddedProfileHasItsOwnNames() {
        ProfileScope.sKey = Profiles.scope(new Profiles.Profile("p1", Profiles.NORMAL));
        assertEquals("p1~last_session", Profiles.file("last_session"));
        // p1's scope must not take p10's files with it when p1 is removed
        assertFalse(Profiles.scope(new Profiles.Profile("p10", Profiles.NORMAL)).startsWith(ProfileScope.sKey));
    }
}
