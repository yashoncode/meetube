package com.newtube.mobile;

import android.app.Activity;
import android.app.Application;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.mediaserviceinterfaces.oauth.Account;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.SuggestionsController;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.BrowsePresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.common.misc.ProfileLimits;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.youtubeapi.app.ProfileScope;
import com.liskovsoft.youtubeapi.channelgroups.PhoneSubs;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;
import com.liskovsoft.youtubeapi.service.YouTubeSignInService;
import com.newtube.mobile.ui.common.FocusTimer;
import com.newtube.mobile.ui.common.MobileSnackbar;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * MEETUBE(profiles): "Only channels I approve" of a Kids profile. A channel is approved by subscribing this
 * profile to it, on this phone or with its account. The account's list is kept, so it is known at the next start
 * and offline. An account shared with another profile approves nothing: it holds a grown-up's own channels. Nothing here is created for any other profile.
 */
public final class ApprovedChannels implements ProfileLimits.Approval, Application.ActivityLifecycleCallbacks {
    private static final String FILE = "meetube_approved";
    private static final long RETRY_MS = 60_000;

    private final Application mApp;
    /** Channel id to name; each map is replaced as a whole, never changed. */
    private volatile Map<String, String> mPhone = Collections.emptyMap();
    private volatile Map<String, String> mAccount = Collections.emptyMap();
    /** What is subscribed to is known, if only from the last time. */
    private volatile boolean mReady;
    /** The account whose list {@link #mAccount} is, or null: signed out. */
    @Nullable
    private String mAccountKey;
    private boolean mStarted;
    private boolean mAnswered;
    private long mAskedAt;
    private final MediaServiceManager.AccountChangeListener mOnAccount = account -> restart();

    // Main thread only
    /** The video that came before the list did. */
    @Nullable
    private Runnable mWaiting;
    @Nullable
    private Activity mTop;
    /** The question until it is answered: it follows whichever screen comes up. */
    @Nullable
    private Runnable mPending;
    @Nullable
    private AlertDialog mDialog;

    private ApprovedChannels(Application app) {
        mApp = app;
    }

    /** What the profile in use goes without, for the code that can't see {@link Profiles}. */
    static void install(@NonNull Application app) {
        ProfileLimits.sNoShorts = Profiles.hidesShorts();
        ProfileLimits.sNoSuggestions = Profiles.hidesSuggestions();
        ProfileLimits.sNoLiveChat = Profiles.hidesLiveChat();
        if (Profiles.isUsed(app)) { // the widget still shows the last profile's song
            LaunchMilestones.runAfterFirstFrame(4_000, () -> com.newtube.mobile.ui.meetune.MeeTuneWidget.idle(app));
        }
        if (Profiles.isApprovedOnly()) {
            ApprovedChannels approved = new ApprovedChannels(app);
            app.registerActivityLifecycleCallbacks(approved);
            PhoneSubs.watcher = approved::onPhoneChanged;
            PhoneSubs.accountWatcher = approved::onAccountSubscribed;
            ProfileLimits.sApproval = approved;
        }
    }

    @Override
    public boolean isApproved(@Nullable String channelId, @Nullable String name) {
        load();
        if (channelId != null) {
            return mPhone.containsKey(channelId) || mAccount.containsKey(channelId);
        }
        // Only for a list: what plays is asked by its id.
        return name != null && !name.isEmpty() && (mPhone.containsValue(name) || mAccount.containsValue(name));
    }

    @Override
    public boolean holds(@NonNull Video video, @NonNull Runnable play) {
        if (isApproved(video.channelId, null)) {
            return false;
        }
        if (mReady) {
            Utils.post(() -> { // after the loader's spinner
                PlaybackView player = PlaybackPresenter.instance(mApp).getView();
                if (player != null && isCurrent(video)) {
                    player.showProgressBar(false);
                    player.showPlaybackNotice((mTop != null ? mTop : mApp).getString(R.string.mobile_profile_not_approved));
                }
            });
            ask(video, play);
        } else {
            mWaiting = play;
        }
        return true;
    }

    @Override
    public void guard(@NonNull Runnable then) {
        if (mTop != null) {
            Profiles.guard(mTop, then);
        }
    }

    // The list. Not read at start: that would touch the engine before it is set up.

    private synchronized void load() {
        long now = SystemClock.elapsedRealtime();
        if (mStarted && (mAnswered || now - mAskedAt < RETRY_MS)) {
            return;
        }
        mAskedAt = now;
        if (!mStarted) {
            mStarted = true;
            MediaServiceManager.instance().addAccountListener(mOnAccount); // added once however often it is called
            Account account = ProfileScope.sOwnFeed ? null : YouTubeSignInService.instance().getSelectedAccount();
            mAccountKey = account != null ? Profiles.accountKey(account) : null;
            mPhone = channels(PhoneSubs.getChannels());
            Map<String, String> kept = kept(mAccountKey);
            mAccount = kept != null ? kept : Collections.emptyMap();
            mReady = mAccountKey == null || kept != null;
        }
        String key = mAccountKey;
        if (key == null) {
            mAnswered = true;
            return;
        }
        RxHelper.execute(YouTubeServiceManager.instance().getContentService().getSubscribedChannelsObserve(),
                channels -> onAccountList(key, channels(channels)), error -> onAccountList(key, null));
    }

    private void restart() {
        synchronized (this) {
            mStarted = false;
            mAnswered = false;
        }
        load();
        onChanged();
    }

