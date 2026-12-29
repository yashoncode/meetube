package com.newtube.mobile;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.newtube.mobile.ui.meetune.MeeTuneLockCode;
import com.newtube.mobile.ui.meetune.MeeTuneLockKeypad;
import com.newtube.mobile.ui.profiles.ProfileAvatar;

/**
 * MEETUBE(profiles): the 4 or 6 digit PIN of a profile: MeeTune's passcode and its keypad, with a file per profile.
 * "Forgot PIN?" is the phone's own screen lock, as there.
 */
public final class ProfilePin {
    private ProfilePin() {
    }

    /** Not under the profile's own scope: the PIN is asked for from outside the profile. */
    private static String file(String profileId) {
        return "profile_pin_" + (profileId.isEmpty() ? "main" : profileId);
    }

    public static boolean isSet(@NonNull Context context, @NonNull String profileId) {
        return MeeTuneLockCode.isSet(context, file(profileId));
    }

    /** {@code right} runs after the right PIN, at once when there is none; {@code cancelled} when they back out. */
    public static void ask(@NonNull Activity activity, @NonNull String profileId, @NonNull Runnable right,
            @Nullable Runnable cancelled) {
        dialog(activity, profileId, right, cancelled);
    }

    static Dialog dialog(Activity activity, String profileId, Runnable right, @Nullable Runnable cancelled) {
        return MeeTuneLockKeypad.ask(activity, file(profileId), name(activity, profileId), null, true, right, cancelled);
    }

    /** A new PIN, typed twice. It takes the place of the old one; the caller asked for that first. */
    public static void create(@NonNull Activity activity, @NonNull String profileId, @NonNull Runnable done) {
        MeeTuneLockKeypad.create(activity, file(profileId), name(activity, profileId), null, 4, () -> {
            if (Profiles.active(activity).id.equals(profileId)) {
                ProfileLock.onPinSet(activity);
            }
            done.run();
        });
    }

    public static void clear(@NonNull Context context, @NonNull String profileId) {
        context.deleteSharedPreferences(file(profileId));
    }

    private static CharSequence name(Context context, String profileId) {
        for (Profiles.Profile profile : Profiles.all(context)) {
            if (profile.id.equals(profileId)) {
                return ProfileAvatar.name(context, profile);
            }
        }
        return "";
    }
}
