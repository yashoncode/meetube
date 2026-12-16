package com.newtube.mobile.downloads;

import android.app.Application;
import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class DownloadRegistryTest {
    /**
     * A download cut by a process death goes back in the queue with its progress, so it resumes on its
     * own (issue #300); a paused one stays paused (issue #191).
     */
    @Test public void interruptedDownloadsRequeueWithTheirProgressAndPausedStayPaused() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        DownloadItem running = item("running", DownloadItem.STATE_DOWNLOADING);
        DownloadItem paused = item("paused", DownloadItem.STATE_PAUSED);
        DownloadItem failed = item("failed", DownloadItem.STATE_FAILED);
        DownloadItem audio = item("audio", "running-video", DownloadOption.KIND_AUDIO,
                DownloadItem.STATE_DOWNLOADING, 0, 0);
        DownloadItem clip = item("clip", "clip-video", DownloadOption.KIND_VIDEO,
                DownloadItem.STATE_DOWNLOADING, 1, 2);
        JSONArray items = new JSONArray().put(running.toJson()).put(paused.toJson()).put(failed.toJson())
                .put(audio.toJson()).put(clip.toJson());
        try (FileOutputStream out = new FileOutputStream(new File(DownloadRegistry.dir(context), "registry.json"))) {
            out.write(new JSONObject().put("items", items).toString().getBytes(StandardCharsets.UTF_8));
        }

        DownloadRegistry registry = DownloadRegistry.instance(context);

        assertEquals(DownloadItem.STATE_QUEUED, registry.find("running").state);
        assertEquals(40, registry.find("running").progressPercent());
        assertTrue(registry.find("paused").isPaused());
        assertTrue(registry.find("failed").isFailed());
        assertSame(registry.find("running"), registry.nextQueued());
        assertSame(registry.find("running"), registry.findActive("running-video"));
        assertSame(registry.find("running"), registry.findActive("running-video", DownloadOption.KIND_VIDEO));
        assertSame(registry.find("audio"), registry.findActive("running-video", DownloadOption.KIND_AUDIO));
        assertNull(registry.findActive("clip-video", DownloadOption.KIND_VIDEO));
    }

    private static DownloadItem item(String id, int state) {
        return item(id, id + "-video", DownloadOption.KIND_VIDEO, state, 0, 0);
    }

    private static DownloadItem item(String id, String videoId, int kind, int state,
                                     long clipStartMs, long clipEndMs) {
        DownloadItem item = new DownloadItem(id, videoId, id, null, null, kind,
                "720p", "22", null, 0);
        item.state = state;
        item.bytesDone = 400;
        item.bytesTotal = 1000;
        item.clipStartMs = clipStartMs;
        item.clipEndMs = clipEndMs;
        return item;
    }
}
