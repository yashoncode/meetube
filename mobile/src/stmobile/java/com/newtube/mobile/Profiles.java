package com.newtube.mobile;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.liskovsoft.mediaserviceinterfaces.oauth.Account;
import com.liskovsoft.sharedutils.prefs.GlobalPreferences;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.youtubeapi.app.Incognito;
import com.liskovsoft.youtubeapi.app.ProfileScope;
import com.liskovsoft.youtubeapi.service.YouTubeSignInService;
import com.newtube.mobile.ui.signin.OneAccount;
import com.newtube.mobile.ui.signin.WebSignInState;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * MEETUBE(profiles): "Who's watching?". Optional: until someone adds a profile there is only the main one,
 * and nothing in the app differs from before profiles existed. A switch restarts the app, so no list, cache
 * or player of one person is ever left in memory for the next; the statics here hold for the whole process.
 */
public final class Profiles {
    public static final int NORMAL = 0;
    public static final int KIDS = 1;
    public static final int STUDENT = 2;
    public static final int INCOGNITO = 3;

    /** The profile that was always there. Its id is empty, and so is its storage key. */
    public static final String MAIN = "";

    private static final String FILE = "meetube_profiles";
    private static final String LIST = "list";
    private static final String ACTIVE = "active";
    private static final String NEXT_ID = "next_id";
    private static final String ASK_AT_START = "ask_at_start";
    private static final String MAIN_ACCOUNT = "main_account";
    /** When the PIN of the profile being switched to was typed: the restart right after doesn't ask again. */
    private static final String OPENED_AT = "opened_at";
    private static final long OPENED_MS = 60_000;
    private static final long KIDS_PIN_MS = 60_000;

    private static volatile int sType = NORMAL;
    private static volatile boolean sApprovedOnly;
    /** The PIN was typed since the app started (or since it was last away for long: ProfileLock). */
    static volatile boolean sUnlocked;
    /** When a grown-up last typed the Kids PIN, since the phone started. */
    private static long sKidsPinAt;

    public static final class Profile {
        public final String id;
        public final int type;
        public String name;
        /** Which of the picker's colours, from 0. */
        public int color;
        /** The YouTube account it uses ({@link #accountKey}), any number may use the same; or null: kept on this phone only. */
        @Nullable
        public String account;
        /** Kids: only channels a grown-up subscribed this profile to. */
        public boolean approvedOnly;

        Profile(String id, int type) {
            this.id = id;
            this.type = type;
        }

        public boolean isMain() {
            return id.isEmpty();
        }
    }

    private Profiles() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** First thing in the main process, before any settings, account or engine class is touched. */
    @SuppressLint("ApplySharedPref")
    static void install(@NonNull Context context) {
        long opened = prefs(context).getLong(OPENED_AT, 0);
        if (opened != 0) {
            long ago = System.currentTimeMillis() - opened;
            sUnlocked = ago >= 0 && ago < OPENED_MS;
            prefs(context).edit().remove(OPENED_AT).commit(); // once
        }
        String id = prefs(context).getString(ACTIVE, MAIN);
        for (Profile profile : added(context)) {
            if (profile.type == INCOGNITO) {
                // A fresh start each time, also after a crash, and nothing left behind for the profile after it: the
                // process it was left in could still write a moment.
                ProfileData.wipe(context, scope(profile));
            }
            if (profile.id.equals(id)) {
                ProfileScope.sKey = scope(profile);
                GlobalPreferences.sProfile = ProfileScope.sKey;
                ProfileScope.sRestricted = profile.type == KIDS;
                ProfileScope.sWebOff = profile.account == null;
                ProfileScope.sOwnFeed = sharesAccount(all(context), profile);
                sApprovedOnly = profile.type == KIDS && profile.approvedOnly;
                sType = profile.type;
                if (isIncognito()) {
                    Incognito.sOn = true;
                }
            }
        }
    }

    /** What its personal data is stored under. */
    @NonNull
    public static String scope(@NonNull Profile profile) {
        return profile.isMain() ? "" : profile.id + "~";
    }

    /**
     * The name of a file or folder that is someone's own: each added profile has its own. Settings files need no
     * such call, every context does it for them (ProfileSettings).
     */
    @NonNull
    public static String file(@NonNull String name) {
        return ProfileScope.isMain() ? name : ProfileScope.sKey + name;
    }

    public static boolean isMain() {
        return ProfileScope.isMain();
    }

    public static boolean isKids() {
        return sType == KIDS;
    }

    public static boolean isStudent() {
        return sType == STUDENT;
    }

    public static boolean isIncognito() {
        return sType == INCOGNITO;
    }

