package com.newtube.mobile.downloads;

import android.content.Context;

import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter;
import com.liskovsoft.smartyoutubetv2.common.misc.VideoDownloads;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;

/** MEETUBE(playlist page): one quality choice, then the same format selection and queue as DownloadPicker. */
public final class PlaylistDownloads {
    public interface QualityCallback {
        void onQuality(int quality);
    }

    public interface Callback {
        void onQueued(int queued);
    }

    private PlaylistDownloads() {
    }

    public static void chooseQuality(Context context, QualityCallback callback) {
        int preset = AutoDownload.defaultQuality(context);
        if (preset != AutoDownload.ASK) {
            callback.onQuality(preset);
            return;
        }
        AppDialogPresenter dialog = AppDialogPresenter.instance(context);
        addQuality(dialog, context.getString(R.string.mobile_playlist_download_best), AutoDownload.BEST, callback);
        for (int height : AutoDownload.HEIGHTS) {
            addQuality(dialog, height + "p", height, callback);
        }
        addQuality(dialog, context.getString(R.string.mobile_download_audio_only), AutoDownload.AUDIO, callback);
        dialog.showDialog(context.getString(R.string.mobile_playlist_download_quality));
    }

    private static void addQuality(AppDialogPresenter dialog, String label, int quality, QualityCallback callback) {
        dialog.appendSingleButton(UiOptionItem.from(label, option -> {
            dialog.closeDialog();
            callback.onQuality(quality);
        }));
    }

    public static void enqueue(Context context, List<Video> videos, int quality, Callback callback) {
        enqueue(context, videos, quality, false, callback);
    }

    /**
     * {@code song}: MeeTune's, sound only at {@code quality} (AUDIO or AUDIO_LOW), listed in its Library > Downloads.
     *
     * <p>Issue #780: every track goes in the saved list at once, and each one's formats are looked up at its
     * turn ({@link DownloadJob}). Looked up here, one by one, the tracks not reached yet were lost when the
     * process died or the page closed.
     */
    public static void enqueue(Context context, List<Video> videos, int quality, boolean song, Callback callback) {
        Context app = context.getApplicationContext();
        Single.fromCallable(() -> {
            DownloadRegistry registry = DownloadRegistry.instance(app);
            Set<String> seen = new HashSet<>();
            int queued = 0;
            for (Video video : videos) {
                if (!VideoDownloads.canDownload(video) || !seen.add(video.videoId)) {
                    continue;
                }
                synchronized (registry) {
                    if (alreadyHere(registry, video.videoId, song)) {
                        continue;
                    }
                    DownloadItem failed = registry.findFailed(video.videoId, song);
                    if (failed != null) { // again, in the quality asked now
                        failed.wanted = quality;
                        MobileDownloadService.requeueFailed(failed);
                    } else {
                        String thumb = video.getCardImageUrl();
                        if (thumb == null || !thumb.startsWith("http")) {
                            thumb = "https://i.ytimg.com/vi/" + video.videoId + "/hqdefault.jpg";
                        }
                        registry.add(DownloadItem.waiting(video.videoId, video.getTitle() != null ? video.getTitle() : video.videoId,
                                video.getAuthor(), thumb, quality, song));
                    }
                    queued++;
                }
            }
            if (queued > 0) {
                registry.notifyChanged();
                MobileDownloadService.kick(app);
            }
            return queued;
        }).subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread())
                .subscribe(callback::onQueued, error -> callback.onQueued(0));
    }

    /** The format a download in {@code quality} takes; null when the video has none. */
    @Nullable
    static DownloadOption option(Context context, MediaItemFormatInfo info, int quality, boolean song) {
        return quality == DownloadPicker.AUDIO_LOW || song && quality == AutoDownload.AUDIO
                ? DownloadOptions.song(info.getAdaptiveFormats(), quality == DownloadPicker.AUDIO_LOW)
                : AutoDownload.pick(DownloadOptions.build(info.getAdaptiveFormats(), info.getUrlFormats(),
                        com.newtube.mobile.player.VideoCodec.forDownloads(context)), quality);
    }

    private static boolean alreadyHere(DownloadRegistry registry, String videoId, boolean song) {
        DownloadItem audio = registry.findKept(videoId, DownloadOption.KIND_AUDIO);
        if (song && audio != null && !audio.song) { // MeeTube's sound download: on MeeTune's Downloads now (#468)
            audio.song = true;
            registry.notifyChanged();
        }
        // A song only needs its sound: a downloaded video of it is no MeeTune download.
        return registry.findActive(videoId) != null || audio != null
                || (!song && registry.findKept(videoId, DownloadOption.KIND_VIDEO) != null);
    }
}
