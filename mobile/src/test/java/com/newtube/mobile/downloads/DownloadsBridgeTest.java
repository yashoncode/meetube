package com.newtube.mobile.downloads;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.net.Uri;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.io.File;
import java.lang.reflect.Field;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class DownloadsBridgeTest {
    @Test
    public void missingCompletedFilesAreRemovedAndCachedCardsFallBackToOnlinePlayback() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        resetSingleton(DownloadRegistry.class, "sInstance");
        resetSingleton(DownloadsBridge.class, "sInstance");
        File registryFile = new File(DownloadRegistry.dir(context), "registry.json");
        //noinspection ResultOfMethodCallIgnored
        registryFile.delete();

        DownloadRegistry registry = DownloadRegistry.instance(context);
        DownloadsBridge bridge = DownloadsBridge.instance(context);

        DownloadItem missingListItem = done("missing-list", "missing-list-video",
                new File(context.getCacheDir(), "removed-list-video.mp4"));
        registry.add(missingListItem);

        List<Video> cards = bridge.listSectionVideos();

        assertTrue("a deleted output must not remain in Downloads", cards.isEmpty());
        assertNull("the stale registry row must be removed", registry.find(missingListItem.id));

        DownloadItem missingTapItem = done("missing-tap", "missing-tap-video",
                new File(context.getCacheDir(), "removed-tap-video.mp4"));
        registry.add(missingTapItem);
        Video staleCard = new Video();
        staleCard.videoId = missingTapItem.videoId;
        staleCard.downloadId = missingTapItem.id;
        staleCard.localUri = missingTapItem.outputUri;

        assertNull("a deleted file must not be treated as a local download", bridge.itemFor(staleCard));
        assertNull("the stale local URI must be cleared so the normal online route is used", staleCard.localUri);
        assertNull("the removed download marker must be cleared", staleCard.downloadId);
        assertNull(registry.find(missingTapItem.id));

        DownloadItem missingLookupItem = done("missing-lookup", "missing-lookup-video",
                new File(context.getCacheDir(), "removed-lookup-video.mp4"));
        registry.add(missingLookupItem);

        assertNull("local playback lookup must reject and prune a missing file",
                bridge.localUriFor(missingLookupItem.videoId));
        assertNull(registry.find(missingLookupItem.id));

        File keptFile = File.createTempFile("meetube-kept-", ".mp4", context.getCacheDir());
        try {
            DownloadItem keptItem = done("kept", "kept-video", keptFile);
            registry.add(keptItem);

            List<Video> keptCards = bridge.listSectionVideos();

            assertEquals(1, keptCards.size());
            assertEquals(keptItem.outputUri, keptCards.get(0).localUri);
            assertSame(keptItem, bridge.itemFor(keptCards.get(0)));
            assertEquals(keptItem.outputUri, bridge.localUriFor(keptItem.videoId));
            assertFalse(DownloadsBridge.missingCompletedFile(keptItem, new DownloadStorage(context)));
        } finally {
            //noinspection ResultOfMethodCallIgnored
            keptFile.delete();
        }
    }

    private static DownloadItem done(String id, String videoId, File file) {
        DownloadItem item = new DownloadItem(id, videoId, id, null, null,
                DownloadOption.KIND_VIDEO, "720p", "22", null, System.currentTimeMillis());
        item.state = DownloadItem.STATE_DONE;
        item.outputUri = Uri.fromFile(file).toString();
        return item;
    }

    private static void resetSingleton(Class<?> owner, String name) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, null);
    }
}
