package com.newtube.mobile.ui.meetune;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputFilter;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.AccentCard;
import com.newtube.mobile.ui.common.AppFont;
import com.newtube.mobile.ui.common.GlassSlider;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.common.MobileActivity;
import com.newtube.mobile.ui.common.MobileSnackbar;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/**
 * MEETUNE(lock screen music): the lock screen's settings ({@link MeeTuneLock}). A small live lock screen
 * stays on top (beside the rows on a wide screen) and wears every change at once; under it a strip of
 * topics, each with its own rows.
 */
public final class MeeTuneLockSettings extends MobileActivity {
    private static final String STATE_TOPIC = "topic";
    private static final int CLOCK = 0, WALLPAPER = 1, PLAYER = 2, LYRICS = 3, BUTTONS = 4, PASSCODE = 5, MORE = 6;
    private static final int[] TOPICS = {R.string.mobile_settings_info_clock, R.string.meetune_lock_set_wallpaper,
            R.string.meetune_cust_player, R.string.meetune_lyrics, R.string.meetune_lock_set_buttons,
            R.string.meetune_lock_set_passcode, R.string.meetune_more};
    private static final int[] COLORS = {0xFFFFFFFF, 0xFF000000, 0xFFFFE08A, 0xFFFFB59E, 0xFFFFA9CB, 0xFFC9B6FF,
            0xFF9CCBFF, 0xFFA6E8C9};
    private static final int[] COLOR_NAMES = {R.string.mobile_icon_background_white, R.string.mobile_icon_background_black,
            R.string.meetune_lock_set_colour_yellow, R.string.meetune_lock_set_colour_peach,
            R.string.meetune_lock_set_colour_pink, R.string.meetune_lock_set_colour_lilac,
            R.string.meetune_lock_set_colour_blue, R.string.meetune_lock_set_colour_mint};
    private static final int WALL_BLACK = 4, WALL_PHOTO = 5;
    private static final int CARD_NONE = 3;
    private static final int MESSAGE_MAX = 60;
    private static final int PHOTO_MAX_PX = 2400;
    /** The sample song: how long it is, where it stands, and a sung word's length. */
    private static final long SAMPLE_MS = 204_000, SAMPLE_AT_MS = 72_000, WORD_MS = 420, PAUSE_MS = 600;

    private final ActivityResultLauncher<PickVisualMediaRequest> mPickPhoto = registerForActivityResult(
            new ActivityResultContracts.PickVisualMedia(), this::savePhoto);

    private int mTopic;
    private MeeTuneLockFace mFace;
    private ScrollView mScroll;
    private LinearLayout mRows;
    /** Show or hide the rows that depend on another choice. */
    private final List<Runnable> mConditions = new ArrayList<>();
    private String mTitle;
    private String mArtist;
    @Nullable private Bitmap mCover;
    private long mWordsEnd;
    private long mStart;

    private final Runnable mApply = () -> mFace.applyPrefs();
    private final Runnable mTick = new Runnable() {
        @Override
        public void run() {
            long gone = SystemClock.elapsedRealtime() - mStart;
            long at = mTopic == LYRICS ? gone % mWordsEnd : SAMPLE_AT_MS + gone % (SAMPLE_MS - SAMPLE_AT_MS);
            mFace.update(at, SAMPLE_MS, true, false);
            mFace.postDelayed(this, 250);
        }
    };

    public static void open(Activity from) {
        from.startActivity(new Intent(from, MeeTuneLockSettings.class));
    }

