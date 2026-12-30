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

        // Cancelled while it waits, it leaves no file behind: it has some from before the interruption.
        File thumb = new File(DownloadRegistry.dir(context), "running.jpg");
        File part = new File(DownloadRegistry.partsDir(context), "running.video");
        assertTrue(thumb.createNewFile() && part.createNewFile());
        registry.find("running").thumbPath = thumb.getAbsolutePath();
        MobileDownloadService.cancel(context, registry.find("running"));
        assertNull(registry.find("running"));
        assertFalse(thumb.exists() || part.exists());
    }

    /** Issue #803: Download again drops only the copy it was told to replace, and only once it is done. */
    @Test public void downloadAgainRetiresOnlyTheCopyItReplaces() throws Exception {
        DownloadItem old = item("old", "v", DownloadOption.KIND_VIDEO, DownloadItem.STATE_DONE, 0, 0);
        DownloadItem kept = item("kept", "v", DownloadOption.KIND_VIDEO, DownloadItem.STATE_DONE, 0, 0);
        DownloadItem part = item("part", "v", DownloadOption.KIND_VIDEO, DownloadItem.STATE_DOWNLOADING, 1, 2);
        part.again = true;
        part.replacesId = "old";
        part = DownloadItem.fromJson(part.toJson()); // a restart in between keeps the choice

        assertFalse(part.retires(old));
        part.state = DownloadItem.STATE_FAILED;
        assertFalse(part.retires(old));
        part.state = DownloadItem.STATE_DONE;
        assertTrue(part.retires(old)); // a part may take the whole video's place
        assertFalse(part.retires(kept));
        assertFalse(part.retires(part));

        DownloadItem both = item("both", "v", DownloadOption.KIND_VIDEO, DownloadItem.STATE_DONE, 0, 0);
        assertTrue(both.retires(old)); // an ordinary download: one copy per video, as before
        both.again = true;
        assertFalse(both.retires(old));

        DownloadItem saved = DownloadItem.fromJson(old.toJson()); // no new fields in it
        assertFalse(saved.again);
        assertNull(saved.replacesId);
        assertEquals("v", DownloadSubtitles.key(saved));
        assertEquals("both", DownloadSubtitles.key(both));
    }

    /** Issue #780: a playlist's track waits with only its quality, also after a restart. */
    @Test public void waitingTrackKeepsItsQuality() throws Exception {
        DownloadItem song = DownloadItem.fromJson(DownloadItem.waiting("v", "t", "a", null, DownloadPicker.AUDIO_LOW, true).toJson());
        assertEquals(DownloadPicker.AUDIO_LOW, song.wanted);
        assertEquals(DownloadItem.STATE_QUEUED, song.state);
        assertTrue(song.song);
        assertTrue(song.isAudioOnly());
        assertFalse(DownloadItem.waiting("v", "t", "a", null, 720, false).isAudioOnly());
    }

    /** A Short is known as one before its file is here, also after a restart: it was listed as a wide video. */
    @Test public void aShortIsKnownWhileItDownloads() throws Exception {
        DownloadItem item = item("s", DownloadItem.STATE_QUEUED);
        assertFalse(DownloadItem.fromJson(item.toJson()).isShort);
        item.isShort = true;
        assertTrue(DownloadItem.fromJson(item.toJson()).isShort);

        Context context = RuntimeEnvironment.getApplication();
        DownloadRegistry.instance(context).add(item);
        DownloadsBridge bridge = DownloadsBridge.instance(context);
        assertTrue(bridge.isShort(bridge.videoFor(item)));
        item.isShort = false;
        assertFalse(bridge.isShort(bridge.videoFor(item)));
        assertFalse(bridge.isShort(null));
    }

    @Test public void aSmartOfflineBatchIsMostlyShorts() {
        assertEquals(35, SmartOffline.shortsShare(50, true));
        assertEquals(70, SmartOffline.shortsShare(100, true));
        assertEquals(50, SmartOffline.shortsShare(50, false));
    }

    /** Issue #780: ten failures in a row stop the queue and wait in it, three times; fewer stay failed. */
    @Test public void onlyFailuresInARowGoBackInTheQueue() {
        DownloadItem done = item("done", DownloadItem.STATE_DONE);
        DownloadItem alone = item("alone", DownloadItem.STATE_FAILED);
        assertFalse(MobileDownloadService.refused(done, false));
        assertFalse(MobileDownloadService.refused(alone, false));
        assertFalse(MobileDownloadService.refused(done, false));

        DownloadItem[] row = new DownloadItem[10];
        for (int i = 0; i < 10; i++) row[i] = item("row" + i, DownloadItem.STATE_FAILED);
        for (int round = 1; round <= 4; round++) {
            for (int i = 0; i < 10; i++) {
                row[i].state = DownloadItem.STATE_FAILED;
                assertEquals(i == 9, MobileDownloadService.refused(row[i], false));
            }
            assertEquals(round <= 3 ? DownloadItem.STATE_QUEUED : DownloadItem.STATE_FAILED, row[0].state);
        }
        assertTrue(alone.isFailed());

        DownloadItem straggler = item("straggler", DownloadItem.STATE_FAILED);
        assertTrue(MobileDownloadService.refused(straggler, true));
        assertEquals(DownloadItem.STATE_QUEUED, straggler.state);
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
