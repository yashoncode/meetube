package com.newtube.mobile.ui.profiles;

import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.liskovsoft.mediaserviceinterfaces.oauth.Account;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ProfilePin;
import com.newtube.mobile.Profiles;
import com.newtube.mobile.ui.browse.AccountsSheet;
import com.newtube.mobile.ui.common.GlassSwitch;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.common.MobileSnackbar;
import com.newtube.mobile.ui.signin.OneAccount;

import java.util.List;
import java.util.function.Consumer;

/**
 * MEETUBE(profiles): the sheet behind "Add profile" and the pencil. What is typed or picked is kept by the button at
 * the foot; the PIN has a keypad of its own and is kept there.
 */
final class ProfileEditor {
    private final Activity mActivity;
    /** Null while adding. */
    @Nullable private final Profiles.Profile mProfile;
    private int mType;
    private final Runnable mChanged;
    private final BottomSheetDialog mSheet;
    private final boolean mInUse;
    /** The PIN was typed on the way in: it isn't asked for again. */
    private boolean mPinTyped;

    private String mName;
    private int mColor;
    @Nullable private String mAccount;
    private boolean mApprovedOnly;
    private boolean mWantsPin;

    private ImageView mAvatar;
    private LinearLayout mRows;
    /** Adding: the kinds to pick from, which show the colour too, and what the picked one is. */
    private LinearLayout mKinds;
    private TextView mAbout;

    // ---------------------------------------------------------------- ways in

    static void add(Activity activity, Runnable changed) {
        new ProfileEditor(activity, null, Profiles.NORMAL, changed).show();
    }

    /** The PIN of someone else's profile is asked for first. */
    static void edit(Activity activity, Profiles.Profile profile, Runnable changed) {
        ProfileEditor editor = new ProfileEditor(activity, profile, profile.type, changed);
        if (Profiles.isLocked(activity, profile) && !editor.mInUse) {
            ProfilePin.ask(activity, profile.id, () -> {
                editor.mPinTyped = true;
                editor.show();
            }, null);
        } else {
            editor.show();
        }
    }

    private ProfileEditor(Activity activity, @Nullable Profiles.Profile profile, int type, Runnable changed) {
        mActivity = activity;
        mProfile = profile;
        mType = type;
        mChanged = changed;
        mSheet = Haptics.watch(new BottomSheetDialog(activity));
        mInUse = profile != null && profile.id.equals(Profiles.active(activity).id);
        if (profile != null) {
            mName = profile.name;
            mColor = profile.color;
            mAccount = profile.account;
            mApprovedOnly = profile.approvedOnly;
        } else {
            List<Profiles.Profile> all = Profiles.all(activity);
            mName = defaultName(type);
            mColor = all.size() % ProfileAvatar.COLORS.length;
            mWantsPin = type == Profiles.KIDS;
            Account account = ProfileAvatar.account(activity, all.get(0));
            mAccount = account != null ? Profiles.accountKey(account) : null; // the main profile's, until another is picked
        }
    }

    private String defaultName(int type) {
        return type == Profiles.NORMAL
                ? mActivity.getString(R.string.profile_default_name, String.valueOf(Profiles.all(mActivity).size() + 1))
                : mActivity.getString(kind(type));
    }

    // ---------------------------------------------------------------- the sheet