    @Override
    protected boolean isBackStackScreen() {
        return false; // a page over whatever opened it: Back just shows that again
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mStart = SystemClock.elapsedRealtime();
        if (savedInstanceState != null) mTopic = savedInstanceState.getInt(STATE_TOPIC);
        mTitle = getString(R.string.meetune_lock_set_sample_title);
        mArtist = getString(R.string.meetune_lock_set_sample_artist);
        org.json.JSONObject saved = MeeTune.resumeState(this);
        String art = null;
        if (saved != null) {
            Video song = MeeTune.resumeVideo(saved);
            if (song.title != null && !song.title.isEmpty()) {
                mTitle = song.title;
                mArtist = song.author != null ? song.author : "";
            }
            art = MeeTune.art(song);
        }
        build();
        if (art != null) loadCover(art);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_TOPIC, mTopic);
    }

    @Override
    protected void onResume() {
        super.onResume();
        tick(true);
    }

    @Override
    protected void onPause() {
        tick(false);
        super.onPause();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (isFinishing() || isDestroyed()) return;
        tick(false);
        build(); // turned: the preview moves beside the rows, or back on top
        tick(true);
    }

    private void tick(boolean on) {
        mFace.removeCallbacks(mTick);
        if (on) mFace.post(mTick);
    }

    /** With no lifecycle of its own: the face keeps the picture for as long as it lives. */
    private void loadCover(String art) {
        Glide.with(getApplicationContext()).asBitmap().load(art)
                // Not every video has the large still.
                .error(Glide.with(getApplicationContext()).asBitmap().load(art.replace("maxresdefault", "hqdefault")))
                .into(new CustomTarget<Bitmap>(720, 720) {
            @Override
            public void onResourceReady(@NonNull Bitmap cover, @Nullable Transition<? super Bitmap> transition) {
                if (isFinishing() || isDestroyed()) return;
                mCover = cover;
                mFace.setSong(mTitle, mArtist, cover);
                if (mTopic == WALLPAPER) show(WALLPAPER); // its little pictures too
            }

            @Override
            public void onLoadCleared(@Nullable Drawable placeholder) {
            }
        });
    }

    // ------------------------------------------------------------------------------ the page

    private void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(com.newtube.mobile.ui.common.Look.page(this));
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        root.addView(titleBar(), new LinearLayout.LayoutParams(-1, getResources().getDimensionPixelSize(R.dimen.mobile_settings_bar_height)));

        mFace = new MeeTuneLockFace(this, null);
        mFace.setInsets(dp(36), dp(20));
        mFace.setSong(mTitle, mArtist, mCover);
        mFace.setWords(sampleWords(), false);
        mFace.applyPrefs();
        PhoneFrame phone = new PhoneFrame(this, mFace);
        FrameLayout preview = new FrameLayout(this);
        preview.addView(phone, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        String[] names = new String[TOPICS.length];
        for (int i = 0; i < names.length; i++) names[i] = getString(TOPICS[i]);
        side.addView(strip(names.length, mTopic, i -> chip(names[i]), this::show));
        mScroll = new ScrollView(this);
        mScroll.setVerticalScrollBarEnabled(false);
        mRows = new LinearLayout(this);
        mRows.setOrientation(LinearLayout.VERTICAL);
        mRows.setPadding(0, 0, 0, dp(24));
        mScroll.addView(mRows, new FrameLayout.LayoutParams(-1, -2));
        side.addView(mScroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        Configuration config = getResources().getConfiguration();
        if (config.orientation == Configuration.ORIENTATION_LANDSCAPE || config.screenWidthDp >= 600) {
            LinearLayout both = new LinearLayout(this);
            preview.setPadding(dp(16), dp(4), dp(16), dp(16));
            both.addView(preview, new LinearLayout.LayoutParams(0, -1, 0.4f));
            both.addView(side, new LinearLayout.LayoutParams(0, -1, 0.6f));
            root.addView(both, new LinearLayout.LayoutParams(-1, 0, 1f));
        } else {
            root.addView(preview, new LinearLayout.LayoutParams(-1, dp(config.screenHeightDp * 0.38f)));
            root.addView(side, new LinearLayout.LayoutParams(-1, 0, 1f));
        }
        setContentView(root);
        ViewCompat.requestApplyInsets(root);
        rows();
        mFace.showLyrics(mTopic == LYRICS, false);
    }

    private View titleBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton back = new ImageButton(this);
        back.setImageResource(R.drawable.ic_mobile_back_arrow);
        back.setBackground(new android.graphics.drawable.InsetDrawable(
                ContextCompat.getDrawable(this, R.drawable.bg_glass_circle), dp(4))); // a 40dp bead, a 48dp target
        back.setPadding(dp(12), dp(12), dp(12), dp(12));
        back.setScaleType(ImageView.ScaleType.FIT_CENTER);
        back.setContentDescription(getString(R.string.mobile_dialog_back));
        back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        backParams.setMarginStart(dp(8));
        bar.addView(back, backParams);
        TextView title = text(20, R.color.mobile_color_on_surface);
        title.setText(R.string.meetune_lock_title);
        title.setTypeface(AppFont.medium(this));
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        title.setPaddingRelative(dp(16), 0, dp(16), 0);
        ViewCompat.setAccessibilityHeading(title, true);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        return bar;
    }

    /** Opens a topic from its top. */
    private void show(int topic) {
        boolean other = topic != mTopic;
        mTopic = topic;
        rows();
        if (other) {
            mScroll.scrollTo(0, 0);
            mStart = SystemClock.elapsedRealtime();
            mFace.showLyrics(topic == LYRICS, true);
        }
    }

    private void rows() {
        mRows.removeAllViews();
        mConditions.clear();
        switch (mTopic) {
            case WALLPAPER: wallpaper(); break;
            case PLAYER: player(); break;
            case LYRICS: lyrics(); break;
            case BUTTONS: buttons(); break;
            case PASSCODE: passcode(); break;
            case MORE: more(); break;
            default: clock(); break;
        }
        for (Runnable condition : mConditions) condition.run();
    }

    /** A choice was saved: the preview wears it (once a frame, a slider sends many), the rows follow. */
    private void changed() {
        mFace.removeCallbacks(mApply);
        mFace.postOnAnimation(mApply);
        for (Runnable condition : mConditions) condition.run();
    }

    private void set(String key, int value) {
        MeeTuneLock.set(this, key, value);
        changed();
    }

    private int get(String key) {
        return MeeTuneLock.get(this, key);
    }

    private boolean on(String key) {
        return MeeTuneLock.on(this, key);
    }

    // ------------------------------------------------------------------------------ topics

    private void clock() {
        BooleanSupplier shown = () -> on(MeeTuneLock.CLOCK);
        LinearLayout card = card();
        toggle(card, MeeTuneLock.CLOCK, R.string.meetune_lock_set_clock_on, 0);
        String[] fonts = names(R.string.meetune_lock_set_font_app, R.string.meetune_lock_set_font_thin,
                R.string.meetune_lock_set_font_serif, R.string.meetune_lock_set_font_condensed,
                R.string.meetune_lock_set_font_mono, R.string.meetune_lock_set_font_hand);
        int picked = get(MeeTuneLock.CLOCK_FONT);
        List<Integer> offered = new ArrayList<>(); // issue #841: not the ones this phone draws as its own font
        for (int i = 0; i < fonts.length + AppFont.NAMES.length; i++) {
            if (i == 0 || i >= fonts.length || i == picked || AppFont.isOwn(MeeTuneLockFace.clockFont(this, i))) offered.add(i);
        }
        when(shown, picker(card, R.string.meetune_lock_set_font, strip(offered.size(), offered.indexOf(picked), i -> {
            int font = offered.get(i);
            TextView chip = chip("9:41");
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
            chip.setTypeface(MeeTuneLockFace.clockFont(this, font));
            chip.setContentDescription(font < fonts.length ? fonts[font] : AppFont.NAMES[font - fonts.length]);
            return chip;
        }, i -> set(MeeTuneLock.CLOCK_FONT, offered.get(i)))));
        when(shown, slider(card, MeeTuneLock.CLOCK_SIZE, R.string.meetune_lock_set_size, 60, 140, "%d%%"));
        when(shown, chips(card, MeeTuneLock.CLOCK_LOOK, R.string.meetune_lock_set_look,
                names(R.string.mobile_icon_background_glass, R.string.meetune_lock_set_look_solid,
                        R.string.meetune_lock_set_look_outline, R.string.meetune_lock_set_song_colour,
                        R.string.meetune_lock_set_own_colour)));
        int color = -1;
        for (int i = 0; i < COLORS.length; i++) if (COLORS[i] == get(MeeTuneLock.CLOCK_COLOR)) color = i;
        when(() -> on(MeeTuneLock.CLOCK) && get(MeeTuneLock.CLOCK_LOOK) == 4, picker(card, R.string.meetune_lock_set_colour,
                strip(COLORS.length, color, this::colorDot, i -> set(MeeTuneLock.CLOCK_COLOR, COLORS[i]))));
        when(shown, chips(card, MeeTuneLock.CLOCK_HOURS, R.string.meetune_lock_set_hours,
                names(R.string.meetune_lock_set_hours_phone, R.string.meetune_lock_set_hours_12,
                        R.string.meetune_lock_set_hours_24)));
        when(shown, toggle(card, MeeTuneLock.CLOCK_SECONDS, R.string.meetune_lock_set_seconds, 0));

        card = card();
        chips(card, MeeTuneLock.CLOCK_ALIGN, R.string.meetune_lock_set_align, centreStartEnd());
        java.util.Date now = new java.util.Date();
        Locale locale = getResources().getConfiguration().locale;
        chips(card, MeeTuneLock.DATE, R.string.meetune_lock_set_date, new String[] {getString(R.string.meetune_lock_set_hidden),
                date("EEEdMMM", locale, now), date("EEEEdMMMM", locale, now), date("ddMMyyyy", locale, now)});
        toggle(card, MeeTuneLock.BATTERY, R.string.meetune_lock_set_battery, 0);
        View[] message = new View[1];
        message[0] = link(card, getString(R.string.meetune_lock_set_message), message(), v -> askMessage(() ->
                ((TextView) message[0].findViewById(R.id.settings_row_summary)).setText(message())));
    }

    private static String date(String parts, Locale locale, java.util.Date now) {
        return new java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, parts), locale).format(now);
    }

    private String message() {
        String text = MeeTuneLock.text(this, MeeTuneLock.MESSAGE);
        return text.isEmpty() ? getString(R.string.meetune_lock_set_message_none) : text;
    }

    private void askMessage(Runnable done) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(MESSAGE_MAX)});
        input.setHint(R.string.meetune_lock_set_message);
        input.setText(MeeTuneLock.text(this, MeeTuneLock.MESSAGE));
        input.setSelection(input.getText().length());
        FrameLayout frame = new FrameLayout(this);
        frame.setPadding(dp(24), dp(8), dp(24), 0);
        frame.addView(input);
        AlertDialog dialog = new MaterialAlertDialogBuilder(this, R.style.MobileAlertDialog)
                .setTitle(R.string.meetune_lock_set_message)
                .setMessage(getString(R.string.meetune_lock_set_message_body, MESSAGE_MAX))
                .setView(frame)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    MeeTuneLock.setText(this, MeeTuneLock.MESSAGE, input.getText().toString().trim());
                    changed();
                    done.run();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        dialog.setOnShowListener(d -> {
            input.requestFocus();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
            }
        });
        dialog.show();
    }

    private void wallpaper() {
        LinearLayout card = card();
        int[] walls = {R.string.meetune_lock_set_wall_moving, R.string.meetune_lock_set_wall_cover,
                R.string.meetune_lock_set_wall_blurred, R.string.meetune_lock_set_wall_colours,
                R.string.mobile_icon_background_black, R.string.meetune_lock_set_wall_photo};
        picker(card, R.string.meetune_lock_set_wallpaper, strip(walls.length, get(MeeTuneLock.WALLPAPER),
                i -> wallTile(i, getString(walls[i])), i -> {
                    if (i == WALL_PHOTO && !hasPhoto()) {
                        rows(); // the check stays on the earlier wallpaper until there is a photo
                        pickPhoto();
                    } else {
                        set(MeeTuneLock.WALLPAPER, i);
                    }
                }));
        when(() -> get(MeeTuneLock.WALLPAPER) == WALL_PHOTO, link(card, getString(R.string.meetune_lock_set_photo_change),
                getString(R.string.meetune_lock_set_photo_change_summary), v -> pickPhoto()));
        // Blurred, plain or black all over, there is nothing left to blur.
        when(() -> get(MeeTuneLock.WALLPAPER) < 2 || get(MeeTuneLock.WALLPAPER) == WALL_PHOTO,
                slider(card, MeeTuneLock.BLUR_TOP, R.string.meetune_lock_set_blur_top, 0, 100, "%d%%"));
        when(() -> get(MeeTuneLock.WALLPAPER) < 2 || get(MeeTuneLock.WALLPAPER) == WALL_PHOTO,
                slider(card, MeeTuneLock.BLUR, R.string.meetune_lock_set_blur, 0, 100, "%d%%"));
        when(() -> get(MeeTuneLock.WALLPAPER) != WALL_BLACK,
                slider(card, MeeTuneLock.DIM, R.string.meetune_lock_set_dim, 0, 80, "%d%%"));
        when(() -> get(MeeTuneLock.WALLPAPER) != WALL_BLACK && get(MeeTuneLock.WALLPAPER) != 3,
                toggle(card, MeeTuneLock.DRIFT, R.string.meetune_lock_set_drift, R.string.meetune_lock_set_drift_summary));
    }

    private void player() {
        LinearLayout card = card();
        chips(card, MeeTuneLock.CARD, R.string.meetune_lock_set_card, names(R.string.mobile_icon_background_glass,
                R.string.meetune_lock_set_card_clear, R.string.meetune_lock_set_card_dark, R.string.meetune_lock_set_card_none));
        when(() -> get(MeeTuneLock.CARD) != CARD_NONE,
                slider(card, MeeTuneLock.CARD_CORNER, R.string.meetune_lock_set_corner, 0, 44, "%d"));
        toggle(card, MeeTuneLock.CARD_COVER, R.string.meetune_lock_set_card_cover, R.string.meetune_lock_set_card_cover_summary);
        chips(card, MeeTuneLock.CARD_ALIGN, R.string.meetune_lock_set_names,
                new String[] {getString(R.string.meetune_lock_set_centre), side(true)});
        card = card();
        chips(card, MeeTuneLock.PROGRESS, R.string.meetune_lock_set_progress, names(R.string.meetune_lock_set_progress_slim,
                R.string.meetune_lock_set_progress_thick, R.string.meetune_lock_set_song_colour, R.string.meetune_lock_set_hidden));
        chips(card, MeeTuneLock.GLOW, R.string.meetune_seek_glow, names(R.string.mobile_settings_off, R.string.meetune_lock_set_song_colour, R.string.meetune_name));
        toggle(card, MeeTuneLock.TIMES, R.string.meetune_lock_set_times, R.string.meetune_lock_set_times_summary);
    }

    private void lyrics() {
        LinearLayout card = card();
        toggle(card, MeeTuneLock.LYRICS_FIRST, R.string.meetune_lock_set_lyrics_first, R.string.meetune_lock_set_lyrics_first_summary);
        slider(card, MeeTuneLock.LYRICS_SIZE, R.string.meetune_lock_set_lyrics_size, 20, 44, "%d");
        chips(card, MeeTuneLock.LYRICS_ALIGN, R.string.meetune_lock_set_align,
                new String[] {side(true), getString(R.string.meetune_lock_set_centre), side(false)});
        toggle(card, MeeTuneLock.LYRICS_WORDS, R.string.meetune_lock_set_lyrics_words, R.string.meetune_lock_set_lyrics_words_summary);
        if (Build.VERSION.SDK_INT >= 31) {
            toggle(card, MeeTuneLock.LYRICS_BLUR, R.string.meetune_lock_set_lyrics_blur, R.string.meetune_lock_set_lyrics_blur_summary);
        }
    }

    private void buttons() {
        LinearLayout card = card();
        String[] acts = names(R.string.mobile_settings_auto_none, R.string.meetune_lock_set_torch, // ACT_*'s order
                R.string.meetune_lock_set_wall_moving, R.string.meetune_lyrics, R.string.meetune_lock_set_camera,
                R.string.mobile_player_sleep_timer, R.string.meetune_car_repeat);
        chips(card, MeeTuneLock.LEFT, R.string.meetune_lock_set_button_left, acts);
        icons(card, MeeTuneLock.LEFT, MeeTuneLock.LEFT_ICON, R.string.meetune_lock_set_icon_left);
        card = card();
        chips(card, MeeTuneLock.RIGHT, R.string.meetune_lock_set_button_right, acts);
        icons(card, MeeTuneLock.RIGHT, MeeTuneLock.RIGHT_ICON, R.string.meetune_lock_set_icon_right);
        card = card();
        chips(card, MeeTuneLock.FAVOURITE, R.string.meetune_lock_set_favourite, names(R.string.meetune_lock_set_star,
                R.string.meetune_lock_set_heart, R.string.meetune_lock_set_hidden));
        toggle(card, MeeTuneLock.SKIP, R.string.meetune_lock_set_skip, 0);
        toggle(card, MeeTuneLock.LYRICS_BUTTON, R.string.meetune_lock_set_lyrics_button, 0);
        toggle(card, MeeTuneLock.SWIPE_SKIP, R.string.meetune_lock_set_swipe, R.string.meetune_lock_set_swipe_summary);
    }

    /** The icons a round button can wear; the first is that of what it does. */
    private void icons(LinearLayout card, String button, String key, int title) {
        String[] names = names(R.string.meetune_lock_set_icon_own, R.string.meetune_name, // MeeTuneLockFace.ICONS' order
                R.string.meetune_lock_set_icon_note, R.string.meetune_lock_set_icon_bells, R.string.meetune_lock_set_icon_snowflake,
                R.string.meetune_lock_set_icon_tree, R.string.meetune_lock_set_star, R.string.meetune_lock_set_icon_sparkles,
                R.string.meetune_lock_set_heart);
        when(() -> on(button), picker(card, title, strip(names.length, get(key), i -> {
            ImageView icon = iconTile(names[i]);
            icon.setImageResource(MeeTuneLockFace.ICONS[i]);
            if (i == 0) {
                mConditions.add(() -> icon.setImageResource(MeeTuneLockFace.actionIcon(get(button))));
            } else if (i == 1) { // the moving picture's own icon is this one already
                when(() -> get(button) != MeeTuneLock.ACT_MOTION || get(key) == 1, icon);
            }
            return icon;
        }, i -> set(key, i))));
    }

    /** These switches move only once the code was typed: the rows are built again then. */
    private void passcode() {
        LinearLayout card = card();
        boolean set = MeeTuneLockCode.isSet(this);
        Runnable again = () -> {
            if (mTopic == PASSCODE && !isDestroyed()) rows();
        };
        row(card, getString(R.string.meetune_lock_set_passcode), getString(R.string.meetune_lock_set_passcode_summary), set, false, v -> {
            if (set) {
                MeeTuneLockKeypad.ask(this, wallPicture(2), true, () -> {
                    MeeTuneLockCode.clear(this);
                    again.run();
                }, null);
            } else {
                newCode(again);
            }
        });
        if (set) {
            link(card, getString(R.string.meetune_lock_set_passcode_change),
                    getString(MeeTuneLockCode.length(this) == 6 ? R.string.meetune_lock_set_digits_6 : R.string.meetune_lock_set_digits_4),
                    v -> MeeTuneLockKeypad.ask(this, wallPicture(2), true, () -> newCode(again), null));
            if (MeeTuneLockCode.canFingerprint(this)) {
                boolean finger = MeeTuneLockCode.fingerprint(this);
                row(card, getString(R.string.meetune_lock_set_fingerprint),
                        getString(R.string.meetune_lock_set_fingerprint_summary), finger, false, v -> {
                            if (finger) {
                                MeeTuneLockCode.setFingerprint(this, false);
                                again.run();
                            } else {
                                MeeTuneLockKeypad.ask(this, wallPicture(2), true, () -> {
                                    MeeTuneLockCode.setFingerprint(this, true);
                                    again.run();
                                }, null);
                            }
                        });
            }
        }
        TextView note = (TextView) getLayoutInflater().inflate(R.layout.item_mobile_settings_note, mRows, false);
        note.setText(R.string.meetune_lock_set_passcode_note);
        mRows.addView(note);
    }

    /** Four digits or six, then the code itself. */
    private void newCode(Runnable done) {
        BottomSheetDialog sheet = Haptics.watch(new BottomSheetDialog(this));
        LayoutInflater inflater = getLayoutInflater();
        View content = inflater.inflate(R.layout.sheet_mobile_speed, null);
        ((TextView) content.findViewById(R.id.speed_sheet_title)).setText(R.string.meetune_lock_set_passcode);
        content.findViewById(R.id.speed_sheet_more).setVisibility(View.GONE);
        ViewGroup list = content.findViewById(R.id.speed_sheet_list);
        for (int digits : new int[] {4, 6}) {
            View view = inflater.inflate(R.layout.item_mobile_settings_choice, list, false);
            ((RadioButton) view.findViewById(R.id.settings_choice_radio)).setChecked(
                    MeeTuneLockCode.isSet(this) && MeeTuneLockCode.length(this) == digits);
            ((TextView) view.findViewById(R.id.settings_choice_label)).setText(
                    digits == 4 ? R.string.meetune_lock_set_digits_4 : R.string.meetune_lock_set_digits_6);
            view.findViewById(R.id.settings_choice_description).setVisibility(View.GONE);
            view.findViewById(R.id.settings_choice_icon).setVisibility(View.GONE);
            view.setOnClickListener(v -> {
                sheet.dismiss();
                MeeTuneLockKeypad.create(this, wallPicture(2), digits, done);
            });
            list.addView(view);
        }
        sheet.setContentView(content);
        sheet.getBehavior().setSkipCollapsed(true);
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        sheet.show();
    }

    private void more() {
        LinearLayout card = card();
        toggle(card, MeeTuneLock.AWAKE, R.string.meetune_lock_set_awake, R.string.meetune_lock_set_awake_summary);
        toggle(card, MeeTuneLock.AUTO, R.string.meetune_lock_set_auto, R.string.meetune_lock_set_auto_summary);
        toggle(card, MeeTuneLock.OVER_PHONE, R.string.meetune_lock_set_over, R.string.meetune_lock_set_over_summary);
        toggle(card, MeeTuneLock.PIN_APP, R.string.meetune_lock_set_pin, R.string.meetune_lock_set_pin_summary);
        toggle(card, MeeTuneLock.HIDE_BAR, R.string.meetune_lock_set_hide_bar, R.string.meetune_lock_set_hide_bar_summary);
        card = card();
        link(card, getString(R.string.meetune_lock_set_reset), getString(R.string.meetune_lock_set_reset_summary), v ->
                new MaterialAlertDialogBuilder(this, R.style.MobileAlertDialog)
                        .setTitle(R.string.meetune_lock_set_reset)
                        .setMessage(R.string.meetune_lock_set_reset_body)
                        .setPositiveButton(R.string.meetune_lyrics_reset, (d, w) -> {
                            String photo = MeeTuneLock.text(this, MeeTuneLock.PHOTO);
                            MeeTuneLock.reset(this);
                            deletePhoto(photo);
                            rows();
                            changed();
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show());
    }

    // ------------------------------------------------------------------------------ the photo

    private boolean hasPhoto() {
        String path = MeeTuneLock.text(this, MeeTuneLock.PHOTO);
        return !path.isEmpty() && new File(path).exists();
    }

    private void pickPhoto() {
        try {
            mPickPhoto.launch(new PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build());
        } catch (ActivityNotFoundException e) {
            MobileSnackbar.show(this, R.string.meetune_lock_set_photo_failed);
        }
    }

    /** Copies the picked picture, turned upright and no larger than a screen needs, under a new name. */
    private void savePhoto(@Nullable Uri uri) {
        if (uri == null) return; // cancelled: the wallpaper stays as it was
        Context app = getApplicationContext();
        new Thread(() -> {
            File dir = new File(app.getFilesDir(), com.newtube.mobile.Profiles.file("meetune_lock"));
            File file = new File(dir, "photo_" + System.currentTimeMillis() + ".jpg");
            boolean saved = false;
            try {
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
                // Glide turns it by its EXIF.
                Bitmap photo = Glide.with(app).asBitmap().load(uri).downsample(DownsampleStrategy.CENTER_INSIDE)
                        .disallowHardwareConfig().skipMemoryCache(true).diskCacheStrategy(DiskCacheStrategy.NONE)
                        .submit(PHOTO_MAX_PX, PHOTO_MAX_PX).get();
                try (OutputStream out = new FileOutputStream(file)) {
                    saved = photo.compress(Bitmap.CompressFormat.JPEG, 92, out);
                }
            } catch (Exception | OutOfMemoryError e) {
                saved = false;
            }
            if (!saved) deletePhoto(file.getPath());
            boolean done = saved;
            runOnUiThread(() -> {
                if (done) {
                    String old = MeeTuneLock.text(app, MeeTuneLock.PHOTO);
                    MeeTuneLock.setText(app, MeeTuneLock.PHOTO, file.getPath());
                    MeeTuneLock.set(app, MeeTuneLock.WALLPAPER, WALL_PHOTO);
                    deletePhoto(old);
                }
                if (isFinishing() || isDestroyed()) return;
                if (!done) {
                    MobileSnackbar.show(this, R.string.meetune_lock_set_photo_failed);
                    return;
                }
                if (mTopic == WALLPAPER) rows();
                changed();
            });
        }, "meetune-lock-photo").start();
    }

    private static void deletePhoto(String path) {
        //noinspection ResultOfMethodCallIgnored
        if (!path.isEmpty()) new File(path).delete();
    }

    // ------------------------------------------------------------------------------ rows

    /** A run of rows on the settings' glass card. */
    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(new AccentCard(this));
        card.setPadding(0, dp(6), 0, dp(6));
        round(card, 26);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(dp(14), dp(6), dp(14), dp(6));
        mRows.addView(card, params);
        return card;
    }

    /** Puts {@code view} on the card with a line above it; what it returns hides both ({@link #when}). */
    private View add(LinearLayout card, View view) {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        if (card.getChildCount() > 0) {
            View line = new View(this);
            line.setBackgroundColor(color(R.color.mobile_color_divider));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.5f)));
            params.setMarginStart(dp(20));
            block.addView(line, params);
        }
        block.addView(view, new LinearLayout.LayoutParams(-1, -2));
        card.addView(block, new LinearLayout.LayoutParams(-1, -2));
        return block;
    }

    private void when(BooleanSupplier shown, View block) {
        mConditions.add(() -> block.setVisibility(shown.getAsBoolean() ? View.VISIBLE : View.GONE));
    }

    /** A settings row; a switch ({@code checked} not null) that only {@code onClick} moves, or a chevron. */
    private View row(LinearLayout card, String title, @Nullable String summary, @Nullable Boolean checked, boolean chevron,
                     View.OnClickListener onClick) {
        View row = getLayoutInflater().inflate(R.layout.item_mobile_settings_row, card, false);
        ((TextView) row.findViewById(R.id.settings_row_title)).setText(title);
        TextView summaryView = row.findViewById(R.id.settings_row_summary);
        summaryView.setText(summary);
        summaryView.setVisibility(summary != null ? View.VISIBLE : View.GONE);
        row.findViewById(R.id.settings_row_chevron).setVisibility(chevron ? View.VISIBLE : View.GONE);
        if (checked != null) {
            CompoundButton toggle = row.findViewById(R.id.settings_row_switch);
            toggle.setVisibility(View.VISIBLE);
            toggle.setChecked(checked);
            // The switch itself is hidden from TalkBack: the row says what it is and how it stands.
            row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override
                public void onInitializeAccessibilityNodeInfo(@NonNull View host,
                        @NonNull android.view.accessibility.AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setClassName("android.widget.Switch");
                    info.setCheckable(true);
                    info.setChecked(toggle.isChecked());
                }
            });
        }
        row.setOnClickListener(onClick);
        return add(card, row);
    }

    private View link(LinearLayout card, String title, String summary, View.OnClickListener onClick) {
        return row(card, title, summary, null, true, onClick);
    }

    private View toggle(LinearLayout card, String key, int title, int summary) {
        return row(card, getString(title), summary != 0 ? getString(summary) : null, on(key), false, v -> {
            CompoundButton toggle = v.findViewById(R.id.settings_row_switch);
            toggle.toggle();
            set(key, toggle.isChecked() ? 1 : 0);
        });
    }

    /** A name over a strip of choices. */
    private View picker(LinearLayout card, int title, View strip) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(12), 0, dp(4));
        TextView name = rowTitle(title);
        name.setPaddingRelative(dp(16), 0, dp(16), 0);
        box.addView(name);
        box.addView(strip);
        return add(card, box);
    }

    private View chips(LinearLayout card, String key, int title, String[] labels) {
        return picker(card, title, strip(labels.length, get(key), i -> chip(labels[i]), i -> set(key, i)));
    }

    private View slider(LinearLayout card, String key, int title, int min, int max, String format) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(12), 0, dp(2));
        LinearLayout names = new LinearLayout(this);
        names.setPaddingRelative(dp(16), 0, dp(16), 0);
        names.addView(rowTitle(title), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView value = text(15, R.color.mobile_color_on_surface_secondary);
        value.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); // the slider says it
        names.addView(value);
        box.addView(names);
        GlassSlider slider = new GlassSlider(this);
        slider.setMax(max - min);
        slider.setProgress(get(key) - min);
        slider.setContentDescription(getString(title));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(dp(4), 0, dp(4), 0);
        box.addView(slider, params);
        Runnable show = () -> {
            String now = String.format(Locale.getDefault(), format, min + slider.getProgress());
            value.setText(now);
            ViewCompat.setStateDescription(slider, now);
        };
        show.run();
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                show.run();
                if (!fromUser) return;
                if (progress % 5 == 0) Haptics.tick(s);
                set(key, min + progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        return add(card, box);
    }

    /** A sideways row of choices, the picked one marked as selected (TalkBack reads that too). */
    private View strip(int count, int picked, IntFunction<View> maker, IntConsumer pick) {
        LinearLayout strip = new LinearLayout(this);
        strip.setPaddingRelative(dp(14), dp(8), dp(6), dp(8));
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.addView(strip);
        for (int i = 0; i < count; i++) {
            int index = i;
            View choice = maker.apply(i);
            choice.setSelected(i == picked);
            choice.setFocusable(true);
            choice.setOnClickListener(v -> {
                if (v.isSelected()) return;
                for (int j = 0; j < strip.getChildCount(); j++) strip.getChildAt(j).setSelected(j == index);
                pick.accept(index);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
            params.setMarginEnd(dp(8));
            strip.addView(choice, params);
        }
        if (picked > 0) {
            scroll.post(() -> {
                View choice = strip.getChildAt(picked);
                scroll.scrollTo(choice.getLeft() + choice.getWidth() / 2 - scroll.getWidth() / 2, 0);
            });
        }
        return scroll;
    }

    /** A pill, filled when picked. */
    private TextView chip(String label) {
        TextView chip = text(15, R.color.mobile_color_on_surface);
        chip.setText(label);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setMinHeight(dp(48));
        chip.setMinWidth(dp(56));
        chip.setPadding(dp(18), 0, dp(18), 0);
        int[][] states = {{android.R.attr.state_selected}, {}};
        chip.setTextColor(new ColorStateList(states, new int[] {color(R.color.mobile_color_on_inverse_surface),
                color(R.color.mobile_color_on_surface)}));
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(dp(24));
        pill.setColor(new ColorStateList(states, new int[] {color(R.color.mobile_color_inverse_surface),
                color(R.color.mobile_color_pill)}));
        chip.setBackground(pill);
        return chip;
    }

    /** An icon in a round pill, filled when picked, as {@link #chip}. */
    private ImageView iconTile(String name) {
        int[][] states = {{android.R.attr.state_selected}, {}};
        GradientDrawable disc = new GradientDrawable();
        disc.setShape(GradientDrawable.OVAL);
        disc.setColor(new ColorStateList(states, new int[] {color(R.color.mobile_color_inverse_surface),
                color(R.color.mobile_color_pill)}));
        ImageView tile = new ImageView(this);
        tile.setBackground(disc);
        tile.setImageTintList(new ColorStateList(states, new int[] {color(R.color.mobile_color_on_inverse_surface),
                color(R.color.mobile_color_on_surface)}));
        tile.setScaleType(ImageView.ScaleType.FIT_CENTER);
        tile.setPadding(dp(12), dp(12), dp(12), dp(12));
        tile.setMinimumWidth(dp(50));
        tile.setMinimumHeight(dp(50));
        tile.setContentDescription(name);
        return tile;
    }

    /** A colour in a 48dp target, ringed when picked. */
    private View colorDot(int index) {
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setStroke(dp(2.5f), new ColorStateList(new int[][] {{android.R.attr.state_selected}, {}},
                new int[] {color(R.color.mobile_color_on_surface), 0}));
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(COLORS[index]);
        dot.setStroke(dp(1), color(R.color.mobile_color_divider)); // white on white, black on black
        ImageView view = new ImageView(this);
        view.setBackground(ring);
        view.setImageDrawable(dot);
        view.setScaleType(ImageView.ScaleType.FIT_XY);
        view.setPadding(dp(6), dp(6), dp(6), dp(6));
        view.setMinimumWidth(dp(48));
        view.setMinimumHeight(dp(48));
        view.setContentDescription(getString(COLOR_NAMES[index]));
        return view;
    }

    /** A wallpaper as a little picture made from the song's cover, its name below. */
    private View wallTile(int index, String name) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setContentDescription(name);
        FrameLayout frame = new FrameLayout(this);
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(dp(18));
        ring.setStroke(dp(2.5f), new ColorStateList(new int[][] {{android.R.attr.state_selected}, {}},
                new int[] {color(R.color.mobile_color_on_surface), 0}));
        frame.setBackground(ring);
        frame.setPadding(dp(5), dp(5), dp(5), dp(5));
        ImageView picture = new ImageView(this);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        round(picture, 13);
        frame.addView(picture, new FrameLayout.LayoutParams(-1, -1));
        if (index == WALL_PHOTO && hasPhoto()) {
            Glide.with(this).load(new File(MeeTuneLock.text(this, MeeTuneLock.PHOTO))).into(picture);
        } else if (index == WALL_PHOTO) {
            picture.setBackgroundColor(color(R.color.mobile_color_placeholder));
            badge(frame, R.drawable.ic_mobile_add, color(R.color.mobile_color_on_surface));
        } else if (index == WALL_BLACK) {
            picture.setBackgroundColor(0xFF000000);
        } else {
            picture.setImageBitmap(wallPicture(index));
            if (index == 0) badge(frame, R.drawable.ic_meetune_play, 0xFFFFFFFF);
        }
        tile.addView(frame, new LinearLayout.LayoutParams(dp(68), dp(108)));
        TextView label = text(13, R.color.mobile_color_on_surface);
        label.setText(name);
        label.setGravity(Gravity.CENTER_HORIZONTAL);
        label.setMaxLines(2);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(84), -2);
        params.topMargin = dp(4);
        tile.addView(label, params);
        return tile;
    }

    private void badge(FrameLayout frame, int icon, int tint) {
        ImageView badge = new ImageView(this);
        badge.setImageResource(icon);
        badge.setImageTintList(ColorStateList.valueOf(tint));
        frame.addView(badge, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
    }

    /** The cover as it is, blurred (made tiny and stretched) or down to its colours (tinier still). */
    private Bitmap wallPicture(int index) {
        Bitmap cover = mCover;
        if (cover == null) {
            cover = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
            Paint paint = new Paint();
            paint.setShader(new LinearGradient(0, 0, 64, 64, new int[] {0xFF2F4B7C, 0xFF8A6FB0, 0xFFE59A7F}, null,
                    Shader.TileMode.CLAMP));
            new Canvas(cover).drawPaint(paint);
        }
        if (index < 2) return cover;
        if (Build.VERSION.SDK_INT >= 26 && cover.getConfig() == Bitmap.Config.HARDWARE) {
            Bitmap copy = cover.copy(Bitmap.Config.ARGB_8888, false); // a hardware bitmap can't be scaled by hand
            if (copy == null) return cover;
            cover = copy;
        }
        int size = index == 2 ? 10 : 2;
        // Down by halves: one big step skips most of the picture.
        Bitmap small = Bitmap.createScaledBitmap(cover, 80, 80, true);
        small = Bitmap.createScaledBitmap(small, 40, 40, true);
        small = Bitmap.createScaledBitmap(small, 20, 20, true);
        small = Bitmap.createScaledBitmap(small, size, size, true);
        return Bitmap.createScaledBitmap(small, 160, 160, true);
    }

    // ------------------------------------------------------------------------------ small things

    private String[] names(int... ids) {
        String[] names = new String[ids.length];
        for (int i = 0; i < ids.length; i++) names[i] = getString(ids[i]);
        return names;
    }

    private String[] centreStartEnd() {
        return new String[] {getString(R.string.meetune_lock_set_centre), side(true), side(false)};
    }

    /** The side text starts on, or ends on, as this language reads. */
    private String side(boolean start) {
        boolean rtl = getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        return getString(start != rtl ? R.string.meetune_lock_set_left : R.string.meetune_lock_set_right);
    }

    /** The sample lines, each word timed after the last. */
    private MeeTuneLock.Words sampleWords() {
        String[] lines = getResources().getStringArray(R.array.meetune_lock_set_sample_lines);
        long[] times = new long[lines.length];
        long[][][] words = new long[lines.length][][];
        long at = PAUSE_MS;
        for (int i = 0; i < lines.length; i++) {
            times[i] = at;
            String[] parts = lines[i].split(" ");
            words[i] = new long[parts.length][];
            int letter = 0;
            for (int j = 0; j < parts.length; j++) {
                words[i][j] = new long[] {at, at + WORD_MS, letter, letter + parts[j].length()};
                at += WORD_MS;
                letter += parts[j].length() + 1;
            }
            at += PAUSE_MS;
        }
        mWordsEnd = at + PAUSE_MS;
        return new MeeTuneLock.Words(lines, times, words);
    }

    private TextView rowTitle(int title) {
        TextView view = text(16, R.color.mobile_color_on_surface);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.mobile_settings_row_title_size));
        view.setText(title);
        view.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        return view;
    }

    private TextView text(int sp, int color) {
        TextView text = new TextView(this);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        text.setTextColor(color(color));
        return text;
    }

    private static void round(View view, float radiusDp) {
        float radius = radiusDp * view.getResources().getDisplayMetrics().density;
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        view.setClipToOutline(true);
    }

    private int color(int res) {
        return ContextCompat.getColor(this, res);
    }

    private int dp(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    /**
     * The lock screen laid out as large as on the phone held upright, then shrunk into a rounded frame as
     * large as fits. Only to look at: no touch and no TalkBack goes in.
     */
    @SuppressLint("ViewConstructor")
    private static final class PhoneFrame extends ViewGroup {
        private final View mPhone;
        private final int mFullWidth;
        private final int mFullHeight;

        @SuppressWarnings("deprecation")
        PhoneFrame(Activity activity, View phone) {
            super(activity);
            DisplayMetrics screen = new DisplayMetrics();
            activity.getWindowManager().getDefaultDisplay().getRealMetrics(screen);
            mFullWidth = Math.min(screen.widthPixels, screen.heightPixels);
            mFullHeight = Math.max(screen.widthPixels, screen.heightPixels);
            mPhone = phone;
            addView(phone);
            setBackgroundColor(0xFF000000);
            round(this, 26);
            GradientDrawable edge = new GradientDrawable();
            float dp = getResources().getDisplayMetrics().density;
            edge.setCornerRadius(26 * dp);
            edge.setStroke(Math.round(2 * dp), ContextCompat.getColor(activity, R.color.mobile_color_track));
            setForeground(edge);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            int height = MeasureSpec.getSize(heightMeasureSpec);
            float scale = Math.min(width / (float) mFullWidth, height / (float) mFullHeight);
            mPhone.measure(MeasureSpec.makeMeasureSpec(mFullWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(mFullHeight, MeasureSpec.EXACTLY));
            setMeasuredDimension(Math.round(mFullWidth * scale), Math.round(mFullHeight * scale));
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            mPhone.layout(0, 0, mFullWidth, mFullHeight);
            mPhone.setPivotX(0);
            mPhone.setPivotY(0);
            mPhone.setScaleX((right - left) / (float) mFullWidth);
            mPhone.setScaleY((bottom - top) / (float) mFullHeight);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            return false;
        }
    }
}
