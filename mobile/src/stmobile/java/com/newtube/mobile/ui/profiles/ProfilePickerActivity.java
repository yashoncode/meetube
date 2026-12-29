package com.newtube.mobile.ui.profiles;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ProfileLock;
import com.newtube.mobile.ProfilePin;
import com.newtube.mobile.Profiles;
import com.newtube.mobile.ui.common.Accent;
import com.newtube.mobile.ui.common.HomeEffect;
import com.newtube.mobile.ui.common.MobileActivity;
import com.newtube.mobile.ui.common.Motion;

import java.util.ArrayList;
import java.util.List;

/**
 * MEETUBE(profiles): "Who's watching?". Picks, adds and edits the profiles. While the profile in use waits for its
 * PIN this screen is the way to someone else's, so it opens nothing of that profile itself.
 */
public class ProfilePickerActivity extends MobileActivity {
    private static final int MAX_PROFILES = 8;
    private static final int TILE_DP = 150;
    private static final int AVATAR_DP = 104;
    private static final String STATE_EDITING = "editing";
    private static final String EXTRA_SETTINGS = "settings";

    private boolean mEditing;
    private boolean mSwitching;
    /** The Kids PIN was typed for this visit: once is enough until the screen is left. */
    private boolean mGuarded;

    public static void open(@NonNull Activity activity) {
        ProfileLock.setPicking(true);
        activity.startActivity(new Intent(activity, ProfilePickerActivity.class));
    }

    /** The Kids PIN was typed on the way into Settings. */
    public static void openFromSettings(@NonNull Activity activity) {
        ProfileLock.setPicking(true);
        activity.startActivity(new Intent(activity, ProfilePickerActivity.class).putExtra(EXTRA_SETTINGS, true));
    }

