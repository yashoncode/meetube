package com.newtube.mobile.ui.settings;

import android.Manifest;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.transition.ChangeBounds;
import android.transition.TransitionManager;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;

import com.google.android.material.button.MaterialButton;
import com.liskovsoft.sharedutils.prefs.GlobalPreferences;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.YTSignInPresenter;
import com.liskovsoft.smartyoutubetv2.common.prefs.SponsorBlockData;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity;
import com.liskovsoft.youtubeapi.service.YouTubeSignInService;
import com.newtube.mobile.ui.common.Accent;
import com.newtube.mobile.ui.common.AppFont;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.common.HighRefresh;
import com.newtube.mobile.ui.common.MobileActivity;
import com.newtube.mobile.ui.common.MobileSnackbar;
import com.newtube.mobile.ui.common.Motion;
import com.newtube.mobile.ui.common.NavLens;
import com.newtube.mobile.ui.common.ShortsFilter;
import com.newtube.mobile.ui.common.ThemeMode;
import com.newtube.mobile.ui.common.YouTubeMode;
import com.newtube.mobile.ui.meetune.MeeTune;
import com.newtube.mobile.ui.meetune.MeeTunePlayerSetup;
import com.newtube.mobile.ui.playback.BackgroundPlay;
import com.newtube.mobile.ui.playback.MiniPip;

import java.util.Locale;
import java.util.function.BooleanSupplier;

/**
 * MEETUBE(setup): the first-run setup. Six short pages: hello, the effects this phone runs smoothly
 * ({@link EffectsTier}), the look, what to watch and how, MeeTune's player, then sign-in and permissions. A new install
 * sees it before Home (SplashActivity), so nothing it changes needs a restart there; Settings >
 * General opens it again. Look and watching choices apply as they are tapped; the effects and MeeTune's
 * player on finish, and opened again only what was picked: Close, or Done untouched, leaves one's own mix.
 */
public class MobileSetupActivity extends MobileActivity {
    private static final String KEY_DUE = "setup_due"; // in the migrations file: what an update never has
    private static final String EXTRA_FIRST = "first_run";
    private static final String STATE_PAGE = "page";
    private static final String STATE_TIER = "tier";
    private static final String STATE_SCROLL = "scroll";
    private static final String STATE_YOUTUBE_MODE = "youtube_mode";
    private static final String STATE_PICKED = "picked"; // tier tapped, player preset, player style
    private static final int REQUEST_NOTIFICATIONS = 1;
    private static final int PAGES = 6;
    private static final int MAX_WIDTH_DP = 560;
    /** Where the two lights rest on each page: x and y as parts of the window's width. */
    private static final float[][] LIGHTS = {
            {-0.10f, -0.05f, 0.55f, 0.35f}, {0.45f, -0.30f, -0.40f, 0.20f}, {-0.45f, -0.25f, 0.45f, 0.00f},
            {0.30f, -0.35f, -0.45f, -0.05f}, {-0.35f, 0.10f, 0.50f, -0.30f}, {-0.20f, -0.30f, 0.50f, 0.15f}};

    private boolean mFirst;
    private int mPage;
    private int mTier;
    private boolean mWasYouTubeMode;
    private boolean mTierPicked;
    /** MeeTune's player as picked here, -1 while untouched. */
    private int mPreset = -1, mStyle = -1;
    private long mAskedAt;
    private static boolean sAskedNotifications; // this run

    private FrameLayout mHolder;
    private LinearLayout mDots;
    private View mBack;
    private TextView mSkip;
    private MaterialButton mNext;
    private View mLightA;
    private View mLightB;

    public static boolean isDue(Context context) {
        return prefs(context).getBoolean(KEY_DUE, false);
    }

    public static void setDue(Context context, boolean due) {
        prefs(context).edit().putBoolean(KEY_DUE, due).apply();
    }

