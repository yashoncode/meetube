package com.newtube.mobile;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity;
import com.newtube.mobile.ui.common.MobileActivity;
import com.newtube.mobile.ui.profiles.ProfilePickerActivity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * MEETUBE(profiles): while the profile in use waits for its PIN, every screen that comes up is emptied and the
 * keypad lies over it. Nothing is registered until a profile that is opened with a PIN is in use. What plays in
 * the background goes on.
 */
public final class ProfileLock implements Application.ActivityLifecycleCallbacks {
    private static final long AWAY_MS = 5 * 60_000;
    @Nullable
    private static ProfileLock sInstance;
    /** The picker is on its way up: it asks instead of the screen under it. */
    private static boolean sPicking;

    private final Set<Activity> mStarted = Collections.newSetFromMap(new WeakHashMap<>());
    /** The emptied screens, each with its keypad once that is up. */
    private final Map<Activity, Dialog> mCovered = new WeakHashMap<>();
    private long mAwaySince = -1;

    private ProfileLock() {
    }

    static void install(@NonNull Application app) {
        if (Profiles.isLocked(app, Profiles.active(app))) {
            register(app);
        }
    }

    private static ProfileLock register(Application app) {
        if (sInstance == null) {
            sInstance = new ProfileLock();
            app.registerActivityLifecycleCallbacks(sInstance);
        }
        return sInstance;
    }

    /** The profile in use just got a PIN: whoever chose it is in, and it counts from the next time. */
    static void onPinSet(Activity activity) {
        if (Profiles.isLocked(activity, Profiles.active(activity))) {
            Profiles.sUnlocked = true;
            register(activity.getApplication()).mStarted.add(activity);
        }
    }

    /** The right PIN was typed: every screen is back. */
    public static void unlock() {
        Profiles.sUnlocked = true;
        if (sInstance != null) {
            for (Activity activity : new ArrayList<>(sInstance.mCovered.keySet())) {
                sInstance.uncover(activity);
            }
        }
    }

    public static void setPicking(boolean picking) {
        sPicking = picking;
    }

    /** For a screen whose own reason to stay uncovered just went (MeeTune's lock screen closed). */
    public static void check(@NonNull Activity activity) {
        if (sInstance != null) {
            sInstance.cover(activity, true);
        }
    }

    static boolean isLongAway(long since, long now) {
        return since >= 0 && now - since > AWAY_MS;
    }

    private void cover(Activity activity, boolean ask) {
        // MeeTune's lock screen lies over the phone's own: it shows the song and lets nobody in.
        boolean lockScreen = activity instanceof MobileActivity && ((MobileActivity) activity).showsLockScreen();
        if (lockScreen || !Profiles.needsUnlock(activity)) {
            uncover(activity);
            return;
        }
        if (activity instanceof ProfilePickerActivity || activity instanceof SplashActivity || activity.isFinishing()
                || activity.isDestroyed() || activity.isInPictureInPictureMode()) {
            return;
        }
        Dialog keypad = mCovered.get(activity);
        content(activity).setVisibility(View.INVISIBLE);
        mCovered.put(activity, keypad);
        if (ask && !sPicking && (keypad == null || !keypad.isShowing())) {
            mCovered.put(activity, ProfilePin.dialog(activity, Profiles.active(activity).id, ProfileLock::unlock,
                    () -> leave(activity)));
        }
    }

    private void uncover(Activity activity) {
        if (!mCovered.containsKey(activity)) {
            return;
        }
        Dialog keypad = mCovered.remove(activity);
        content(activity).setVisibility(View.VISIBLE);
        dismiss(keypad);
    }

    private static View content(Activity activity) {
        return activity.findViewById(android.R.id.content);
    }

    private static void dismiss(@Nullable Dialog keypad) {
        if (keypad != null && keypad.isShowing()) {
            try {
                keypad.dismiss();
            } catch (IllegalArgumentException ignored) {
                // its window went with the activity
            }
        }
    }

    /** No PIN, no way in: someone else can take over, or the app goes away. */
    private static void leave(Activity activity) {
        if (Profiles.isUsed(activity)) {
            ProfilePickerActivity.open(activity);
        } else {
            activity.moveTaskToBack(true);
        }
    }

    @Override
    public void onActivityStarted(@NonNull Activity activity) {
        if (mStarted.isEmpty() && isLongAway(mAwaySince, SystemClock.elapsedRealtime())) {
            Profiles.sUnlocked = false;
        }
        mStarted.add(activity);
        cover(activity, false);
    }

    @Override
    public void onActivityResumed(@NonNull Activity activity) {
        cover(activity, true);
        if (activity.isInPictureInPictureMode()) { // on its way out of it: it says so only a moment later
            activity.getWindow().getDecorView().postDelayed(() -> cover(activity, true), 500);
        }
    }

    @Override
    public void onActivityStopped(@NonNull Activity activity) {
        mStarted.remove(activity);
        if (mStarted.isEmpty()) {
            mAwaySince = SystemClock.elapsedRealtime();
        }
    }

    @Override
    public void onActivityDestroyed(@NonNull Activity activity) {
        mStarted.remove(activity);
        dismiss(mCovered.remove(activity));
    }

    @Override
    public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) {
    }

    @Override
    public void onActivityPaused(@NonNull Activity activity) {
    }

    @Override
    public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) {
    }
}