    private void show() {
        View content = LayoutInflater.from(mActivity).inflate(R.layout.sheet_mobile_profile, null);
        mAvatar = content.findViewById(R.id.profile_edit_avatar);
        mRows = content.findViewById(R.id.profile_edit_rows);
        mKinds = content.findViewById(R.id.profile_edit_kinds);
        mAbout = content.findViewById(R.id.profile_edit_about);
        EditText name = content.findViewById(R.id.profile_edit_name);
        MaterialButton save = content.findViewById(R.id.profile_edit_save);
        boolean main = mProfile != null && mProfile.isMain();

        if (mProfile == null) {
            content.findViewById(R.id.profile_edit_title).setVisibility(View.VISIBLE);
            mAvatar.setVisibility(View.GONE);
            mKinds.setVisibility(View.VISIBLE);
            mAbout.setVisibility(View.VISIBLE);
            kinds(name);
        }
        name.setText(mName);
        name.setSelection(name.length());
        name.setHint(main ? ProfileAvatar.name(mActivity, unnamed()) : mActivity.getString(R.string.profile_name));
        name.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                mName = s.toString().trim();
                save.setEnabled(main || !mName.isEmpty()); // the main one goes by its account's name again
                save.setAlpha(save.isEnabled() ? 1f : 0.38f);
            }
        });

        avatar();
        LinearLayout colors = content.findViewById(R.id.profile_edit_colors);
        if (main && hasPhoto()) {
            colors.setVisibility(View.GONE);
        } else {
            colors(colors, name);
        }
        rows();

        save.setText(mProfile == null ? R.string.profile_add_button : R.string.profile_save);
        save.setOnClickListener(v -> {
            if (mProfile == null) {
                create();
            } else {
                keep();
            }
        });
        if (mSheet.getWindow() != null) {
            mSheet.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        show(mSheet, content);
    }

    /** The main profile without the name it was given, for what it is called then. */
    private Profiles.Profile unnamed() {
        Profiles.Profile main = Profiles.all(mActivity).get(0);
        main.name = "";
        return main;
    }

    private boolean hasPhoto() {
        Account account = ProfileAvatar.account(mActivity, mProfile);
        return account != null && account.getAvatarImageUrl() != null && !account.getAvatarImageUrl().isEmpty();
    }

    private void avatar() {
        if (mProfile != null && mProfile.isMain() && hasPhoto()) {
            if (mAvatar.getDrawable() == null) {
                ProfileAvatar.show(mActivity, mAvatar, mProfile, px(mActivity, 80));
            }
        } else {
            mAvatar.setImageBitmap(ProfileAvatar.bitmap(mActivity, mType, mColor, px(mActivity, 80)));
        }
    }

    /** Four faces side by side: a tap changes the kind, and the name that goes with it unless one was typed. */
    private void kinds(EditText name) {
        mKinds.removeAllViews();
        boolean incognito = false;
        for (Profiles.Profile profile : Profiles.all(mActivity)) {
            incognito |= profile.type == Profiles.INCOGNITO;
        }
        for (int type : new int[]{Profiles.NORMAL, Profiles.KIDS, Profiles.STUDENT, Profiles.INCOGNITO}) {
            if (type == Profiles.INCOGNITO && incognito) {
                continue; // one is enough: it starts empty each time
            }
            View cell = LayoutInflater.from(mActivity).inflate(R.layout.item_mobile_profile_kind, mKinds, false);
            ((ImageView) cell.findViewById(R.id.profile_kind_avatar)).setImageBitmap(
                    ProfileAvatar.bitmap(mActivity, type, mColor, px(mActivity, 56)));
            ((TextView) cell.findViewById(R.id.profile_kind_name)).setText(kind(type));
            cell.setSelected(type == mType);
            cell.setAlpha(type == mType ? 1f : 0.6f);
            cell.setOnClickListener(v -> {
                if (type == mType) {
                    return;
                }
                boolean typed = !mName.isEmpty() && !mName.equals(defaultName(mType));
                mType = type;
                mWantsPin = type == Profiles.KIDS;
                if (!typed) {
                    name.setText(defaultName(type));
                    name.setSelection(name.length());
                }
                kinds(name);
                rows();
            });
            mKinds.addView(cell);
        }
        mAbout.setText(kindSummary(mType));
    }

    private void colors(LinearLayout parent, EditText name) {
        parent.removeAllViews();
        for (int i = 0; i < ProfileAvatar.COLORS.length; i++) {
            int index = i;
            GradientDrawable circle = new GradientDrawable(GradientDrawable.Orientation.TL_BR, ProfileAvatar.colors(i));
            circle.setShape(GradientDrawable.OVAL);
            if (i == mColor) {
                circle.setStroke(px(mActivity, 3), MaterialColors.getColor(parent, com.google.android.material.R.attr.colorOnSurface));
            }
            View dot = new View(mActivity);
            dot.setBackground(circle);
            FrameLayout cell = new FrameLayout(mActivity);
            cell.addView(dot, new FrameLayout.LayoutParams(px(mActivity, 32), px(mActivity, 32), Gravity.CENTER));
            cell.setContentDescription(mActivity.getString(R.string.profile_color, String.valueOf(i + 1)));
            cell.setSelected(i == mColor);
            cell.setOnClickListener(v -> {
                mColor = index;
                colors(parent, name);
                if (mProfile == null) {
                    kinds(name);
                } else {
                    avatar();
                }
            });
            parent.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
    }

    private void rows() {
        mRows.removeAllViews();
        boolean main = mProfile != null && mProfile.isMain();
        if (mType == Profiles.INCOGNITO) {
            if (mProfile != null) {
                addNote(mRows, mActivity.getString(kindSummary(mType)));
            } else {
                pinRow(); // only its room: the kinds above stay where they are under the finger
                mRows.getChildAt(0).setVisibility(View.INVISIBLE);
            }
        } else {
            if (mProfile != null && !main) { // a new one takes the main profile's account: changed later, if ever
                accountRow();
            }
            if (mProfile != null && mType == Profiles.KIDS) {
                addSwitch(mRows, mActivity.getString(R.string.profile_approved_only),
                        mActivity.getString(R.string.profile_approved_only_summary), mApprovedOnly, on -> mApprovedOnly = on);
            }
            pinRow();
        }
        if (mProfile != null && !main && !mInUse) {
            View delete = addRow(mRows, mActivity.getString(R.string.profile_delete), null);
            ((TextView) delete.findViewById(R.id.settings_row_title)).setTextColor(
                    MaterialColors.getColor(delete, androidx.appcompat.R.attr.colorError));
            delete.setOnClickListener(v -> confirmDelete());
        }
    }

    // ---------------------------------------------------------------- account

    private void accountRow() {
        Account account = null;
        if (mInUse) {
            account = ProfileAvatar.account(mActivity, mProfile);
        } else {
            for (Account each : OneAccount.accounts()) {
                if (Profiles.accountKey(each).equals(mAccount)) {
                    account = each;
                }
            }
        }
        View row = addRow(mRows, mActivity.getString(R.string.profile_account), account != null
                ? ProfileAvatar.accountName(account) : mActivity.getString(R.string.profile_account_none));
        row.setOnClickListener(v -> {
            if (mInUse) {
                AccountsSheet.open(mActivity, this::refreshRows); // signs in and out right away, as ever
            } else {
                pickAccount();
            }
        });
    }

    private void refreshRows() {
        if (mSheet.isShowing()) {
            rows();
        }
        mChanged.run();
    }

    private void pickAccount() {
        BottomSheetDialog sheet = Haptics.watch(new BottomSheetDialog(mActivity));
        View content = listSheet(mActivity, mActivity.getString(R.string.profile_account));
        ViewGroup list = content.findViewById(R.id.speed_sheet_list);
        addAccount(sheet, list, null, mActivity.getString(R.string.profile_account_none),
                mActivity.getString(R.string.profile_account_none_summary));
        for (Account account : OneAccount.accounts()) {
            if (OneAccount.webFor(mActivity, account) != null) { // else it has to sign in again first
                String name = ProfileAvatar.accountName(account);
                String email = account.getEmail();
                addAccount(sheet, list, Profiles.accountKey(account), name, name.equals(email) ? null : email);
            }
        }
        addNote(list, mActivity.getString(R.string.profile_account_note));
        show(sheet, content);
    }

    private void addAccount(BottomSheetDialog sheet, ViewGroup list, @Nullable String key, String label,
            @Nullable String summary) {
        View row = LayoutInflater.from(mActivity).inflate(R.layout.item_mobile_settings_choice, list, false);
        ((RadioButton) row.findViewById(R.id.settings_choice_radio)).setChecked(
                key == null ? mAccount == null : key.equals(mAccount));
        ((TextView) row.findViewById(R.id.settings_choice_label)).setText(label);
        TextView description = row.findViewById(R.id.settings_choice_description);
        description.setText(summary);
        description.setVisibility(summary != null ? View.VISIBLE : View.GONE);
        row.setOnClickListener(v -> {
            mAccount = key;
            sheet.dismiss();
            rows();
        });
        list.addView(row);
    }

    // ---------------------------------------------------------------- PIN

    private void pinRow() {
        String when = mActivity.getString(mType == Profiles.KIDS ? R.string.profile_pin_kids_summary : R.string.profile_pin_summary);
        if (mProfile == null) {
            addSwitch(mRows, mActivity.getString(R.string.profile_pin), when, mWantsPin, on -> mWantsPin = on);
            return;
        }
        boolean set = ProfilePin.isSet(mActivity, mProfile.id);
        View row = addRow(mRows, mActivity.getString(set ? R.string.profile_pin_change_or_remove : R.string.profile_pin_set), when);
        row.setOnClickListener(v -> {
            if (!set) {
                newPin();
            } else if (mPinTyped) {
                changePin();
            } else {
                ProfilePin.ask(mActivity, mProfile.id, () -> {
                    mPinTyped = true;
                    changePin();
                }, null);
            }
        });
    }

    private void newPin() {
        ProfilePin.create(mActivity, mProfile.id, () -> {
            mPinTyped = true;
            refreshRows();
        });
    }

    private void changePin() {
        if (!ProfilePin.isSet(mActivity, mProfile.id)) {
            refreshRows(); // "Forgot PIN?" just dropped it
            return;
        }
        CharSequence[] choices = {mActivity.getString(R.string.profile_pin_change), mActivity.getString(R.string.profile_pin_remove)};
        Haptics.watch(new MaterialAlertDialogBuilder(mActivity, R.style.MobileAlertDialog)
                .setTitle(R.string.profile_pin)
                .setItems(choices, (dialog, which) -> {
                    if (which == 0) {
                        newPin();
                    } else {
                        ProfilePin.clear(mActivity, mProfile.id);
                        refreshRows();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show());
    }

    // ---------------------------------------------------------------- keeping

    private void create() {
        Profiles.Profile profile = Profiles.add(mActivity, mType, mName, mColor);
        profile.account = mType != Profiles.INCOGNITO ? mAccount : null;
        profile.approvedOnly = mApprovedOnly;
        Profiles.save(mActivity, profile);
        mSheet.dismiss();
        mChanged.run();
        if (mWantsPin && mType != Profiles.INCOGNITO) {
            ProfilePin.create(mActivity, profile.id, mChanged);
        }
    }

    private void keep() {
        for (Profiles.Profile profile : Profiles.all(mActivity)) {
            if (!profile.id.equals(mProfile.id)) {
                continue;
            }
            boolean restart = mInUse && profile.approvedOnly != mApprovedOnly;
            profile.name = mName;
            profile.color = mColor;
            profile.approvedOnly = mApprovedOnly;
            if (!mInUse) {
                profile.account = mAccount; // the one in use changed it in the accounts sheet
            }
            Profiles.save(mActivity, profile);
            if (restart) {
                Context app = mActivity.getApplicationContext();
                MobileSnackbar.show(app, app.getString(R.string.mobile_settings_restart_needed),
                        app.getString(R.string.mobile_settings_restart), () -> Utils.restartTheApp(app));
            }
        }
        mSheet.dismiss();
        mChanged.run();
    }

    private void confirmDelete() {
        Haptics.watch(new MaterialAlertDialogBuilder(mActivity, R.style.MobileAlertDialog)
                .setTitle(mActivity.getString(R.string.profile_delete_title, mProfile.name))
                .setMessage(R.string.profile_delete_text)
                .setPositiveButton(R.string.profile_delete, (DialogInterface dialog, int which) -> {
                    Profiles.remove(mActivity, mProfile);
                    mSheet.dismiss();
                    mChanged.run();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show());
    }

    // ---------------------------------------------------------------- views

    private static int kind(int type) {
        switch (type) {
            case Profiles.KIDS:
                return R.string.profile_kind_kids;
            case Profiles.STUDENT:
                return R.string.profile_kind_student;
            case Profiles.INCOGNITO:
                return R.string.mobile_incognito;
            default:
                return R.string.profile_kind_normal;
        }
    }

    private static int kindSummary(int type) {
        switch (type) {
            case Profiles.KIDS:
                return R.string.profile_kind_kids_summary;
            case Profiles.STUDENT:
                return R.string.profile_kind_student_summary;
            case Profiles.INCOGNITO:
                return R.string.profile_kind_incognito_summary;
            default:
                return R.string.profile_kind_normal_summary;
        }
    }

    /** The titled, scrolling sheet of the settings' choices. */
    private static View listSheet(Activity activity, String title) {
        View content = LayoutInflater.from(activity).inflate(R.layout.sheet_mobile_speed, null);
        ((TextView) content.findViewById(R.id.speed_sheet_title)).setText(title);
        content.findViewById(R.id.speed_sheet_more).setVisibility(View.GONE);
        return content;
    }

    private static void show(BottomSheetDialog sheet, View content) {
        sheet.setContentView(content);
        sheet.getBehavior().setSkipCollapsed(true);
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        sheet.show();
    }

    private static View addRow(ViewGroup parent, String title, @Nullable String summary) {
        View row = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_mobile_settings_row, parent, false);
        ((TextView) row.findViewById(R.id.settings_row_title)).setText(title);
        TextView text = row.findViewById(R.id.settings_row_summary);
        text.setText(summary);
        text.setVisibility(summary != null ? View.VISIBLE : View.GONE);
        parent.addView(row);
        return row;
    }

    static void addSwitch(@NonNull ViewGroup parent, String title, String summary, boolean on, Consumer<Boolean> toggle) {
        LinearLayout row = (LinearLayout) addRow(parent, title, summary);
        GlassSwitch knob = GlassSwitch.addToRow(row, on, row.getPaddingEnd());
        row.setOnClickListener(v -> {
            knob.setChecked(!knob.isChecked());
            toggle.accept(knob.isChecked());
        });
    }

    private static void addNote(ViewGroup parent, String text) {
        TextView note = (TextView) LayoutInflater.from(parent.getContext()).inflate(R.layout.item_mobile_profile_note, parent, false);
        note.setText(text);
        parent.addView(note);
    }

    private static int px(Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }
}