    /** Kids with "Only channels I approve" on. */
    public static boolean isApprovedOnly() {
        return sApprovedOnly;
    }

    /** Someone added a profile. While false, no screen may show anything about profiles but the way to add one. */
    public static boolean isUsed(@NonNull Context context) {
        return !added(context).isEmpty();
    }

    /** Everyone, the main profile first. Its name is empty when never set: show the account's. */
    @NonNull
    public static List<Profile> all(@NonNull Context context) {
        List<Profile> all = new ArrayList<>();
        Profile main = new Profile(MAIN, NORMAL);
        main.name = prefs(context).getString("main_name", "");
        main.color = prefs(context).getInt("main_color", 0);
        main.account = prefs(context).getString(MAIN_ACCOUNT, null);
        all.add(main);
        all.addAll(added(context));
        return all;
    }

    @NonNull
    public static Profile active(@NonNull Context context) {
        List<Profile> all = all(context);
        for (Profile profile : all) {
            if (scope(profile).equals(ProfileScope.sKey)) {
                return profile;
            }
        }
        return all.get(0);
    }

    private static List<Profile> added(Context context) {
        return parse(prefs(context).getString(LIST, null));
    }

    static List<Profile> parse(@Nullable String json) {
        List<Profile> list = new ArrayList<>();
        if (json == null) {
            return list;
        }
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.getJSONObject(i);
                Profile profile = new Profile(item.getString("id"), item.getInt("type"));
                profile.name = item.getString("name");
                profile.color = item.optInt("color");
                profile.account = item.has("account") ? item.getString("account") : null;
                profile.approvedOnly = item.optBoolean("approved_only");
                list.add(profile);
            }
        } catch (JSONException e) {
            // Our own file: what could be read is kept.
        }
        return list;
    }

    static String write(List<Profile> list) {
        JSONArray array = new JSONArray();
        try {
            for (Profile profile : list) {
                array.put(new JSONObject().put("id", profile.id).put("type", profile.type).put("name", profile.name)
                        .put("color", profile.color).put("account", profile.account) // null leaves the key out
                        .put("approved_only", profile.approvedOnly));
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return array.toString();
    }

    /** A profile before this one has the same account: its history and Home are that one's, this one keeps its own. */
    static boolean sharesAccount(List<Profile> all, Profile profile) {
        for (Profile each : all) {
            if (each.id.equals(profile.id)) {
                return false;
            }
            if (profile.account != null && profile.account.equals(each.account)) {
                return true;
            }
        }
        return false;
    }

    /** A new profile; the caller gives it its account and saves it. */
    @NonNull
    public static Profile add(@NonNull Context context, int type, @NonNull String name, int color) {
        int number = prefs(context).getInt(NEXT_ID, 1); // never reused: a removed profile's leftovers stay unreachable
        Profile profile = new Profile("p" + number, type);
        profile.name = name;
        profile.color = color;
        List<Profile> list = added(context);
        list.add(profile);
        prefs(context).edit().putInt(NEXT_ID, number + 1).putString(LIST, write(list)).apply();
        return profile;
    }

    /** Keeps a changed name, colour, account or approved-only switch. */
    public static void save(@NonNull Context context, @NonNull Profile changed) {
        if (changed.isMain()) {
            prefs(context).edit().putString("main_name", changed.name).putInt("main_color", changed.color).apply();
            return;
        }
        List<Profile> list = added(context);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(changed.id)) {
                list.set(i, changed);
            }
        }
        prefs(context).edit().putString(LIST, write(list)).apply();
    }

    /** Removes a profile that is not in use, and everything it kept. */
    public static void remove(@NonNull Context context, @NonNull Profile profile) {
        if (profile.isMain() || scope(profile).equals(ProfileScope.sKey)) {
            return;
        }
        List<Profile> list = added(context);
        list.removeIf(p -> p.id.equals(profile.id));
        prefs(context).edit().putString(LIST, write(list)).apply();
        ProfilePin.clear(context, profile.id);
        ProfileData.wipe(context, scope(profile));
    }

    public static boolean asksAtStart(@NonNull Context context) {
        return isUsed(context) && prefs(context).getBoolean(ASK_AT_START, false);
    }

    public static void setAsksAtStart(@NonNull Context context, boolean ask) {
        prefs(context).edit().putBoolean(ASK_AT_START, ask).apply();
    }

    /** Runs {@code then}, in Kids only after its PIN (when one is set): Settings, accounts, managing profiles. */
    public static void guard(@NonNull Activity activity, @NonNull Runnable then) {
        if (isKids() && ProfilePin.isSet(activity, active(activity).id)) {
            ProfilePin.ask(activity, active(activity).id, () -> {
                sKidsPinAt = SystemClock.elapsedRealtime();
                then.run();
            }, null);
        } else {
            then.run();
        }
    }

    /**
     * {@link #guard} for the sign-in screens themselves: many buttons lead there, and one leads to the other. Backing
     * out closes the screen; a PIN typed on the way there isn't asked for again.
     */
    public static void guardScreen(@NonNull Activity screen, @NonNull Runnable then) {
        if (isKids() && ProfilePin.isSet(screen, active(screen).id)
                && (sKidsPinAt == 0 || SystemClock.elapsedRealtime() - sKidsPinAt > KIDS_PIN_MS)) {
            ProfilePin.ask(screen, active(screen).id, () -> {
                sKidsPinAt = SystemClock.elapsedRealtime();
                then.run();
            }, screen::finish);
        } else {
            then.run();
        }
    }

    /**
     * Whether opening this profile asks for its PIN. A Kids PIN is the other way round: anyone may go in, and it is
     * asked for on the way out.
     */
    public static boolean isLocked(@NonNull Context context, @NonNull Profile profile) {
        return profile.type != KIDS && ProfilePin.isSet(context, profile.id);
    }

    /** The profile in use is locked and its PIN wasn't typed yet: ProfileLock covers the app until it is. */
    public static boolean needsUnlock(@NonNull Context context) {
        return !sUnlocked && isLocked(context, active(context));
    }

    /** Restarts the app as {@code to}. The caller asked for the PIN it takes and shows that it is working. */
    @SuppressLint("ApplySharedPref")
    public static void switchTo(@NonNull Activity activity, @NonNull Profile to) {
        Profile from = active(activity);
        if (from.id.equals(to.id)) {
            return;
        }
        Account selected = null;
        Account wanted = null;
        List<Account> accounts = OneAccount.accounts();
        for (Account account : accounts) {
            if (account.isSelected()) {
                selected = account;
            }
            if (accountKey(account).equals(to.account)) {
                wanted = account;
            }
        }
        // Each profile comes back with the account it was left with, a change in the accounts sheet included.
        if (!accounts.isEmpty()) { // else signed out everywhere, or not read yet: what is stored stays
            from.account = selected != null && from.type != INCOGNITO ? accountKey(selected) : null;
        }
        if (from.isMain()) {
            prefs(activity).edit().putString(MAIN_ACCOUNT, from.account).commit();
        } else {
            save(activity, from);
        }
        if (!to.isMain() && to.account != null && wanted == null && !accounts.isEmpty()) {
            to.account = null; // signed out meanwhile: on this phone only again
            save(activity, to);
        }
        // Only on disk: an account change now would drop the feeds and the visitor of the profile being left.
        YouTubeSignInService.instance().selectForNextStart(wanted);
        WebSignInState.Account web = OneAccount.webFor(activity, wanted);
        if (web != null && !to.isMain()) { // the main profile's is as it left it
            WebSignInState.selectForNextStart(activity, scope(to), web.slot);
        }
        prefs(activity).edit().putString(ACTIVE, to.id).putLong(OPENED_AT, System.currentTimeMillis())
                .commit(); // on disk before the process goes
        // The new videos of the one leaving are not for the next to open; its bell page still lists them.
        androidx.core.app.NotificationManagerCompat.from(activity).cancelAll();
        Utils.restartTheApp(activity.getApplicationContext());
    }

    /** Names an account across restarts: two channels of one person can share a name or an email, not both. */
    @NonNull
    public static String accountKey(@NonNull Account account) {
        return account.getName() + "\n" + account.getEmail();
    }

    /** The account in use changed within an added profile: a signed-out one doesn't speak through the web sign-in. */
    public static void onAccount(@NonNull Context context, @Nullable Account account) {
        if (!ProfileScope.isMain()) {
            ProfileScope.sWebOff = account == null;
            Profile profile = active(context);
            profile.account = account != null ? accountKey(account) : null;
            save(context, profile); // the next start decides by it
            ProfileScope.sOwnFeed = sharesAccount(all(context), profile);
        }
    }

    // What each kind of profile goes without. One place, so a screen asks "is it hidden", never "who is it".

    public static boolean hidesHomeFeed() {
        return isStudent();
    }

    public static boolean hidesShorts() {
        return isStudent() || isKids();
    }

    /** Suggested videos under the player, and autoplay into them. */
    public static boolean hidesSuggestions() {
        return isStudent();
    }

    public static boolean hidesComments() {
        return isKids();
    }

    public static boolean hidesLiveChat() {
        return isKids();
    }

    public static boolean hidesMeeTune() {
        return isKids();
    }

    /** New upload notifications and automatic downloads. */
    public static boolean hidesBackgroundWork() {
        return isKids() || isIncognito();
    }
}
