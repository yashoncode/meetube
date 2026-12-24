package com.newtube.mobile.ui.party;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.FocusRing;
import com.newtube.mobile.ui.common.Haptics;

import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/** MEETUBE(party): start one, join one by its code, or the one that is on. */
public final class PartySheet {
    private PartySheet() {
    }

    public static void show(Context context) {
        show(context, null);
    }

    /** @param invite the code of a party link just opened, to join with a tap */
    static void show(Context context, @Nullable String invite) {
        BottomSheetDialog sheet = Haptics.watch(new BottomSheetDialog(context));
        View root = LayoutInflater.from(sheet.getContext()).inflate(R.layout.sheet_mobile_party, null);
        EditText input = root.findViewById(R.id.party_input);
        View start = root.findViewById(R.id.party_start), join = root.findViewById(R.id.party_join);
        TextView error = root.findViewById(R.id.party_error);
        boolean[] invited = {invite != null}; // even in a party already: this one is another
        if (invite != null) input.setText(invite);
        EditText name = root.findViewById(R.id.party_name);
        name.setText(Party.name(context));

        Meedot meedot = root.findViewById(R.id.party_meedot);
        boolean[] joining = {false};
        IntConsumer fill = message -> {
            Party party = Party.current();
            if (message != 0) error.setText(message);
            error.setVisibility(message != 0 ? View.VISIBLE : View.GONE);
            if (joining[0] && party != null && party.mOpened != null) { // the host's video comes up: out of its way
                sheet.dismiss();
                return;
            }
            boolean in = party != null && !invited[0];
            boolean ready = in && party.mConnected && (party.isHost() || party.mHostHere);
            meedot.setMood(ready ? Meedot.DANCE : Meedot.IDLE);
            if (message != 0) meedot.setMood(Meedot.SAD);
            meedot.setPeople(ready ? party.mPeople : 0);
            text(root, R.id.party_says, message != 0 ? R.string.party_says_oops
                    : ready ? party.mPeople > 1 ? R.string.party_says_together : R.string.party_says_alone
                    : in ? R.string.party_says_connecting : invited[0] ? R.string.party_says_invited : R.string.party_says_hi);
            root.findViewById(R.id.party_out).setVisibility(in ? View.GONE : View.VISIBLE);
            root.findViewById(R.id.party_in).setVisibility(in ? View.VISIBLE : View.GONE);
            start.setVisibility(invited[0] ? View.GONE : View.VISIBLE);
            start.setEnabled(true);
            text(root, R.id.party_text, in ? party.isHost() ? R.string.party_host_text : R.string.party_guest_text
                    : invited[0] ? R.string.party_invited : R.string.party_about);
            if (!in) return;
            code(root.findViewById(R.id.party_code), party.mCode);
            TextView people = root.findViewById(R.id.party_people);
            if (!party.mConnected) people.setText(R.string.party_connecting);
            else if (!party.isHost() && !party.mHostHere) people.setText(R.string.party_host_away);
            else people.setText(context.getResources().getQuantityString(R.plurals.party_people, party.mPeople, party.mPeople));
            names(root.findViewById(R.id.party_names), party);
            text(root, R.id.party_leave, party.isHost() ? R.string.party_end : R.string.party_leave);
        };

        IntConsumer oops = message -> {
            error.setText(message);
            error.setVisibility(View.VISIBLE);
            meedot.setMood(message == R.string.party_need_name ? Meedot.IDLE : Meedot.SAD);
            text(root, R.id.party_says, message == R.string.party_need_name ? R.string.party_says_name : R.string.party_says_oops);
        };
        BooleanSupplier named = () -> {
            String own = name.getText().toString().trim();
            if (own.isEmpty()) {
                oops.accept(R.string.party_need_name);
                name.requestFocus();
                return false;
            }
            Party.setName(context, own);
            return true;
        };
        start.setOnClickListener(v -> {
            if (!named.getAsBoolean()) return;
            v.setEnabled(false); // back once there is an answer
            Party.start(context);
        });
        join.setOnClickListener(v -> {
            if (!named.getAsBoolean()) return;
            String code = PartySync.code(input.getText().toString());
            if (code == null) {
                oops.accept(R.string.party_bad_code);
                return;
            }
            invited[0] = false;
            joining[0] = true;
            Party.join(context, code);
        });
        input.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_GO) return false;
            join.performClick();
            return true;
        });
        root.findViewById(R.id.party_share).setOnClickListener(v -> {
            Party party = Party.current();
            if (party == null) return;
            context.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, context.getString(R.string.party_share_text, Party.link(party.mCode))), null));
        });
        root.findViewById(R.id.party_leave).setOnClickListener(v -> {
            Party party = Party.current();
            if (party != null) party.leave(0);
            sheet.dismiss();
        });

        fill.accept(0);
        Party.sSheet = fill;
        sheet.setOnDismissListener(d -> {
            if (Party.sSheet == fill) Party.sSheet = null;
        });
        sheet.setContentView(root);
        if (sheet.getWindow() != null) sheet.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        sheet.getBehavior().setSkipCollapsed(true);
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        FocusRing.install(sheet.getWindow());
        sheet.show();
    }

    /** A glass tile for each letter. */
    private static void code(LinearLayout row, String code) {
        if (code.contentEquals(String.valueOf(row.getContentDescription()))) return;
        row.setContentDescription(code);
        row.removeAllViews();
        float dp = row.getResources().getDisplayMetrics().density;
        for (int i = 0; i < code.length(); i++) {
            TextView tile = new TextView(row.getContext());
            tile.setText(code.substring(i, i + 1));
            tile.setTextColor(ContextCompat.getColor(row.getContext(), R.color.mobile_color_on_surface));
            tile.setTextSize(24);
            tile.setTypeface(null, Typeface.BOLD);
            tile.setGravity(Gravity.CENTER);
            tile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); // the row says the code
            tile.setBackground(glass(row.getContext(), 14 * dp));
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(Math.round(46 * dp), Math.round(54 * dp));
            at.setMargins(Math.round(3 * dp), 0, Math.round(3 * dp), 0);
            row.addView(tile, at);
        }
        row.setOnClickListener(v -> {
            Context context = v.getContext();
            ((ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText(null, code));
            if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, R.string.mobile_signin_code_copied, Toast.LENGTH_SHORT).show(); // 13+ shows its own
        });
    }

    /** A glass pill for everyone here, the host's marked. */
    private static void names(ViewGroup pills, Party party) {
        pills.setVisibility(party.mConnected && !party.mNames.isEmpty() ? View.VISIBLE : View.GONE);
        if (party.mNames.equals(pills.getTag())) return;
        pills.setTag(party.mNames);
        pills.removeAllViews();
        Context context = pills.getContext();
        float dp = context.getResources().getDisplayMetrics().density;
        for (int i = 0; i < party.mNames.size(); i++) {
            String name = party.mNames.get(i).isEmpty() ? context.getString(R.string.party_guest) : party.mNames.get(i);
            TextView pill = new TextView(context);
            pill.setText(i == 0 && party.mHostHere ? context.getString(R.string.party_host_name, name) : name);
            pill.setTextColor(ContextCompat.getColor(context, R.color.mobile_color_on_surface));
            pill.setTextSize(13);
            pill.setSingleLine();
            pill.setPadding(Math.round(12 * dp), Math.round(6 * dp), Math.round(12 * dp), Math.round(6 * dp));
            pill.setBackground(glass(context, 99 * dp));
            pills.addView(pill, new ViewGroup.MarginLayoutParams(-2, -2));
        }
    }

    private static GradientDrawable glass(Context context, float round) {
        GradientDrawable back = new GradientDrawable();
        back.setColor(ContextCompat.getColor(context, R.color.meetube_glass_fill));
        back.setStroke(Math.max(1, Math.round(context.getResources().getDisplayMetrics().density / 2)),
                ContextCompat.getColor(context, R.color.meetube_glass_stroke));
        back.setCornerRadius(round);
        return back;
    }

    private static void text(View root, int id, int text) {
        ((TextView) root.findViewById(id)).setText(text);
    }
}
