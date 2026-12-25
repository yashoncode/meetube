package com.newtube.mobile.ui.party;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.BatterySaver;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.common.MobileSheets;
import com.newtube.mobile.ui.common.MobileSnackbar;
import com.newtube.mobile.ui.playback.LiveChatSheet;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * MEETUBE(party): what the friends in a party write to each other. Under the video as the live chat is
 * (LiveChatSheet.place), a tall sheet over a song or any other page. The lines are {@link Party}'s.
 */
public final class PartyChat {
    /** The relay's REACTIONS: it takes no others. */
    private static final String[] REACTIONS = {"❤️", "😂", "🔥", "👍", "😮", "😢"};
    private static final int MAX_LETTERS = 300;
    private static final long BUBBLE_MS = 5_000;
    /** Behind a white letter, in both themes. */
    private static final int[] FACES = {0xFFD6336C, 0xFF7048E8, 0xFF1C7ED6, 0xFF0C8599, 0xFF2B8A3E, 0xFFC2410C, 0xFF9C36B5, 0xFF5C677D};
    @Nullable private static WeakReference<View> sBubble;

    /** One message. */
    static final class Line {
        int id, by;
        String name, text;
        /** Emoji to the numbers of who gave it. */
        Map<String, List<Integer>> reactions;
    }

    private PartyChat() {
    }

    /** The party's button: its chat while one is on that has it, else the party's page. */
    public static void open(Context context) {
        Party party = Party.current();
        if (party != null && party.mChat != null && context instanceof Activity) show((Activity) context);
        else PartySheet.show(context);
    }