    private static android.content.SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("newtube_migrations", MODE_PRIVATE);
    }

    /** True once per install, however often its settings are restored. */
    public static boolean markOffered(Context context) {
        try {
            return new java.io.File(context.getNoBackupFilesDir(), "setup_offered").createNewFile();
        } catch (java.io.IOException e) {
            return false;
        }
    }

    public static boolean askedNotifications() {
        return sAskedNotifications;
    }

    public static Intent firstRun(Context context) {
        return new Intent(context, MobileSetupActivity.class).putExtra(EXTRA_FIRST, true);
    }

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        // What Splash sets up before Home; signing in from here needs both.
        RxHelper.setupGlobalErrorHandler();
        GlobalPreferences.instance(this);

        mFirst = getIntent().getBooleanExtra(EXTRA_FIRST, false);
        mPage = state != null ? state.getInt(STATE_PAGE) : 0;
        mTier = state != null ? state.getInt(STATE_TIER)
                : mFirst ? EffectsTier.recommended(this) : EffectsTier.current(this);

        int[] picked = state != null ? state.getIntArray(STATE_PICKED) : null;
        if (picked != null) {
            mTierPicked = picked[0] == 1;
            mPreset = picked[1];
            mStyle = picked[2];
        }
        mWasYouTubeMode = state != null ? state.getBoolean(STATE_YOUTUBE_MODE) : YouTubeMode.isOn(this);

        setContentView(R.layout.activity_mobile_setup);
        mHolder = findViewById(R.id.setup_pages);
        mDots = findViewById(R.id.setup_dots);
        mBack = findViewById(R.id.setup_back);
        mSkip = findViewById(R.id.setup_skip);
        mNext = findViewById(R.id.setup_next);
        mLightA = findViewById(R.id.setup_light_a);
        mLightB = findViewById(R.id.setup_light_b);
        underBars(findViewById(R.id.setup_column), PAD, KEEP);

        lights();
        for (int i = 0; i < PAGES; i++) {
            View dot = new View(this);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(7), dp(7));
            params.setMargins(dp(3), 0, dp(3), 0);
            mDots.addView(dot, params);
        }
        mBack.setOnClickListener(v -> back());
        mNext.setOnClickListener(v -> next());
        mSkip.setText(mFirst ? R.string.setup_skip : R.string.setup_close);
        mSkip.setOnClickListener(v -> {
            if (mFirst) {
                done(); // skipping still sets the effects for this phone
            } else {
                close();
            }
        });
        registerBackHandler(this::back);
        show(0);
        if (state != null) { // a new accent draws the screen again: keep its swatch in view
            View page = mHolder.getChildAt(0);
            page.post(() -> page.scrollTo(0, state.getInt(STATE_SCROLL)));
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_PAGE, mPage);
        out.putInt(STATE_TIER, mTier);
        out.putIntArray(STATE_PICKED, new int[] {mTierPicked ? 1 : 0, mPreset, mStyle});
        out.putBoolean(STATE_YOUTUBE_MODE, mWasYouTubeMode);
        out.putInt(STATE_SCROLL, mHolder.getChildAt(mHolder.getChildCount() - 1).getScrollY());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mPage == PAGES - 1 && !isFinishing()) {
            show(0); // back from sign-in or a permission: its row says so
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (mHolder == null) {
            return;
        }
        lights();
        show(0); // the side margins and the lights follow the width
    }

    @Override
    protected boolean drawsUnderStatusBar() {
        return true;
    }

    /** Not a place Back returns to. */
    @Override
    protected boolean isBackStackScreen() {
        return false;
    }

    private void back() {
        if (mPage == 0) {
            close();
            return;
        }
        mPage--;
        show(-1);
    }

    /** Out without the effects; OG Mode was applied as it was tapped, and an open Home needs a restart for it. */
    private void close() {
        finish();
        if (!mFirst && YouTubeMode.isOn(this) != mWasYouTubeMode) {
            offerRestart();
        }
    }

    private void offerRestart() {
        Context app = getApplicationContext();
        MobileSnackbar.show(app, app.getString(R.string.mobile_settings_restart_needed),
                app.getString(R.string.mobile_settings_restart), () -> Utils.restartTheApp(app));
    }

    private void next() {
        if (mPage == PAGES - 1) {
            done();
            return;
        }
        mPage++;
        show(1);
    }

    private void done() {
        mNext.setEnabled(false);
        if (mFirst || mTierPicked) {
            EffectsTier.apply(this, mTier);
        }
        if (mPreset >= 0) {
            MeeTunePlayerSetup.apply(this, mPreset);
        }
        if (mStyle >= 0) {
            MeeTunePlayerSetup.setStyle(this, mStyle);
        }
        setDue(this, false);
        if (mFirst) {
            // No launcher category: Splash closes itself on an icon tap over an open task.
            startActivity(new Intent(Intent.ACTION_MAIN).setClass(this, SplashActivity.class));
            finish();
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        } else {
            finish();
            if (mTierPicked || YouTubeMode.isOn(this) != mWasYouTubeMode) {
                offerRestart();
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // The shell: pages sliding under the dots, the lights drifting behind
    // ---------------------------------------------------------------------------------------------

    /** Puts the current page up; {@code direction} 1 forward, -1 back, 0 in place (no motion). */
    private void show(int direction) {
        if (mHolder == null) {
            return;
        }
        int side = Math.max(dp(20), (getResources().getDisplayMetrics().widthPixels - dp(MAX_WIDTH_DP)) / 2);
        int forward = mHolder.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? -direction : direction;
        int scroll = 0;
        // Only the page before: one still sliding off from a quick double tap goes at once.
        while (mHolder.getChildCount() > (direction == 0 ? 0 : 1)) {
            if (direction == 0) {
                scroll = mHolder.getChildAt(mHolder.getChildCount() - 1).getScrollY();
            }
            mHolder.getChildAt(0).animate().cancel();
            mHolder.removeViewAt(0);
        }
        View old = mHolder.getChildAt(0);
        if (old != null) {
            old.animate().alpha(0f).translationX(-forward * dp(48)).setDuration(Motion.EXIT_MS)
                    .setInterpolator(Motion.EMPHASIZED_ACCELERATE).withEndAction(() -> mHolder.removeView(old)).start();
        }

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(side, dp(8), side, dp(24));
        column.setClipToPadding(false);
        column.setClipChildren(false);
        int title = fill(column);

        ScrollView page = new ScrollView(this);
        page.setFillViewport(true);
        page.setVerticalScrollBarEnabled(false);
        page.setVerticalFadingEdgeEnabled(true);
        page.setFadingEdgeLength(dp(20));
        page.addView(column);
        ViewCompat.setAccessibilityPaneTitle(page, getString(title));
        mHolder.addView(page);
        if (direction != 0) {
            for (int i = 0; i < column.getChildCount(); i++) {
                View child = column.getChildAt(i);
                child.setAlpha(0f);
                child.setTranslationX(forward * dp(32));
                child.setTranslationY(dp(12));
                child.animate().alpha(1f).translationX(0f).translationY(0f).setStartDelay(80 + 45L * i)
                        .setDuration(420).setInterpolator(Motion.EMPHASIZED_DECELERATE).start();
            }
        } else if (scroll > 0) {
            int y = scroll;
            page.post(() -> page.scrollTo(0, y));
        }

        TransitionManager.endTransitions(mDots);
        if (direction != 0) {
            TransitionManager.beginDelayedTransition(mDots,
                    new ChangeBounds().setDuration(300).setInterpolator(Motion.EMPHASIZED));
        }
        for (int i = 0; i < PAGES; i++) {
            View dot = mDots.getChildAt(i);
            dot.getLayoutParams().width = dp(i == mPage ? 22 : 7);
            dot.setBackground(round(color(i <= mPage ? R.color.meetube_accent : R.color.mobile_color_track), 4));
            dot.requestLayout();
        }
        mDots.setContentDescription(getString(R.string.setup_step, mPage + 1, PAGES));

        mBack.setVisibility(mPage == 0 && mFirst ? View.INVISIBLE : View.VISIBLE);
        mSkip.setVisibility(mPage == PAGES - 1 ? View.INVISIBLE : View.VISIBLE);
        mNext.setText(mPage == 0 ? R.string.setup_start : mPage < PAGES - 1 ? R.string.setup_next
                : mFirst ? R.string.setup_finish : R.string.setup_done);
        ViewGroup.MarginLayoutParams nextParams = (ViewGroup.MarginLayoutParams) mNext.getLayoutParams();
        nextParams.setMarginStart(side);
        nextParams.setMarginEnd(side);
        mNext.setLayoutParams(nextParams);

        float width = Math.min(getResources().getDisplayMetrics().widthPixels, dp(MAX_WIDTH_DP));
        drift(mLightA, LIGHTS[mPage][0] * width, LIGHTS[mPage][1] * width, direction != 0);
        drift(mLightB, LIGHTS[mPage][2] * width, LIGHTS[mPage][3] * width, direction != 0);
    }

    private static void drift(View light, float x, float y, boolean animate) {
        light.animate().cancel();
        if (animate) {
            light.animate().translationX(x).translationY(y).setDuration(900).setInterpolator(Motion.EMPHASIZED).start();
        } else {
            light.setTranslationX(x);
            light.setTranslationY(y);
        }
    }

    private void lights() {
        int accent = Accent.index(this);
        light(mLightA, Accent.START[accent]);
        light(mLightB, Accent.END[accent]);
    }

    /** A soft round light in {@code color}: a gradient, not a blur, so it costs nothing on a slow phone. */
    private void light(View view, int color) {
        int size = Math.min(getResources().getDisplayMetrics().widthPixels, dp(MAX_WIDTH_DP));
        view.getLayoutParams().width = size;
        view.getLayoutParams().height = size;
        GradientDrawable glow = new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientRadius(size / 2f);
        int alpha = ThemeMode.isLight(this) ? 0x33 : 0x4D;
        glow.setColors(new int[] {ColorUtils.setAlphaComponent(color, alpha),
                ColorUtils.setAlphaComponent(color, alpha / 3), ColorUtils.setAlphaComponent(color, 0)});
        view.setBackground(glow);
        view.requestLayout();
    }

    // ---------------------------------------------------------------------------------------------
    // The pages
    // ---------------------------------------------------------------------------------------------

    /** Fills {@code column} with the current page; returns its title. */
    @StringRes
    private int fill(LinearLayout column) {
        switch (mPage) {
            case 0: return welcome(column);
            case 1: return performance(column);
            case 2: return look(column);
            case 3: return watching(column);
            case 4: return music(column);
            default: return account(column);
        }
    }

    private int welcome(LinearLayout column) {
        column.setGravity(Gravity.CENTER);
        ImageView logo = new ImageView(this);
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        Drawable mark = ContextCompat.getDrawable(this, R.drawable.avd_splash_glass);
        logo.setImageDrawable(mark);
        // Smaller on a short screen, so the title shows without scrolling.
        int size = dp(Math.max(96, Math.min(220, Math.round(getResources().getConfiguration().screenHeightDp * 0.27f))));
        column.addView(logo, new LinearLayout.LayoutParams(size, size));
        if (mark instanceof Animatable) {
            logo.postDelayed(((Animatable) mark)::start, 150);
        }
        heading(column, R.string.setup_welcome_title, R.string.setup_welcome_text, Gravity.CENTER_HORIZONTAL);

        LinearLayout card = card(column);
        row(card, R.drawable.ic_effects_sparkle, getString(R.string.setup_perf_title), getString(R.string.setup_welcome_perf));
        row(card, R.drawable.ic_settings_customize, getString(R.string.setup_look_title), getString(R.string.setup_welcome_look));
        row(card, R.drawable.ic_settings_playback, getString(R.string.setup_watch_title), getString(R.string.setup_welcome_watch));
        return R.string.setup_welcome_title;
    }

    private int performance(LinearLayout column) {
        heading(column, R.string.setup_perf_title, R.string.setup_perf_text, Gravity.START);

        LinearLayout specs = card(column);
        specs.setOrientation(LinearLayout.HORIZONTAL);
        specs.setPadding(dp(8), dp(16), dp(8), dp(16));
        spec(specs, getString(R.string.setup_spec_gb, ramGb()), R.string.setup_spec_memory);
        long khz = NavLens.maxCpuKhz();
        if (khz > 0) { // some phones keep it to themselves
            spec(specs, getString(R.string.setup_spec_ghz, String.format(Locale.getDefault(), "%.1f", khz / 1e6)),
                    R.string.setup_spec_speed);
        }
        spec(specs, String.format(Locale.getDefault(), "%d", Runtime.getRuntime().availableProcessors()), R.string.setup_spec_cores);
        spec(specs, getString(R.string.setup_spec_hz, HighRefresh.topRate(this)), R.string.setup_spec_display);

        int[] tiers = {EffectsTier.FULL, EffectsTier.BALANCED, EffectsTier.LIGHT};
        int[] texts = {R.string.setup_tier_full_text, R.string.setup_tier_balanced_text, R.string.setup_tier_light_text};
        int[] pictures = {Tiles.FX_GLASS, Tiles.FX_FROST, Tiles.SOLID};
        View[] cards = new View[tiers.length];
        for (int i = 0; i < tiers.length; i++) {
            int tier = tiers[i];
            LinearLayout card = card(column);
            View row = row(card, 0, getString(EffectsTier.name(tier)), getString(texts[i]));
            Tiles.preview(row.findViewById(R.id.settings_row_icon), pictures[i], tier == mTier);
            ImageView check = row.findViewById(R.id.settings_row_chevron);
            check.setImageResource(R.drawable.ic_mobile_check);
            check.setImageTintList(ColorStateList.valueOf(color(R.color.meetube_accent)));
            check.setAlpha(1f);
            if (tier == EffectsTier.recommended(this)) {
                TextView badge = text(R.string.setup_recommended, 12, R.color.meetube_accent);
                badge.setTypeface(AppFont.medium(this));
                ((ViewGroup) row.findViewById(R.id.settings_row_title).getParent()).addView(badge, 0);
            }
            cards[i] = card;
            row.setOnClickListener(v -> {
                mTierPicked = true;
                if (mTier == tier) {
                    return;
                }
                Haptics.click(v);
                for (int j = 0; j < tiers.length; j++) {
                    if (tiers[j] == mTier || tiers[j] == tier) {
                        Tiles.flip(cards[j].findViewById(R.id.settings_row_icon), tiers[j] == tier);
                        cards[j].findViewById(R.id.settings_row_icon).setAlpha(tiers[j] == tier ? 1f : 0.55f);
                    }
                }
                mTier = tier;
                select(cards, tiers);
            });
        }
        select(cards, tiers);
        note(column, R.string.setup_perf_note);
        return R.string.setup_perf_title;
    }

    private void select(View[] cards, int[] tiers) {
        int accent = color(R.color.meetube_accent);
        for (int i = 0; i < cards.length; i++) {
            boolean on = tiers[i] == mTier;
            GradientDrawable background = round(on ? ColorUtils.compositeColors(ColorUtils.setAlphaComponent(accent, 0x1F),
                    color(R.color.mobile_color_card)) : color(R.color.mobile_color_card), 20);
            background.setStroke(dp(on ? 2 : 1), on ? accent : color(R.color.mobile_color_divider));
            cards[i].setBackground(background);
            View row = ((ViewGroup) cards[i]).getChildAt(0);
            row.setSelected(on); // read out as "selected"
            row.findViewById(R.id.settings_row_chevron).setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        }
    }

    private int look(LinearLayout column) {
        heading(column, R.string.setup_look_title, R.string.setup_look_text, Gravity.START);

        // The very rows Settings > Customize has. A new theme draws this screen again, on this page.
        settingsRow(column, Tiles.of(SettingsRow.<Integer>choice(getString(R.string.mobile_theme))
                .option(getString(R.string.mobile_theme_system), ThemeMode.SYSTEM)
                .option(getString(R.string.mobile_theme_light), ThemeMode.LIGHT)
                .option(getString(R.string.mobile_theme_dark), ThemeMode.DARK)
                .bind(ThemeMode::get, mode -> ThemeMode.set(this, mode)),
                132, Tiles.THEME_SYSTEM, Tiles.THEME_LIGHT, Tiles.THEME_DARK));

        LinearLayout accents = card(column);
        LinearLayout inner = Tiles.column(this);
        Tiles.heading(inner, getString(R.string.mobile_settings_accent));
        GridLayout swatches = new GridLayout(this);
        swatches.setColumnCount(4);
        for (int i = 0; i < Accent.CUSTOM; i++) {
            GridLayout.LayoutParams params = new GridLayout.LayoutParams(GridLayout.spec(i / 4), GridLayout.spec(i % 4, 1f));
            params.width = 0;
            params.topMargin = dp(12);
            swatches.addView(swatch(i), params);
        }
        inner.addView(swatches, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        accents.addView(inner);

        settingsRow(column, Tiles.toggle(SettingsRow.toggle(getString(R.string.mobile_settings_youtube_mode),
                getString(R.string.mobile_settings_youtube_mode_summary),
                () -> YouTubeMode.isOn(this), on -> YouTubeMode.setOn(this, on)), Tiles.YOUTUBE_MODE));
        return R.string.setup_look_title;
    }

    private View swatch(int index) {
        boolean on = Accent.index(this) == index;
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setContentDescription(getString(Accent.NAMES[index]));
        cell.setSelected(on);

        FrameLayout ring = new FrameLayout(this);
        if (on) {
            GradientDrawable outline = new GradientDrawable();
            outline.setShape(GradientDrawable.OVAL);
            outline.setStroke(dp(2), color(R.color.mobile_color_on_surface));
            ring.setBackground(outline);
        }
        ImageView dot = new ImageView(this);
        GradientDrawable fill = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {Accent.START[index], Accent.END[index]});
        fill.setShape(GradientDrawable.OVAL);
        fill.setStroke(dp(1), color(R.color.mobile_color_divider)); // Pearl on a white page
        dot.setBackground(fill);
        if (on) {
            dot.setImageResource(R.drawable.ic_mobile_check);
            boolean pale = ColorUtils.calculateLuminance(Accent.START[index]) > 0.5;
            dot.setImageTintList(ColorStateList.valueOf(pale ? 0xFF000000 : 0xFFFFFFFF));
            dot.setPadding(dp(10), dp(10), dp(10), dp(10));
        }
        ring.addView(dot, new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER));
        cell.addView(ring, new LinearLayout.LayoutParams(dp(50), dp(50)));

        TextView name = text(Accent.NAMES[index], 12, on ? R.color.mobile_color_on_surface : R.color.mobile_color_on_surface_secondary);
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(2);
        cell.addView(name);
        cell.setOnClickListener(v -> {
            if (Accent.index(this) != index) {
                Haptics.click(v);
                Accent.set(this, index);
                recreate(); // the accent is in the theme; this screen comes back on this page
            }
        });
        return cell;
    }

    private int watching(LinearLayout column) {
        heading(column, R.string.setup_watch_title, R.string.setup_watch_text, Gravity.START);

        SponsorBlockData sponsor = SponsorBlockData.instance(this);
        LinearLayout card = card(column);
        toggle(card, R.drawable.ic_settings_sponsorblock, getString(R.string.content_block_provider),
                getString(R.string.mobile_settings_sponsorblock_summary),
                sponsor::isSponsorBlockEnabled, sponsor::setSponsorBlockEnabled);
        toggle(card, R.drawable.ic_nav_shorts_outline, getString(R.string.setup_shorts), getString(R.string.setup_shorts_text),
                () -> !ShortsFilter.off(this), on -> ShortsFilter.setOff(this, !on));

        card = card(column);
        toggle(card, R.drawable.ic_player_headphones, getString(R.string.mobile_settings_background_play),
                getString(R.string.setup_background_text),
                () -> PlayerPages.backgroundPlay(this), on -> PlayerPages.setBackgroundPlay(this, on));
        toggle(card, R.drawable.ic_player_pip, getString(R.string.mobile_settings_auto_pip),
                getString(R.string.mobile_settings_auto_pip_summary),
                () -> MiniPip.isAutoEnabled(this), on -> MiniPip.setAutoEnabled(this, on));
        return R.string.setup_watch_title;
    }

    /** MeeTune's player: how much it shows, then its style. */
    private int music(LinearLayout column) {
        heading(column, R.string.setup_music_title, R.string.setup_music_text, Gravity.START);

        LinearLayout inner = Tiles.column(this);
        Tiles.heading(inner, getString(R.string.meetune_cust_player_shows));
        TextView about = text(R.string.setup_player_custom, 13, R.color.mobile_color_on_surface_secondary);
        java.util.function.IntConsumer say = preset ->
                about.setText(preset < 0 ? R.string.setup_player_custom : MeeTunePlayerSetup.PRESET_TEXTS[preset]);
        Drawable[] presets = new Drawable[MeeTunePlayerSetup.PRESETS.length];
        for (int i = 0; i < presets.length; i++) {
            presets[i] = MeeTunePlayerSetup.presetPicture(this, i);
        }
        int now = mPreset >= 0 ? mPreset : MeeTunePlayerSetup.preset(this);
        say.accept(now);
        pictures(inner, MeeTunePlayerSetup.PRESETS, presets, 196, now, preset -> {
            mPreset = preset;
            say.accept(preset);
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(12);
        inner.addView(about, params);
        card(column).addView(inner);

        inner = Tiles.column(this);
        Tiles.heading(inner, getString(R.string.meetune_player_style));
        Drawable[] styles = new Drawable[MeeTunePlayerSetup.styles().length];
        for (int i = 0; i < styles.length; i++) {
            styles[i] = MeeTunePlayerSetup.stylePicture(this, i);
        }
        pictures(inner, MeeTunePlayerSetup.styles(), styles, 150,
                mStyle >= 0 ? mStyle : MeeTune.playerStyle(this), style -> mStyle = style);
        card(column).addView(inner);
        note(column, R.string.setup_music_note);
        return R.string.setup_music_title;
    }

    /** A row of pictures sharing the width, {@code picked} ringed (-1 for none); a tap moves the ring. */
    private void pictures(LinearLayout parent, int[] labels, Drawable[] pictures, int heightDp, int picked,
                          java.util.function.IntConsumer pick) {
        LinearLayout strip = new LinearLayout(this);
        strip.setClipChildren(false); // room for the tap's nudge
        parent.setClipChildren(false);
        parent.setClipToPadding(false);
        int[] now = {picked};
        for (int i = 0; i < labels.length; i++) {
            int index = i;
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setClipChildren(false);
            tile.setContentDescription(getString(labels[i]));
            ImageView picture = new ImageView(this);
            picture.setImageDrawable(pictures[i]);
            picture.setPadding(dp(6), dp(8), dp(6), dp(8));
            tile.addView(picture, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp)));
            TextView label = text(labels[i], 12, R.color.mobile_color_on_surface_secondary);
            label.setGravity(Gravity.CENTER_HORIZONTAL);
            label.setPadding(0, dp(6), 0, 0);
            tile.addView(label);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            params.setMarginStart(i == 0 ? 0 : dp(8));
            strip.addView(tile, params);
            tile.setOnClickListener(v -> {
                Motion.nudge(picture); // a full pop swells over the name and the next picture
                if (now[0] == index) {
                    Haptics.tick(v);
                    return;
                }
                Haptics.click(v);
                now[0] = index;
                ring(strip, index);
                pick.accept(index);
            });
        }
        ring(strip, picked);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(12);
        parent.addView(strip, params);
    }

    private void ring(LinearLayout strip, int picked) {
        int accent = color(R.color.meetube_accent);
        for (int i = 0; i < strip.getChildCount(); i++) {
            boolean on = i == picked;
            ViewGroup tile = (ViewGroup) strip.getChildAt(i);
            GradientDrawable frame = round(on ? ColorUtils.setAlphaComponent(accent, 0x1F) : 0, 16);
            frame.setStroke(dp(on ? 2 : 1), on ? accent : color(R.color.mobile_color_divider));
            tile.getChildAt(0).setBackground(frame);
            ((TextView) tile.getChildAt(1)).setTextColor(on ? accent : color(R.color.mobile_color_on_surface_secondary));
            tile.setSelected(on);
        }
    }

    private int account(LinearLayout column) {
        heading(column, R.string.setup_account_title, R.string.setup_account_text, Gravity.START);

        LinearLayout card = card(column);
        boolean signed = YouTubeSignInService.instance().isSigned();
        action(card, R.drawable.ic_mobile_account, getString(R.string.mobile_signin_title),
                getString(signed ? R.string.setup_signed_in : R.string.setup_sign_in_text), signed,
                () -> YTSignInPresenter.instance(this).start());

        card = card(column);
        if (Build.VERSION.SDK_INT >= 33) {
            boolean allowed = checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
            action(card, R.drawable.ic_menu_bell, getString(R.string.setup_notifications),
                    getString(R.string.setup_notifications_text), allowed, this::askNotifications);
        }
        boolean exempt = BackgroundPlay.isExempt(this);
        action(card, R.drawable.ic_settings_battery, getString(R.string.mobile_settings_screen_off),
                getString(exempt ? R.string.mobile_settings_screen_off_on : R.string.mobile_settings_screen_off_off),
                exempt, () -> BackgroundPlay.request(this));
        action(card, R.drawable.ic_settings_general, getString(R.string.mobile_settings_links), AppPages.linksState(this),
                false, () -> AppPages.openLinkSettings(this));
        note(column, R.string.setup_account_note);
        return R.string.setup_account_title;
    }

    @androidx.annotation.RequiresApi(33)
    private void askNotifications() {
        sAskedNotifications = true;
        mAskedAt = SystemClock.uptimeMillis();
        requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        // A "no" quicker than any finger: Android no longer asks after two denials, its own page still can.
        if (requestCode == REQUEST_NOTIFICATIONS && Build.VERSION.SDK_INT >= 33 && results.length > 0
                && results[0] != PackageManager.PERMISSION_GRANTED && SystemClock.uptimeMillis() - mAskedAt < 400) {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }
    }

    /** The memory on the box: Android reports less, as the system keeps some for itself. */
    private int ramGb() {
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(memory);
        long bytes = Build.VERSION.SDK_INT >= 34 && memory.advertisedMem > 0 ? memory.advertisedMem : memory.totalMem;
        int gb = (int) Math.ceil(bytes / (double) (1L << 30));
        return gb > 4 && gb % 2 != 0 ? gb + 1 : gb; // phones come with 6, 8, 12 or 16
    }

    // ---------------------------------------------------------------------------------------------
    // Pieces
    // ---------------------------------------------------------------------------------------------

    private void heading(LinearLayout column, @StringRes int title, @StringRes int text, int gravity) {
        TextView big = text(title, 30, R.color.mobile_color_on_surface);
        big.setTypeface(AppFont.bold(this));
        big.setGravity(gravity);
        ViewCompat.setAccessibilityHeading(big, true);
        column.addView(big, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView small = text(text, 15, R.color.mobile_color_on_surface_secondary);
        small.setGravity(gravity);
        small.setLineSpacing(0, 1.15f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(8);
        params.bottomMargin = dp(8);
        column.addView(small, params);
    }

    private void note(LinearLayout column, @StringRes int text) {
        TextView note = text(text, 13, R.color.mobile_color_on_surface_secondary);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(dp(4), dp(14), dp(4), 0);
        column.addView(note, params);
    }

    /** A rounded card at the foot of {@code column}. */
    private LinearLayout card(LinearLayout column) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable background = round(color(R.color.mobile_color_card), 20);
        background.setStroke(dp(1), color(R.color.mobile_color_divider));
        card.setBackground(background);
        card.setClipToOutline(true); // the ripple keeps to the corners
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(12);
        column.addView(card, params);
        return card;
    }

    private void settingsRow(LinearLayout column, SettingsRow row) {
        LinearLayout card = card(column);
        View view = row.custom.create(card, tapped -> { });
        card.addView(view);
        View button = view.findViewById(R.id.settings_row_switch);
        if (button != null) {
            tuck(view, button);
            view.setPaddingRelative(view.getPaddingStart(), dp(8), view.getPaddingEnd(), dp(8)); // off the card's edges
        }
    }

    /** The switch's track to the row's inset: its box keeps 22dp each side for a lens a row's tap never shows. */
    private void tuck(View row, View button) {
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) button.getLayoutParams();
        params.setMarginStart(dp(16 - 22));
        params.setMarginEnd(-dp(22));
        button.setLayoutParams(params);
        ((ViewGroup) row).setClipToPadding(false);
    }

    /** A Settings row with its icon, title and summary, tapped or not. */
    private View row(LinearLayout card, @DrawableRes int icon, CharSequence title, CharSequence summary) {
        View row = getLayoutInflater().inflate(R.layout.item_mobile_settings_row, card, false);
        ImageView image = row.findViewById(R.id.settings_row_icon);
        if (icon != 0) {
            image.setImageResource(icon);
            image.setVisibility(View.VISIBLE);
        }
        ((TextView) row.findViewById(R.id.settings_row_title)).setText(title);
        TextView text = row.findViewById(R.id.settings_row_summary);
        text.setText(summary);
        text.setVisibility(View.VISIBLE);
        card.addView(row);
        return row;
    }

    private void toggle(LinearLayout card, @DrawableRes int icon, CharSequence title, CharSequence summary,
                        BooleanSupplier checked, SettingsRow.Toggle toggle) {
        View row = row(card, icon, title, summary);
        CompoundButton button = row.findViewById(R.id.settings_row_switch);
        button.setVisibility(View.VISIBLE);
        button.setChecked(checked.getAsBoolean());
        tuck(row, button);
        row.setContentDescription(title + ", " + summary);
        row.setAccessibilityDelegate(SettingsAdapter.SwitchRole.INSTANCE);
        row.setOnClickListener(v -> {
            Haptics.click(v);
            boolean on = !checked.getAsBoolean();
            button.setChecked(on);
            toggle.set(on);
        });
    }

    /** A row that opens something, or a check once it is {@code done}. */
    private void action(LinearLayout card, @DrawableRes int icon, CharSequence title, CharSequence summary,
                        boolean done, Runnable open) {
        View row = row(card, icon, title, summary);
        ImageView end = row.findViewById(R.id.settings_row_chevron);
        end.setVisibility(View.VISIBLE);
        if (done) {
            end.setImageResource(R.drawable.ic_mobile_check);
            end.setImageTintList(ColorStateList.valueOf(color(R.color.meetube_accent)));
            end.setAlpha(1f);
            ViewCompat.setStateDescription(row, getString(R.string.setup_done));
        } else {
            row.setOnClickListener(v -> open.run());
        }
    }

    private void spec(LinearLayout specs, CharSequence value, @StringRes int label) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView big = text(label, 17, R.color.mobile_color_on_surface);
        big.setText(value);
        big.setTypeface(AppFont.bold(this));
        big.setGravity(Gravity.CENTER); // large text wraps the unit under the number
        cell.addView(big);
        TextView small = text(label, 12, R.color.mobile_color_on_surface_secondary);
        small.setGravity(Gravity.CENTER);
        cell.addView(small);
        specs.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }

    private TextView text(@StringRes int text, int sp, int color) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color(color));
        return view;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(radiusDp));
        shape.setColor(color);
        return shape;
    }

    private int color(int res) {
        return ContextCompat.getColor(this, res);
    }

    private int dp(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }
}
