package com.newtube.mobile.ui.notifications;

import static org.junit.Assert.assertEquals;

import android.app.Application;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Local upload alerts stay in chronological position when YouTube localizes relative ages. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 27, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class NotificationUploadsMergeTest {
    @Test
    public void unknownLocalizedAgesDoNotDeferUploadsToTheEnd() {
        long now = 1_800_000_000_000L;
        List<MobileNotificationsActivity.Item> uploads = new ArrayList<>(Arrays.asList(
                item("upload-newer", now - 10 * 60_000L),
                item("upload-older", now - 20 * 60_000L)));
        List<MobileNotificationsActivity.Item> page = Arrays.asList(
                inbox("inbox-newer", "2 giờ trước"),
                inbox("inbox-older", "hôm qua"));

        List<MobileNotificationsActivity.Item> merged =
                MobileNotificationsActivity.mergeUploads(page, uploads, true, now);

        assertEquals(Arrays.asList("upload-newer", "upload-older", "inbox-newer", "inbox-older"),
                ids(merged));
        assertEquals(0, uploads.size());
    }

    @Test
    public void parseableEnglishAgesKeepChronologicalInterleaving() {
        long now = 1_800_000_000_000L;
        List<MobileNotificationsActivity.Item> uploads = new ArrayList<>(Arrays.asList(
                item("upload-10m", now - 10 * 60_000L),
                item("upload-40m", now - 40 * 60_000L)));
        List<MobileNotificationsActivity.Item> page = Arrays.asList(
                inbox("inbox-5m", "5 minutes ago"),
                inbox("inbox-30m", "30 minutes ago"));

        List<MobileNotificationsActivity.Item> merged =
                MobileNotificationsActivity.mergeUploads(page, uploads, true, now);

        assertEquals(Arrays.asList("inbox-5m", "upload-10m", "inbox-30m", "upload-40m"),
                ids(merged));
    }

    @Test
    public void unparseableLeadingRowUsesFirstParseableAgeAsAnchor() {
        long now = 1_800_000_000_000L;
        List<MobileNotificationsActivity.Item> uploads = new ArrayList<>(Arrays.asList(
                item("upload-15m", now - 15 * 60_000L),
                item("upload-4h", now - 4 * 60 * 60_000L)));
        List<MobileNotificationsActivity.Item> page = Arrays.asList(
                inbox("inbox-localized", "вчера"),
                inbox("inbox-2h", "2 hours ago"));

        List<MobileNotificationsActivity.Item> merged =
                MobileNotificationsActivity.mergeUploads(page, uploads, true, now);

        assertEquals(Arrays.asList("upload-15m", "inbox-localized", "inbox-2h", "upload-4h"),
                ids(merged));
    }

    private static MobileNotificationsActivity.Item item(String id, long at) {
        MobileNotificationsActivity.Item item = new MobileNotificationsActivity.Item();
        item.videoId = id;
        item.at = at;
        return item;
    }

    private static MobileNotificationsActivity.Item inbox(String id, String time) {
        MobileNotificationsActivity.Item item = item(id, 0);
        item.time = time;
        return item;
    }

    private static List<String> ids(List<MobileNotificationsActivity.Item> items) {
        List<String> ids = new ArrayList<>();
        for (MobileNotificationsActivity.Item item : items) ids.add(item.videoId);
        return ids;
    }
}