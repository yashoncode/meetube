package com.newtube.mobile.ui.browse;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.service.SidebarService;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** Issue #706: hiding a section from the You page leaves its bottom bar tab alone. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class NavTabsTest {
    private static final int SUBS = MediaGroup.TYPE_SUBSCRIPTIONS;
    private Context mContext;

    @Before
    public void setUp() {
        mContext = RuntimeEnvironment.getApplication();
        NavTabs.setLayout(mContext, SUBS, NavTabs.NONE, 1, false);
        NavTabs.setShownInYou(mContext, SUBS, true);
    }

    @Test
    public void aBarTabHiddenFromYouStaysOn() {
        NavTabs.setShownInYou(mContext, SUBS, false);
        assertFalse(NavTabs.isShownInYou(mContext, SUBS));
        assertTrue(SidebarService.instance(mContext).isSectionPinned(SUBS));

        NavTabs.setShownInYou(mContext, SUBS, true);
        assertTrue(NavTabs.isShownInYou(mContext, SUBS));
    }

    @Test
    public void offTheBarItIsSwitchedOff() {
        NavTabs.setLayout(mContext, NavTabs.NONE, NavTabs.NONE, 1, false);
        NavTabs.setShownInYou(mContext, SUBS, false);
        assertFalse(NavTabs.isShownInYou(mContext, SUBS));
        assertFalse(SidebarService.instance(mContext).isSectionPinned(SUBS));
    }

    /** Issue #805: Watch later is a button, so it is never switched on as a section nor opened on. */
    @Test
    public void aPlaylistTabIsNoSection() {
        NavTabs.setLayout(mContext, NavTabs.WATCH_LATER, SUBS, 1, false);
        NavTabs.enableTab(mContext, NavTabs.WATCH_LATER);
        assertFalse(SidebarService.instance(mContext).isSectionPinned(NavTabs.WATCH_LATER));

        NavTabs.setShowHome(mContext, false);
        assertEquals(SUBS, NavTabs.landingSectionId(mContext));
        NavTabs.setLayout(mContext, NavTabs.LIKED_VIDEOS, NavTabs.WATCH_LATER, 1, false);
        assertEquals(NavTabs.NONE, NavTabs.landingSectionId(mContext));
        NavTabs.setShowHome(mContext, true);
    }
}
