package com.newtube.mobile.downloads;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.misc.VideoDownloads;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The phone's implementation of the shared {@link VideoDownloads.Handler} seam, and the one
 * place a {@link DownloadItem} is turned into the {@link Video} the rest of the app understands.
 *
 * <p>Cards are cached per download id and mutated in place on progress, so the Downloads grid
 * can be refreshed with {@code ACTION_SYNC} (a payloaded partial rebind) instead of a full
 * replace - the same trick that keeps the watched-progress bar from blinking the card.
 */
public final class DownloadsBridge implements VideoDownloads.Handler {
    private static volatile DownloadsBridge sInstance;

    private final Context mContext;
    private final Map<String, Video> mCards = new HashMap<>();

    public static DownloadsBridge instance(Context context) {
        if (sInstance == null) {
            synchronized (DownloadsBridge.class) {
                if (sInstance == null) {
                    sInstance = new DownloadsBridge(context.getApplicationContext());
                }
            }
        }
        return sInstance;
    }

    private DownloadsBridge(Context context) {
        mContext = context;
    }

    public static void install(Context context) {
        VideoDownloads.setHandler(instance(context));
    }

    @Override
    public void requestDownload(Context context, Video video) {
        DownloadPicker.show(context, video);
    }

    @Override
    public List<Video> listSectionVideos() {
        List<Video> result = new ArrayList<>();
        synchronized (mCards) {
            List<DownloadItem> items = DownloadRegistry.instance(mContext).itemsNewestFirst();
            Map<String, Video> alive = new HashMap<>();
            for (DownloadItem item : items) {
                if (item.song) continue; // MEETUNE: songs are on MeeTune's own Downloads
                if (discardMissingCompleted(item)) continue;
                Video card = videoFor(item);
                alive.put(item.id, card);
                result.add(card);
            }
            mCards.clear();
            mCards.putAll(alive);
        }
        return result;
    }

    /** MEETUNE: a downloaded song's file (sound only), so MeeTune plays it from the phone; null when none is here. */
    @Nullable
    public String localSongUri(String videoId) {
        DownloadItem item = DownloadRegistry.instance(mContext).findKept(videoId, DownloadOption.KIND_AUDIO);
        return item != null ? item.outputUri : null;
    }

    @Override
    @Nullable
    public String localUriFor(String videoId) {
        DownloadItem item = DownloadRegistry.instance(mContext).findKept(videoId, DownloadOption.KIND_VIDEO);
        return item != null ? item.outputUri : null;
    }

    private final Map<String, Boolean> mShorts = new HashMap<>();

    /**
     * A completed item without an output URI, or whose output was deleted outside MeeTube, is no
     * longer a download. Keep queued/active/failed entries: they do not have an output file yet.
     */
    static boolean missingCompletedFile(DownloadItem item, DownloadStorage storage) {
        return item.isDone() && (item.outputUri == null || !storage.exists(item.outputUri));
    }

    /** Removes a stale completed item and its download metadata from the registry. */
    private boolean discardMissingCompleted(DownloadItem item) {
        if (!missingCompletedFile(item, new DownloadStorage(mContext))) {
            return false;
        }
        DownloadMenu.delete(mContext, item);
        mShorts.remove(item.id);
        return true;
    }