    private void guard(Runnable then) {
        if (mGuarded) {
            then.run();
        } else {
            Profiles.guard(this, () -> {
                mGuarded = true;
                then.run();
            });
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        mGuarded = false;
    }

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_mobile_profiles);
        underBars(findViewById(R.id.profiles_bar), PAD, KEEP);
        underBars(findViewById(R.id.profiles_scroll), KEEP, PAD);
        registerBackHandler(this::back);
        mEditing = state != null && state.getBoolean(STATE_EDITING);
        if (state == null) {
            mGuarded = getIntent().getBooleanExtra(EXTRA_SETTINGS, false);
            Motion.frostIn(findViewById(R.id.profiles_grid));
        }
        findViewById(R.id.profiles_back).setOnClickListener(v -> back());
        findViewById(R.id.profiles_edit).setOnClickListener(v -> {
            if (mEditing) {
                mEditing = false;
                render();
            } else {
                guard(() -> {
                    mEditing = true;
                    render();
                });
            }
        });
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean(STATE_EDITING, mEditing);
    }

    @Override
    protected void onResume() {
        super.onResume();
        ProfileLock.setPicking(false);
        if (Profiles.needsUnlock(this)) {
            mEditing = false; // away for long meanwhile
        }
        ((HomeEffect) findViewById(R.id.profiles_effect)).setHome(!HomeEffect.homeOnly(this));
        render(); // an account may have signed in or out
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration config) {
        super.onConfigurationChanged(config);
        render();
    }

    @Override
    protected boolean drawsUnderStatusBar() {
        return true;
    }

    @Override
    protected boolean shouldInsetContentForNavigationBar() {
        return false;
    }

    @Override
    protected boolean isBackStackScreen() {
        return false; // over whatever was open, and gone after the choice
    }

    private void back() {
        if (mSwitching) {
            return;
        }
        if (mEditing) {
            mEditing = false;
            render();
        } else if (Profiles.needsUnlock(this)) {
            moveTaskToBack(true);
        } else {
            finish();
        }
    }

    private void render() {
        if (mSwitching) {
            return;
        }
        List<Profiles.Profile> all = Profiles.all(this);
        boolean used = all.size() > 1;
        boolean locked = Profiles.needsUnlock(this);
        TextView edit = findViewById(R.id.profiles_edit);
        edit.setText(mEditing ? R.string.profiles_done : R.string.profiles_edit);
        edit.setVisibility(locked ? View.GONE : View.VISIBLE);
        ((TextView) findViewById(R.id.profiles_title)).setText(mEditing ? R.string.profiles_edit_title : R.string.profiles_who);
        boolean settings = used && !mEditing && !locked && getIntent().getBooleanExtra(EXTRA_SETTINGS, false);
        TextView intro = findViewById(R.id.profiles_intro);
        intro.setText(used ? getString(R.string.profiles_hold_hint, getString(R.string.mobile_nav_you))
                : getString(R.string.profiles_intro));
        intro.setVisibility(!used || settings ? View.VISIBLE : View.GONE);

        LinearLayout grid = findViewById(R.id.profiles_grid);
        grid.removeAllViews();
        List<View> tiles = new ArrayList<>();
        String inUse = Profiles.active(this).id;
        for (Profiles.Profile profile : all) {
            tiles.add(tile(grid, profile, profile.id.equals(inUse)));
        }
        if (!mEditing && !locked && all.size() < MAX_PROFILES) {
            tiles.add(addTile(grid));
        }
        int room = getResources().getConfiguration().screenWidthDp - 22; // the grid's own padding
        int columns = Math.max(2, Math.min(5, room / TILE_DP));
        int width = Math.min(dp(TILE_DP), dp(room) / columns);
        LinearLayout row = null;
        for (int i = 0; i < tiles.size(); i++) {
            if (i % columns == 0) {
                row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_HORIZONTAL);
                row.setClipChildren(false);
                grid.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            // As tall as the tallest of its row: a long name takes two lines.
            row.addView(tiles.get(i), new LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        FrameLayout ask = findViewById(R.id.profiles_ask);
        ask.removeAllViews();
        // From Settings it is there at once; a Kids profile left meanwhile asks for its PIN first, behind Edit.
        boolean asks = used && (mEditing || settings && (mGuarded || !Profiles.isKids()));
        ask.setVisibility(asks ? View.VISIBLE : View.GONE);
        if (asks) {
            ProfileEditor.addSwitch(ask, getString(R.string.profiles_ask_at_start),
                    getString(R.string.profiles_ask_at_start_summary), Profiles.asksAtStart(this),
                    on -> Profiles.setAsksAtStart(this, on));
        }
    }

    private View tile(ViewGroup parent, Profiles.Profile profile, boolean inUse) {
        View tile = LayoutInflater.from(this).inflate(R.layout.item_mobile_profile, parent, false);
        ProfileAvatar.show(this, tile.findViewById(R.id.profile_avatar), profile, dp(AVATAR_DP));
        String name = ProfileAvatar.name(this, profile);
        ((TextView) tile.findViewById(R.id.profile_name)).setText(name);
        int accent = Accent.index(this);
        if (inUse) {
            View ring = tile.findViewById(R.id.profile_ring);
            ((GradientDrawable) ring.getBackground().mutate()).setColors(new int[]{Accent.START[accent], Accent.END[accent]});
            ring.setVisibility(View.VISIBLE);
        }
        boolean pin = ProfilePin.isSet(this, profile.id);
        if (mEditing || pin) {
            ImageView badge = tile.findViewById(R.id.profile_badge);
            badge.setImageResource(mEditing ? R.drawable.ic_menu_edit : R.drawable.ic_bar_lock);
            badge.setVisibility(View.VISIBLE);
        }
        tile.setContentDescription(mEditing ? getString(R.string.profile_edit_named, name)
                : name + (pin ? ", " + getString(R.string.profile_pin) : ""));
        if (inUse) {
            ViewCompat.setStateDescription(tile, getString(R.string.profile_in_use));
        }
        tile.setOnClickListener(v -> {
            if (mEditing) {
                ProfileEditor.edit(this, profile, this::render);
            } else {
                pick(profile);
            }
        });
        return tile;
    }

    private View addTile(ViewGroup parent) {
        View tile = LayoutInflater.from(this).inflate(R.layout.item_mobile_profile, parent, false);
        ImageView plus = tile.findViewById(R.id.profile_avatar);
        plus.setBackgroundResource(R.drawable.bg_glass_circle);
        plus.setPadding(dp(36), dp(36), dp(36), dp(36));
        plus.setImageResource(R.drawable.ic_mobile_add);
        ((TextView) tile.findViewById(R.id.profile_name)).setText(R.string.profiles_add);
        tile.setOnClickListener(v -> guard(() -> ProfileEditor.add(this, this::render)));
        return tile;
    }

    private void pick(Profiles.Profile profile) {
        if (!profile.id.equals(Profiles.active(this).id)) {
            if (Profiles.isLocked(this, profile)) {
                ProfilePin.ask(this, profile.id, () -> switchTo(profile), null);
            } else {
                guard(() -> switchTo(profile));
            }
        } else if (Profiles.needsUnlock(this)) {
            ProfilePin.ask(this, profile.id, () -> {
                ProfileLock.unlock();
                finish();
            }, null);
        } else {
            finish();
        }
    }

    private void switchTo(Profiles.Profile profile) {
        if (mSwitching) {
            return;
        }
        mSwitching = true;
        ProfileAvatar.show(this, findViewById(R.id.profiles_switching_avatar), profile, dp(96));
        ((TextView) findViewById(R.id.profiles_switching_text)).setText(
                getString(R.string.profiles_switching, ProfileAvatar.name(this, profile)));
        findViewById(R.id.profiles_page).setVisibility(View.INVISIBLE);
        View over = findViewById(R.id.profiles_switching);
        over.setVisibility(View.VISIBLE);
        over.postDelayed(() -> Profiles.switchTo(this, profile), 100); // drawn first: the switch works on this thread
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
