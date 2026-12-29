package com.newtube.mobile.ui.browse;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import androidx.annotation.Nullable;

import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.service.SidebarService;
import com.liskovsoft.smartyoutubetv2.common.misc.VideoDownloads;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * MEETUBE(nav tabs, issue #7): the bottom bar is Home | tab | tab | You with Search before, between
 * or after the two tabs ({@link #searchPosition}), or up in the top bar ({@link #searchOnTop}).
 * Home and You are fixed; the tabs are picked and the order dragged in Settings > Customization >
 * Tabs (BarEditor), each tab one of {@link #CHOICES} or {@link #NONE}. Picking the tab the other
 * slot holds swaps the two.
 */
public final class NavTabs {
    public static final int NONE = -1;
    public static final int FIRST = 0;
    public static final int SECOND = 1;
    /** Issue #805: the account's Watch later and Liked videos. Not sections: a tap opens the playlist's own page. */
    public static final int WATCH_LATER = 301;
    public static final int LIKED_VIDEOS = 302;
    /** What a slot can hold, in the order Settings lists them. */
    public static final int[] CHOICES = {MediaGroup.TYPE_SHORTS, MediaGroup.TYPE_SUBSCRIPTIONS,
            VideoDownloads.SECTION_ID, MediaGroup.TYPE_HISTORY, MediaGroup.TYPE_TRENDING,
            MediaGroup.TYPE_USER_PLAYLISTS, WATCH_LATER, LIKED_VIDEOS};
    private static final String PREFS = "meetube_nav_tabs";
    private static final String[] KEYS = {"before_search", "after_search"}; // the names from when Search sat between
    private static final String KEY_SHORTS_ICON = "youtube_shorts_icon";
    private static final String KEY_LABELS = "labels";
    private static final String KEY_HOME = "home";
    private static final String KEY_BRAND_NAME = "brand_name";
    private static final String KEY_SEARCH_ON_TOP = "search_on_top";
    private static final String KEY_SEARCH_POSITION = "search_position";
    private static final String KEY_SEARCH_FAB_LEFT = "search_fab_left";
    private static final String KEY_SCROLL_CIRCLES = "scroll_circles";
    private static final String KEY_TOP_BAR_PINNED = "top_bar_pinned";
    private static final String KEY_SHORTS_NAV = "shorts_nav";
    private static final String KEY_LIBRARY_ORDER = "library_order";
    // MEETUBE(you order): section ids and account playlists share one Library order.
    private static final List<String> DEFAULT_LIBRARY_ORDER = Arrays.asList(
            String.valueOf(MediaGroup.TYPE_SUBSCRIPTIONS), String.valueOf(VideoDownloads.SECTION_ID), "WL", "LL",
            String.valueOf(MediaGroup.TYPE_USER_PLAYLISTS), String.valueOf(MediaGroup.TYPE_MY_VIDEOS),
            String.valueOf(MediaGroup.TYPE_PLAYBACK_QUEUE), String.valueOf(MediaGroup.TYPE_NOTIFICATIONS),
            String.valueOf(MediaGroup.TYPE_BLOCKED_CHANNELS));
    /** The bar as it was before the tabs could be picked. */
    private static final int[] DEFAULTS = {MediaGroup.TYPE_SHORTS, VideoDownloads.SECTION_ID};

    private NavTabs() {
    }

    /** The playlist a tab opens ("WL", "LL"), or null when the tab is a section. */
    @Nullable
    public static String playlistId(int tabId) {
        return tabId == WATCH_LATER ? "WL" : tabId == LIKED_VIDEOS ? "LL" : null;
    }

    /** A section put on the bar is switched on (#54); the playlists and an empty slot have nothing to switch. */
    public static void enableTab(Context context, int tabId) {
        if (tabId != NONE && playlistId(tabId) == null) {
            BrowsePresenter.instance(context).enableSection(tabId, true);
        }
    }

    /** What {@code slot} holds (one of {@link #CHOICES}), or {@link #NONE}. */
    public static int get(Context context, int slot) {
        int id = prefs(context).getInt(KEYS[slot], DEFAULTS[slot]);
        if (id != MediaGroup.TYPE_SHORTS || !com.newtube.mobile.ui.common.ShortsFilter.off(context)) {
            return id;
        }
        // MEETUBE(profiles): one without Shorts gets Subscriptions there, unless it is on the bar already.
        return com.newtube.mobile.Profiles.hidesShorts()
                && prefs(context).getInt(KEYS[1 - slot], DEFAULTS[1 - slot]) != MediaGroup.TYPE_SUBSCRIPTIONS
                ? MediaGroup.TYPE_SUBSCRIPTIONS : NONE;
    }

    public static void set(Context context, int slot, int sectionId) {
        int other = 1 - slot;
        SharedPreferences.Editor editor = prefs(context).edit().putInt(KEYS[slot], sectionId);
        if (sectionId != NONE && get(context, other) == sectionId) {
            editor.putInt(KEYS[other], get(context, slot));
        }
        editor.apply();
    }

    /** MEETUBE(you order): discard stale keys and append new defaults after the saved order. */
    public static List<String> libraryOrder(Context context) {
        return normalizeLibraryOrder(Arrays.asList(prefs(context).getString(KEY_LIBRARY_ORDER, "").split(",")));
    }

    public static void setLibraryOrder(Context context, List<String> order) {
        prefs(context).edit().putString(KEY_LIBRARY_ORDER, TextUtils.join(",", normalizeLibraryOrder(order))).apply();
    }

    private static List<String> normalizeLibraryOrder(List<String> keys) {
        List<String> order = new ArrayList<>();
        for (String key : keys) {
            if (DEFAULT_LIBRARY_ORDER.contains(key) && !order.contains(key)) {
                order.add(key);
            }
        }
        for (String key : DEFAULT_LIBRARY_ORDER) {
            if (!order.contains(key)) {
                order.add(key);
            }
        }
        return order;
    }

    /** MEETUBE(you page): the You page's Liked videos ("LL") and Watch later ("WL") rows, on by default. */
    public static boolean showLibraryPlaylist(Context context, String playlistId) {
        return prefs(context).getBoolean("you_" + playlistId, true);
    }

    public static void setShowLibraryPlaylist(Context context, String playlistId, boolean show) {
        prefs(context).edit().putBoolean("you_" + playlistId, show).apply();
    }

    /**
     * MEETUBE(issue #706): whether the You page shows a section. The bar needs its tabs' sections
     * switched on, so hiding one of those from You is kept here and the section itself stays on.
     */
    public static boolean isShownInYou(Context context, int sectionId) {
        return SidebarService.instance(context).isSectionPinned(sectionId)
                && showLibraryPlaylist(context, String.valueOf(sectionId));
    }

    public static void setShownInYou(Context context, int sectionId, boolean show) {
        for (int choice : CHOICES) {
            if (choice == sectionId) { // the rest can't be on the bar: on or off is all they need
                setShowLibraryPlaylist(context, String.valueOf(sectionId), show);
            }
        }
        boolean onBar = get(context, FIRST) == sectionId || get(context, SECOND) == sectionId;
        BrowsePresenter.instance(context).enableSection(sectionId, show || onBar);
    }

    /**
     * MEETUBE(issue #213): Settings > Customization > Tabs, a tap on Home - off, the bar has no Home
     * and the app opens on its first tab that is a feed (else You), for a feed-free app.
     */
    public static boolean showHome(Context context) {
        return prefs(context).getBoolean(KEY_HOME, true);
    }

    public static void setShowHome(Context context, boolean show) {
        prefs(context).edit().putBoolean(KEY_HOME, show).apply();
    }

    /**
     * The tab Home's place goes to: Home, or with Home removed the first bar tab that is a feed
     * (Shorts is a player, Watch later and Liked videos are buttons), else {@link #NONE} (You).
     */
    public static int landingSectionId(Context context) {
        if (showHome(context)) {
            return MediaGroup.TYPE_HOME;
        }
        for (int slot : new int[] {FIRST, SECOND}) {
            int id = get(context, slot);
            if (id != NONE && id != MediaGroup.TYPE_SHORTS && playlistId(id) == null) {
                return id;
            }
        }
        return NONE;
    }

    /** MEETUBE(nav labels): Settings > Customization > Tab names - the names under the bar's icons. */
    public static boolean showLabels(Context context) {
        return prefs(context).getBoolean(KEY_LABELS, true);
    }

    public static void setShowLabels(Context context, boolean show) {
        prefs(context).edit().putBoolean(KEY_LABELS, show).apply();
    }

    /** MEETUBE(brand name): Settings > Customization > App name in the top bar - off, the brand pill is only the icon. */
    public static boolean showBrandName(Context context) {
        return prefs(context).getBoolean(KEY_BRAND_NAME, true);
    }

    public static void setShowBrandName(Context context, boolean show) {
        prefs(context).edit().putBoolean(KEY_BRAND_NAME, show).apply();
    }

    /** MEETUBE(app label): Settings > Customization > App label - the name in the brand pill. */
    public static String brandLabel(Context context) {
        return com.newtube.mobile.ui.common.BrandLabel.or(prefs(context).getString("brand_label", null),
                context.getString(com.liskovsoft.smartyoutubetv2.tv.R.string.app_name));
    }

    public static void setBrandLabel(Context context, String label) {
        prefs(context).edit().putString("brand_label", label).apply();
    }

    /** MEETUBE(search place): Settings > Customization > Tabs - Search in the top bar instead of the bottom one. */
    public static boolean searchOnTop(Context context) {
        // MEETUBE(youtube mode): Search sits in the top bar, as on YouTube.
        return com.newtube.mobile.ui.common.YouTubeMode.isOn(context) || prefs(context).getBoolean(KEY_SEARCH_ON_TOP, false);
    }

    /** MEETUBE(search fab): the floating Search, out while the bar is slid away, at the left corner (else the right). */
    public static boolean searchFabLeft(Context context) {
        return prefs(context).getBoolean(KEY_SEARCH_FAB_LEFT, false);
    }

    public static void setSearchFabLeft(Context context, boolean left) {
        prefs(context).edit().putBoolean(KEY_SEARCH_FAB_LEFT, left).apply();
    }

    /** MEETUBE(issue #511): what the bar shrinks into on a scroll down: Search's bubble, the open tab's and Search's, or the tab's. */
    public static final int CIRCLES_SEARCH = 0;
    public static final int CIRCLES_BOTH = 1;
    public static final int CIRCLES_TAB = 2;

    public static int scrollCircles(Context context) {
        return prefs(context).getInt(KEY_SCROLL_CIRCLES, CIRCLES_SEARCH);
    }

    public static void setScrollCircles(Context context, int circles) {
        prefs(context).edit().putInt(KEY_SCROLL_CIRCLES, circles).apply();
    }

    /** MEETUBE(issue #181): the top pills stay while a feed scrolls; off (default) they slide away like the bottom bar. */
    public static boolean topBarAlwaysShown(Context context) {
        return prefs(context).getBoolean(KEY_TOP_BAR_PINNED, false);
    }

    public static void setTopBarAlwaysShown(Context context, boolean shown) {
        prefs(context).edit().putBoolean(KEY_TOP_BAR_PINNED, shown).apply();
    }

    /**
     * MEETUBE(shorts nav): the bar under a short; off, Shorts fill the screen as in older versions.
     * Untouched, it is on except on a low-end phone, where the glass bar over a scrolling short lags.
     */
    public static boolean shortsNav(Context context) {
        SharedPreferences prefs = prefs(context);
        return prefs.contains(KEY_SHORTS_NAV) ? prefs.getBoolean(KEY_SHORTS_NAV, true)
                : !com.newtube.mobile.ui.common.NavLens.lowEnd(context);
    }

    public static void setShortsNav(Context context, boolean shown) {
        prefs(context).edit().putBoolean(KEY_SHORTS_NAV, shown).apply();
    }

    /** Issue #645: the Shorts tab's icon as YouTube draws it, slanted. Off by default. */
    public static boolean youTubeShortsIcon(Context context) {
        return prefs(context).getBoolean(KEY_SHORTS_ICON, false);
    }

    public static void setYouTubeShortsIcon(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_SHORTS_ICON, on).apply();
    }

    /** The Shorts tab's icon, by that switch. */
    public static int shortsIcon(Context context) {
        return youTubeShortsIcon(context) ? R.drawable.ic_nav_shorts_yt : R.drawable.ic_nav_shorts;
    }

    /** Where Search sits in the bottom bar: how many of the two tabs come before it (0 to 2). */
    public static int searchPosition(Context context) {
        return prefs(context).getInt(KEY_SEARCH_POSITION, 1);
    }

    /** The whole bar at once, as BarEditor's stack reads after a drag. */
    public static void setLayout(Context context, int first, int second, int searchPosition, boolean searchOnTop) {
        prefs(context).edit().putInt(KEYS[FIRST], first).putInt(KEYS[SECOND], second)
                .putInt(KEY_SEARCH_POSITION, searchPosition).putBoolean(KEY_SEARCH_ON_TOP, searchOnTop).apply();
    }

    /** MEETUBE(nav reset): tab names shown, the usual Shorts icon, the Search bubble on the right. */
    public static void resetNavLook(Context context) {
        prefs(context).edit().remove(KEY_LABELS).remove(KEY_SHORTS_ICON).remove(KEY_SEARCH_FAB_LEFT).remove(KEY_SCROLL_CIRCLES).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