    /**
     * MEETUBE(shorts): a downloaded short (a finished file, portrait, 3 minutes or less) plays in the
     * Shorts player. Read from the file: a download never recorded it. Remembered per download.
     */
    public boolean isShort(@Nullable Video card) {
        DownloadItem item = itemFor(card);
        if (item == null || !item.isDone() || item.outputUri == null || item.isAudioOnly()
                || item.durationMs <= 0 || item.durationMs > 180_000) {
            return false;
        }
        Boolean known = mShorts.get(item.id);
        if (known != null) return known;
        boolean portrait = false;
        android.media.MediaMetadataRetriever retriever = new android.media.MediaMetadataRetriever();
        try {
            retriever.setDataSource(mContext, Uri.parse(item.outputUri));
            int w = Integer.parseInt(retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            int h = Integer.parseInt(retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            String rotation = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            boolean turned = "90".equals(rotation) || "270".equals(rotation);
            portrait = turned ? w > h : h > w;
        } catch (RuntimeException ignored) {
            // unreadable: a normal video
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
                // released
            }
        }
        mShorts.put(item.id, portrait);
        return portrait;
    }

    /** The registry entry behind a Downloads card, or null for any other card. */
    @Nullable
    public DownloadItem itemFor(@Nullable Video video) {
        if (video == null || video.downloadId == null) {
            return null;
        }
        String downloadId = video.downloadId;
        DownloadItem item = DownloadRegistry.instance(mContext).find(downloadId);
        if (item == null || discardMissingCompleted(item)) {
            // This card may have been built before the user deleted its file. Drop the stale local
            // marker so the normal watch route can resolve and stream the online video.
            video.localUri = null;
            video.downloadId = null;
            synchronized (mCards) {
                mCards.remove(downloadId);
            }
            mShorts.remove(downloadId);
            return null;
        }
        return item;
    }

    /** The card for an item - the same instance as long as the item lives, refreshed in place. */
    public Video videoFor(DownloadItem item) {
        Video card;
        synchronized (mCards) {
            card = mCards.get(item.id);
            if (card == null) {
                card = new Video();
                card.videoId = item.videoId;
                card.downloadId = item.id;
                card.title = item.title;
                card.author = item.author;
                mCards.put(item.id, card);
            }
        }
        sync(card, item);
        return card;
    }

    /** Refreshes every cached card from its item; returns the ones that exist. */
    public List<Video> syncCards() {
        List<Video> result = new ArrayList<>();
        DownloadRegistry registry = DownloadRegistry.instance(mContext);
        synchronized (mCards) {
            java.util.Iterator<Map.Entry<String, Video>> cards = mCards.entrySet().iterator();
            while (cards.hasNext()) {
                Map.Entry<String, Video> entry = cards.next();
                DownloadItem item = registry.find(entry.getKey());
                if (item == null || discardMissingCompleted(item)) {
                    entry.getValue().localUri = null;
                    entry.getValue().downloadId = null;
                    mShorts.remove(entry.getKey());
                    cards.remove();
                    continue;
                }
                sync(entry.getValue(), item);
                result.add(entry.getValue());
            }
        }
        return result;
    }

    private void sync(Video card, DownloadItem item) {
        card.localUri = item.isDone() ? item.outputUri : null;
        card.cardImageUrl = item.thumbPath != null && new File(item.thumbPath).exists()
                ? Uri.fromFile(new File(item.thumbPath)).toString()
                : item.thumbUrl;

        String status = DownloadProgressText.of(mContext, item);
        if (item.state == DownloadItem.STATE_DOWNLOADING && item.bytesTotal > 0) {
            // The thumbnail has the percent: the line keeps room for the speed and time left.
            card.secondTitle = DownloadOptions.formatBytes(item.bytesDone) + " / "
                    + DownloadOptions.formatBytes(item.bytesTotal) + DownloadProgressText.speed(mContext, item);
        } else {
            card.secondTitle = item.author != null && !item.author.isEmpty()
                    ? item.author + com.newtube.mobile.ui.common.MetaSeparator.DOT + status
                    : status;
        }

        // Every not-ready state carries a badge (and the thumbnail is dimmed by the card), so a
        // download never looks like a video that can be played yet.
        switch (item.state) {
            case DownloadItem.STATE_DONE:
                card.badge = item.durationMs > 0 ? DownloadOptions.formatDuration(item.durationMs) : null;
                card.percentWatched = -1;
                break;
            case DownloadItem.STATE_DOWNLOADING: {
                int percent = item.progressPercent();
                card.badge = percent >= 0 ? percent + "%" : mContext.getString(R.string.mobile_download_badge_downloading);
                card.percentWatched = Math.max(1, percent);
                break;
            }
            case DownloadItem.STATE_PROCESSING:
                card.badge = mContext.getString(R.string.mobile_download_state_processing);
                card.percentWatched = 100;
                break;
            case DownloadItem.STATE_PAUSED: {
                int percent = item.progressPercent();
                card.badge = mContext.getString(R.string.mobile_download_badge_paused);
                card.percentWatched = percent >= 0 ? Math.max(1, percent) : -1;
                break;
            }
            case DownloadItem.STATE_FAILED:
                card.badge = mContext.getString(R.string.mobile_download_badge_failed);
                card.percentWatched = -1;
                break;
            case DownloadItem.STATE_QUEUED:
            default:
                card.badge = mContext.getString(R.string.mobile_download_badge_queued);
                card.percentWatched = -1;
                break;
        }
    }

}