    private void onAccountList(String key, @Nullable Map<String, String> channels) {
        boolean changed;
        synchronized (this) {
            if (!key.equals(mAccountKey)) {
                return; // another account meanwhile
            }
            mReady = true; // no answer: only what is kept on this phone, asked for again later
            mAnswered = channels != null;
            changed = channels != null && !channels.equals(mAccount);
            if (changed) {
                mAccount = channels;
                keep(key, channels);
            }
        }
        if (changed) {
            onChanged();
        } else {
            Utils.post(this::playWaiting);
        }
    }

    private void onPhoneChanged() {
        mPhone = channels(PhoneSubs.getChannels());
        onChanged();
    }

    private void onAccountSubscribed(String channelId, boolean on) {
        if (ProfileScope.sOwnFeed) {
            PhoneSubs.set(on, channelId, null, null); // onPhoneChanged takes it from there
            return;
        }
        synchronized (this) {
            if (mAccountKey == null) {
                return;
            }
            Map<String, String> channels = new HashMap<>(mAccount);
            if (on) {
                channels.put(channelId, ""); // its name comes with the next list
            } else {
                channels.remove(channelId);
            }
            mAccount = channels;
            keep(mAccountKey, channels);
        }
        onChanged();
    }

    /** What is on screen was picked by the list as it was. */
    private void onChanged() {
        Utils.post(() -> {
            playWaiting();
            BrowsePresenter.instance(mApp).refresh(false);
        });
    }

    private void playWaiting() {
        Runnable play = mWaiting;
        if (play != null && mReady) {
            mWaiting = null;
            play.run();
        }
    }

    private static Map<String, String> channels(@Nullable MediaGroup group) {
        Map<String, String> channels = new HashMap<>();
        if (group != null && group.getMediaItems() != null) {
            for (MediaItem item : group.getMediaItems()) {
                if (item != null && item.getChannelId() != null) {
                    channels.put(item.getChannelId(), Objects.toString(item.getTitle(), ""));
                }
            }
        }
        return channels;
    }

    private SharedPreferences prefs() {
        return mApp.getSharedPreferences(Profiles.file(FILE), Activity.MODE_PRIVATE);
    }

    private void keep(String accountKey, Map<String, String> channels) {
        Set<String> lines = new HashSet<>();
        for (Map.Entry<String, String> channel : channels.entrySet()) {
            lines.add(channel.getKey() + "\n" + channel.getValue());
        }
        prefs().edit().putStringSet(accountKey, lines).apply();
    }

    @Nullable
    private Map<String, String> kept(@Nullable String accountKey) {
        Set<String> lines = accountKey != null ? prefs().getStringSet(accountKey, null) : null;
        if (lines == null) {
            return null;
        }
        Map<String, String> channels = new HashMap<>();
        for (String line : lines) {
            int end = line.indexOf('\n');
            channels.put(line.substring(0, end), line.substring(end + 1));
        }
        return channels;
    }

    // The question

    private boolean isCurrent(Video video) {
        return PlaybackPresenter.instance(mApp).getVideo() == video;
    }

    private void ask(Video video, Runnable play) {
        dismiss();
        if (!isCurrent(video)) {
            mPending = null;
            return;
        }
        mPending = () -> ask(video, play);
        Activity activity = mTop;
        if (activity == null || activity.isFinishing()) {
            return;
        }
        String name = video.getAuthor();
        mDialog = FocusTimer.frosted(new MaterialAlertDialogBuilder(activity, R.style.MobileAlertDialog)
                .setTitle(R.string.mobile_profile_not_approved)
                .setMessage(name != null ? activity.getString(R.string.mobile_profile_not_approved_text, name)
                        : activity.getString(R.string.mobile_profile_not_approved_text_unnamed))
                .setPositiveButton(R.string.mobile_profile_approve, (dialog, which) -> {
                    mPending = null;
                    Profiles.guard(activity, () -> approve(activity, video, play));
                })
                .setNegativeButton(R.string.mobile_sheet_close, (dialog, which) -> mPending = null)
                .setOnCancelListener(dialog -> mPending = null));
        mDialog.setOwnerActivity(activity);
        mDialog.show();
    }

    private void approve(Activity activity, Video video, Runnable play) {
        String id = video.channelId;
        String name = video.getAuthor();
        if (id == null) {
            return;
        }
        RxHelper.execute(YouTubeSignInService.instance().isSigned() && !ProfileScope.sOwnFeed
                        ? YouTubeServiceManager.instance().getMediaItemService().subscribeObserve(id)
                        : RxHelper.fromRunnable(() -> PhoneSubs.set(true, id, name, null)),
                error -> Utils.post(() -> MobileSnackbar.show(activity, R.string.subscribe_failed)),
                () -> Utils.post(() -> {
                    video.isSubscribed = true;
                    SuggestionsController.onUserStateChanged();
                    play.run();
                }));
    }

    private void dismiss() {
        if (mDialog != null && mDialog.isShowing()) {
            try {
                mDialog.dismiss();
            } catch (IllegalArgumentException ignored) {
                // its window went with the activity
            }
        }
        mDialog = null;
    }

    @Override
    public void onActivityResumed(@NonNull Activity activity) {
        mTop = activity;
        if (mPending != null && (mDialog == null || !mDialog.isShowing() || mDialog.getOwnerActivity() != activity)) {
            mPending.run();
        }
    }

    @Override
    public void onActivityPaused(@NonNull Activity activity) {
        if (mTop == activity) {
            mTop = null;
        }
    }

    @Override
    public void onActivityDestroyed(@NonNull Activity activity) {
        if (mDialog != null && mDialog.getOwnerActivity() == activity) {
            dismiss();
        }
    }

    @Override
    public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) {
    }

    @Override
    public void onActivityStarted(@NonNull Activity activity) {
    }

    @Override
    public void onActivityStopped(@NonNull Activity activity) {
    }

    @Override
    public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) {
    }
}