    static void show(Activity activity) {
        Party party = Party.current();
        if (party == null || party.mChat == null || Party.sChat != null) return;
        hideBubble();
        BottomSheetDialog sheet = Haptics.watch(new BottomSheetDialog(activity));
        View root = LayoutInflater.from(sheet.getContext()).inflate(R.layout.sheet_mobile_party_chat, null);
        RecyclerView list = root.findViewById(R.id.party_chat_list);
        View latest = root.findViewById(R.id.party_chat_latest);
        EditText input = root.findViewById(R.id.comment_composer_input);
        ImageButton send = root.findViewById(R.id.comment_composer_send);
        ViewGroup mentions = root.findViewById(R.id.party_chat_mentions);
        TextView people = root.findViewById(R.id.party_chat_people);
        root.findViewById(R.id.comment_composer_avatar).setVisibility(View.GONE);
        Lines lines = new Lines(activity, party);
        LinearLayoutManager layout = new LinearLayoutManager(activity);
        layout.setStackFromEnd(true);
        list.setLayoutManager(layout);
        list.setItemAnimator(null);
        list.setAdapter(lines);
        boolean[] follow = {true}; // the newest message, until the list is dragged away from it
        Runnable toEnd = () -> {
            follow[0] = true;
            latest.setVisibility(View.GONE);
            list.stopScroll();
            list.scrollToPosition(lines.getItemCount() - 1);
        };
        latest.setOnClickListener(v -> toEnd.run());
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView view, int state) {
                if (state == RecyclerView.SCROLL_STATE_SETTLING) return;
                follow[0] = state == RecyclerView.SCROLL_STATE_IDLE && !view.canScrollVertically(1);
                latest.setVisibility(view.canScrollVertically(1) ? View.VISIBLE : View.GONE);
            }
        });
        list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { // the keyboard came
            if (b - t != ob - ot && follow[0]) list.post(toEnd);
        });

        input.setMaxLines(3);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MAX_LETTERS)});
        send.setContentDescription(activity.getString(R.string.mobile_chat_send));
        Runnable typed = () -> {
            boolean ready = party.mConnected && !input.getText().toString().trim().isEmpty();
            send.setEnabled(ready);
            send.setAlpha(ready ? 1f : 0.5f);
            suggest(mentions, input, party);
        };
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { typed.run(); }
        });
        send.setOnClickListener(v -> {
            if (!party.say(input.getText().toString().trim())) {
                Toast.makeText(activity, R.string.party_chat_slow, Toast.LENGTH_SHORT).show(); // a snackbar would lie under the chat
                return;
            }
            input.setText("");
            toEnd.run();
        });

        Runnable fill = () -> {
            if (Party.current() != party) {
                Party.sChat = null; // so that why it ended shows on the page
                sheet.dismiss();
                return;
            }
            lines.refresh();
            if (follow[0]) list.scrollToPosition(lines.getItemCount() - 1);
            input.setHint(party.mConnected ? R.string.party_chat_hint : R.string.party_connecting);
            people.setText(!party.mConnected ? activity.getString(R.string.party_connecting)
                    : activity.getResources().getQuantityString(R.plurals.party_people, party.mPeople, party.mPeople));
            faces(root.findViewById(R.id.party_chat_faces), party);
            typed.run();
        };
        root.findViewById(R.id.party_chat_close).setOnClickListener(v -> sheet.dismiss());
        root.findViewById(R.id.party_chat_party).setOnClickListener(v -> PartySheet.show(activity));
        root.findViewById(R.id.party_chat_share).setOnClickListener(v -> PartySheet.share(activity, party));

        sheet.setContentView(root);
        Window window = sheet.getWindow();
        if (window != null) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            WindowCompat.setDecorFitsSystemWindows(window, false);
        }
        View page = activity.getWindow().getDecorView();
        LiveChatSheet.Host host = activity instanceof LiveChatSheet.Host ? (LiveChatSheet.Host) activity : null;
        boolean[] column = {false};
        ViewTreeObserver.OnGlobalLayoutListener place = () -> { // rotated, or another video of another shape
            View song = activity.findViewById(R.id.meetune_player_more);
            if (host != null && (song == null || !song.isShown())) {
                LiveChatSheet.place(sheet, activity, host, column);
                return;
            }
            if (host != null) host.setChatColumn(0);
            column[0] = false;
            LiveChatSheet.placeTall(sheet, page);
        };
        // Not the dialog's dismiss: an activity that goes away takes the window with it untold.
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull View v) {
            }

            @Override
            public void onViewDetachedFromWindow(@NonNull View v) {
                page.getViewTreeObserver().removeOnGlobalLayoutListener(place);
                if (host != null) host.setChatColumn(0);
                if (Party.sChat == fill) Party.sChat = null;
            }
        });
        Party.sChat = fill;
        party.chatSeen();
        fill.run();
        root.setFocusableInTouchMode(true); // the keyboard waits for a tap
        root.requestFocus();
        sheet.show();
        place.onGlobalLayout();
        page.getViewTreeObserver().addOnGlobalLayoutListener(place);
    }

    /** Who to mention, while an @ is being typed. */
    private static void suggest(ViewGroup chips, EditText input, Party party) {
        chips.removeAllViews();
        int at = PartySync.mentionStart(input.getText(), input.getSelectionStart());
        Context context = chips.getContext();
        String own = Party.name(context);
        float dp = context.getResources().getDisplayMetrics().density;
        if (at >= 0) {
            String begun = input.getText().subSequence(at + 1, input.getSelectionStart()).toString();
            for (String name : new LinkedHashSet<>(party.mNames)) {
                if (name.isEmpty() || name.equals(own) || !name.regionMatches(true, 0, begun, 0, begun.length())) continue;
                TextView chip = new TextView(context);
                chip.setText("@" + name);
                chip.setTextColor(ContextCompat.getColor(context, R.color.mobile_color_on_surface));
                chip.setTextSize(14);
                chip.setSingleLine();
                chip.setGravity(Gravity.CENTER);
                chip.setMinHeight(Math.round(40 * dp));
                chip.setPadding(Math.round(14 * dp), 0, Math.round(14 * dp), 0);
                chip.setBackground(PartySheet.glass(context, 99 * dp));
                chip.setOnClickListener(v -> input.getText().replace(at, input.getSelectionStart(), "@" + name + " "));
                LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(-2, -2);
                place.setMarginEnd(Math.round(8 * dp));
                chips.addView(chip, place);
            }
        }
        ((View) chips.getParent()).setVisibility(chips.getChildCount() > 0 ? View.VISIBLE : View.GONE);
    }

    private static void faces(ViewGroup row, Party party) {
        if (party.mNames.equals(row.getTag())) return;
        row.setTag(party.mNames);
        row.removeAllViews();
        float dp = row.getResources().getDisplayMetrics().density;
        int shown = Math.min(party.mNames.size(), 12); // the rest are in the number under them
        for (int i = 0; i < shown; i++) {
            TextView face = new TextView(row.getContext());
            face(face, party.mNames.get(i));
            LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(Math.round(30 * dp), Math.round(30 * dp));
            place.setMarginEnd(Math.round(4 * dp));
            row.addView(face, place);
        }
    }

    /** A round first letter: a name has the same colour on every phone. */
    private static void face(TextView view, String name) {
        String shown = name.isEmpty() ? view.getContext().getString(R.string.party_guest) : name;
        view.setText(new String(Character.toChars(shown.codePointAt(0))).toUpperCase());
        view.setTextColor(0xFFFFFFFF);
        view.setTextSize(13);
        view.setTypeface(null, Typeface.BOLD);
        view.setGravity(Gravity.CENTER);
        view.setIncludeFontPadding(false);
        view.setContentDescription(shown);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(FACES[Math.floorMod(shown.hashCode(), FACES.length)]);
        view.setBackground(circle);
    }

    private static CharSequence styled(Context context, Line line, boolean mine, List<String> names) {
        SpannableString text = new SpannableString(line.text);
        for (int[] range : PartySync.mentions(line.text, names)) {
            text.setSpan(new StyleSpan(Typeface.BOLD), range[0], range[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (!mine) text.setSpan(new ForegroundColorSpan(ContextCompat.getColor(context, R.color.meetube_accent)),
                    range[0], range[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return text;
    }

    /** Held: react, copy, and delete for who wrote it and the host. */
    private static void menu(Activity activity, Party party, Line line) {
        BottomSheetDialog sheet = Haptics.watch(new BottomSheetDialog(activity));
        View root = LayoutInflater.from(sheet.getContext()).inflate(R.layout.sheet_mobile_party_line, null);
        ViewGroup row = root.findViewById(R.id.party_line_reactions);
        for (String emoji : REACTIONS) {
            boolean given = given(line, emoji, party.mYou);
            TextView view = new TextView(activity);
            view.setText(emoji);
            view.setTextSize(26);
            view.setGravity(Gravity.CENTER);
            view.setTextColor(0xFF000000); // opaque: an emoji has its own colours
            view.setSelected(given);
            if (given) view.setBackground(PartySheet.glass(activity, 99 * activity.getResources().getDisplayMetrics().density));
            view.setContentDescription(activity.getString(R.string.party_chat_react, emoji));
            view.setOnClickListener(v -> {
                party.react(line, given ? "" : emoji);
                sheet.dismiss();
            });
            row.addView(view, new LinearLayout.LayoutParams(0, -1, 1));
        }
        root.findViewById(R.id.party_line_copy).setOnClickListener(v -> {
            ((ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText(null, line.text));
            sheet.dismiss();
        });
        View delete = root.findViewById(R.id.party_line_delete);
        delete.setVisibility(line.by == party.mYou || party.isHost() ? View.VISIBLE : View.GONE);
        delete.setOnClickListener(v -> {
            party.unsay(line);
            sheet.dismiss();
        });
        sheet.setContentView(root);
        sheet.getBehavior().setSkipCollapsed(true);
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        if (MobileSheets.isFullscreenPlayerShown()) MobileSheets.keepSystemBarsHidden(sheet.getWindow());
        sheet.show();
    }

    private static boolean given(Line line, String emoji, int you) {
        List<Integer> who = line.reactions.get(emoji);
        return who != null && who.contains(you);
    }

    // ------------------------------------------------------------------ a message while the chat is closed

    /** On the page in front, for a moment; a tap opens the chat. */
    static void bubble(Line line) {
        hideBubble();
        Activity activity = MobileSnackbar.front();
        if (activity == null || activity.isInPictureInPictureMode()) return;
        FrameLayout page = activity.findViewById(android.R.id.content);
        View bubble = LayoutInflater.from(activity).inflate(R.layout.party_chat_bubble, page, false);
        face(bubble.findViewById(R.id.party_chat_face), line.name);
        TextView text = bubble.findViewById(R.id.party_chat_text);
        text.setText(activity.getString(R.string.party_chat_line, name(activity, line), line.text.replace('\n', ' ')));
        text.setMaxWidth(Math.round(Math.min(page.getWidth(), page.getHeight()) * 0.65f));
        float dp = activity.getResources().getDisplayMetrics().density;
        GradientDrawable back = new GradientDrawable();
        back.setColor(ContextCompat.getColor(activity, R.color.meetube_glass_fill_solid));
        back.setCornerRadius(22 * dp);
        bubble.setBackground(back);
        FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(page);
        androidx.core.graphics.Insets bars = insets == null ? androidx.core.graphics.Insets.NONE
                : insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
        View video = activity instanceof LiveChatSheet.Host ? ((LiveChatSheet.Host) activity).getChatVideoArea() : null;
        int[] at = new int[2], from = new int[2];
        page.getLocationInWindow(from);
        int top = bars.top + Math.round(60 * dp); // under a page's top bar
        if (video != null && video.getHeight() < page.getHeight() * 2 / 3) { // on the video of a watch page
            video.getLocationInWindow(at);
            top = Math.max(at[1], bars.top) + Math.round(8 * dp);
        }
        place.topMargin = Math.max(0, top - from[1]);
        place.leftMargin = place.rightMargin = Math.max(0, Math.max(bars.left, bars.right) - from[0]) + Math.round(12 * dp);
        page.addView(bubble, place);
        bubble.setOnClickListener(v -> {
            hideBubble();
            open(activity);
        });
        sBubble = new WeakReference<>(bubble);
        if (BatterySaver.animationsEnabled(activity)) {
            bubble.setAlpha(0);
            bubble.setTranslationY(-12 * dp);
            bubble.animate().alpha(1).translationY(0).setDuration(200);
        }
        bubble.postDelayed(() -> {
            if (sBubble != null && sBubble.get() == bubble) hideBubble();
        }, BUBBLE_MS);
    }

    static void hideBubble() {
        View bubble = sBubble != null ? sBubble.get() : null;
        sBubble = null;
        if (bubble != null && bubble.getParent() instanceof ViewGroup) ((ViewGroup) bubble.getParent()).removeView(bubble);
    }

    private static String name(Context context, Line line) {
        return line.name.isEmpty() ? context.getString(R.string.party_guest) : line.name;
    }

    // ------------------------------------------------------------------ the list

    /** Who can read it first, then every line. */
    private static final class Lines extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final Activity mActivity;
        private final Party mParty;
        private List<Line> mLines = new ArrayList<>();
        /** Everyone here or heard from, for the mentions. */
        private List<String> mNames = new ArrayList<>();

        Lines(Activity activity, Party party) {
            mActivity = activity;
            mParty = party;
        }

        // ponytail: every row again on each change; there are 200 at most, and a dozen on screen
        void refresh() {
            mLines = new ArrayList<>(mParty.mChat);
            LinkedHashSet<String> names = new LinkedHashSet<>(mParty.mNames);
            for (Line line : mLines) names.add(line.name);
            mNames = new ArrayList<>(names);
            notifyDataSetChanged();
        }

        @Override
        public int getItemCount() {
            return mLines.size() + 1;
        }

        @Override
        public int getItemViewType(int position) {
            return position == 0 ? R.layout.item_party_chat_note : R.layout.item_party_chat;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new RecyclerView.ViewHolder(LayoutInflater.from(parent.getContext()).inflate(type, parent, false)) {
            };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (position == 0) return;
            View row = holder.itemView;
            Context context = row.getContext();
            float dp = context.getResources().getDisplayMetrics().density;
            Line line = mLines.get(position - 1);
            boolean mine = line.by == mParty.mYou;
            boolean goesOn = position > 1 && mLines.get(position - 2).by == line.by;
            row.setPadding(row.getPaddingLeft(), Math.round((goesOn ? 2 : 10) * dp), row.getPaddingRight(), 0);

            TextView face = row.findViewById(R.id.party_chat_face);
            face.setVisibility(mine ? View.GONE : goesOn ? View.INVISIBLE : View.VISIBLE);
            face(face, line.name);
            TextView name = row.findViewById(R.id.party_chat_name);
            name.setVisibility(mine || goesOn ? View.GONE : View.VISIBLE);
            name.setText(name(context, line));
            ((LinearLayout) row).setGravity(mine ? Gravity.END : Gravity.START);
            LinearLayout column = row.findViewById(R.id.party_chat_column);
            column.setGravity(mine ? Gravity.END : Gravity.START);

            TextView text = row.findViewById(R.id.party_chat_text);
            text.setText(styled(context, line, mine, mNames));
            GradientDrawable back = PartySheet.glass(context, 18 * dp);
            int accent = ContextCompat.getColor(context, R.color.meetube_accent);
            if (mine) back.setColor(ColorUtils.setAlphaComponent(accent, 0x40));
            else if (!PartySync.mentions(line.text, java.util.Collections.singletonList(Party.name(context))).isEmpty()) {
                back.setStroke(Math.round(1.5f * dp), accent); // it calls me
            }
            text.setBackground(back);
            text.setOnLongClickListener(v -> {
                menu(mActivity, mParty, line);
                return true;
            });

            ViewGroup reactions = row.findViewById(R.id.party_chat_reactions);
            reactions.removeAllViews();
            reactions.setVisibility(line.reactions.isEmpty() ? View.GONE : View.VISIBLE);
            for (Map.Entry<String, List<Integer>> given : line.reactions.entrySet()) {
                boolean own = given.getValue().contains(mParty.mYou);
                int many = given.getValue().size();
                TextView pill = new TextView(context);
                pill.setText(many > 1 ? given.getKey() + " " + many : given.getKey());
                pill.setTextSize(13);
                pill.setTextColor(ContextCompat.getColor(context, R.color.mobile_color_on_surface));
                pill.setPadding(Math.round(9 * dp), Math.round(3 * dp), Math.round(9 * dp), Math.round(3 * dp));
                GradientDrawable round = PartySheet.glass(context, 99 * dp);
                if (own) round.setStroke(Math.round(1.5f * dp), accent);
                pill.setBackground(round);
                pill.setSelected(own);
                pill.setOnClickListener(v -> mParty.react(line, own ? "" : given.getKey()));
                LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(-2, -2);
                place.setMarginEnd(Math.round(4 * dp));
                reactions.addView(pill, place);
            }
        }
    }
}
