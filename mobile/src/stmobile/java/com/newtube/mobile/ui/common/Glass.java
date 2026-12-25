package com.newtube.mobile.ui.common;

import android.view.View;

/** MEETUBE(glass): wires a {@link GlassView} to the {@link GlassSource} it frosts. */
public final class Glass {
    private static final String PREFS = "meetube_app";
    private static final String KEY_LIQUID = "liquid_glass";
    private static final String KEY_PLAYER_FROST = "player_frost"; // before Player buttons: read once, as its default
    private static final String KEY_PLAYER_BUTTONS = "player_buttons";

    private static final String KEY_SOLID = "solid_ui";
    /** What a see-through dark tint is laid on to make it solid: a shade off black, so a pill still shows on a black page. */
    private static final int DARK_GROUND = 0xFF2A2A2E;
    private static boolean sSolid;
    private static final String KEY_BLUR = "glass_blur";
    private static boolean sBlur = true;

    private Glass() {
    }

    /** MEETUBE(issue #740): Settings > Disable transparency, as it was when the app started. */
    public static boolean isSolid() {
        return sSolid;
    }

    /** The switch itself; it takes a restart. */
    public static boolean solidPref(android.content.Context context) {
        return context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getBoolean(KEY_SOLID, false);
    }

    public static void setSolidPref(android.content.Context context, boolean on) {
        // commit: the restart kills the process
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean(KEY_SOLID, on).commit();
    }

    /** Once, at app start: every screen of one run then looks the same. */
    public static void loadSolid(android.content.Context context) {
        sSolid = solidPref(context);
        sBlur = isBlur(context);
    }

    /**
     * MEETUBE(setup): the live blur behind the bars and buttons. Off, glass is a plain tint and nothing
     * samples the page, the biggest saving on a slow phone; animations stay, unlike in Lite mode.
     */
    public static boolean isBlur(android.content.Context context) {
        return context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getBoolean(KEY_BLUR, true);
    }

    public static void setBlur(android.content.Context context, boolean on) {
        sBlur = on;
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean(KEY_BLUR, on).apply();
    }

    static void applyTo(android.content.res.Resources.Theme theme) {
        if (sSolid) {
            theme.applyStyle(com.liskovsoft.smartyoutubetv2.tv.R.style.ThemeOverlay_MeeTube_Solid, true);
        }
    }

    /** No blur anywhere: Lite mode, blur off, or transparency disabled. Nothing then samples the page. */
    static boolean flat() {
        return sSolid || !sBlur || BatterySaver.lite();
    }

    /** {@code tint} as given, or fully opaque with transparency disabled. */
    public static int solid(android.content.Context context, int tint) {
        if (!sSolid || tint >>> 24 == 0) {
            return tint; // nothing drawn stays nothing
        }
        return opaque(context, tint);
    }

    /** {@code tint} laid on a ground, nothing showing through: also a sheet's surface with the blur off. */
    static int opaque(android.content.Context context, int tint) {
        boolean light = androidx.core.graphics.ColorUtils.calculateLuminance(tint | 0xFF000000) > 0.5;
        int alpha = tint >>> 24;
        // The light theme's own tints are strong white or a thin shade of black; a thin white or a
        // strong black there belongs to something always dark (a video, MeeTune's player).
        boolean onDark = !ThemeMode.isLight(context) || (light ? alpha < 0x50 : alpha >= 0x40);
        return solidOver(tint, onDark ? DARK_GROUND : 0xFFFFFFFF);
    }

    /** The same on a surface that is dark in both themes, whatever the tint. */
    public static int solidOnDark(int tint) {
        return sSolid && tint >>> 24 != 0 ? solidOver(tint, DARK_GROUND) : tint;
    }

    private static int solidOver(int tint, int ground) {
        return androidx.core.graphics.ColorUtils.compositeColors(tint, ground);
    }

    /** The Liquid glass setting: off, every glass is a plain frosted blur (no lens, light or grain). */
    public static boolean isLiquid(android.content.Context context) {
        return !flat() // MEETUBE(issue #93)
                && context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getBoolean(KEY_LIQUID, true);
    }

    public static void setLiquid(android.content.Context context, boolean on) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean(KEY_LIQUID, on).apply();
    }

    /** The Player buttons setting's two looks for the controls over a video (and a short's). */
    public static final int BUTTONS_SEE_THROUGH = 0;
    /** Every disc re-blurs the video under it each frame. */
    public static final int BUTTONS_FROSTED = 1;
    /** The old third look, no discs: now the Glass circles switches, off (a saved Minimal turns them off). */
    private static final int OLD_MINIMAL = 2;

    /** See-through tinted discs by default; the old Frosted player buttons switch carries over. */
    public static int playerButtons(android.content.Context context) {
        android.content.SharedPreferences prefs = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE);
        int style = prefs.getInt(KEY_PLAYER_BUTTONS,
                prefs.getBoolean(KEY_PLAYER_FROST, false) ? BUTTONS_FROSTED : BUTTONS_SEE_THROUGH);
        if (style == OLD_MINIMAL) {
            return BUTTONS_SEE_THROUGH;
        }
        return style == BUTTONS_FROSTED && flat() ? BUTTONS_SEE_THROUGH : style; // MEETUBE(issue #93)
    }

    public static void setPlayerButtons(android.content.Context context, int style) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putInt(KEY_PLAYER_BUTTONS, style).apply();
    }

    /** Settings > Player buttons: the Shorts buttons on their glass discs (on), or bare icons. */
    public static boolean shortsBubbles(android.content.Context context) {
        return context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getBoolean("shorts_bubbles", !wasMinimal(context));
    }

    /** The same for the video player's controls, normal and full screen (read when a video opens). */
    public static boolean playerBubbles(android.content.Context context) {
        return context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getBoolean("player_bubbles", !wasMinimal(context));
    }

    private static boolean wasMinimal(android.content.Context context) {
        return context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getInt(KEY_PLAYER_BUTTONS, -1) == OLD_MINIMAL;
    }

    public static void setPlayerBubbles(android.content.Context context, boolean on) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean("player_bubbles", on).apply();
    }

    /**
     * One button's glass circle ({@code id}: its layout id's name), set in Settings > Player buttons;
     * unset, its player's switch above. The lock and its locked twin share one.
     */
    public static boolean buttonBubble(android.content.Context context, String id) {
        if ("mobile_player_unlock".equals(id)) {
            id = "mobile_player_lock";
        }
        return context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getBoolean("bubble_" + id,
                id.startsWith("mobile_shorts_") ? shortsBubbles(context) : playerBubbles(context));
    }

    public static void setButtonBubble(android.content.Context context, String id, boolean on) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean("bubble_" + id, on).apply();
    }

    /** Every button of the Shorts or the video player to {@code on}: the switch, with each button's own pick dropped. */
    public static void setAllBubbles(android.content.Context context, boolean shorts, boolean on) {
        android.content.SharedPreferences prefs = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE);
        android.content.SharedPreferences.Editor edit = prefs.edit()
                .putBoolean(shorts ? "shorts_bubbles" : "player_bubbles", on);
        String prefix = shorts ? "bubble_mobile_shorts_" : "bubble_mobile_player_";
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith(prefix)) {
                edit.remove(key);
            }
        }
        edit.apply();
    }

    /** MEETUBE(smooth shorts): the Shorts buttons' glass as set now (the all-buttons switch, then each button's own). */
    public static java.util.Map<String, Boolean> shortsGlass(android.content.Context context) {
        java.util.Map<String, Boolean> state = new java.util.HashMap<>();
        state.put("shorts_bubbles", shortsBubbles(context));
        for (java.util.Map.Entry<String, ?> entry
                : context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getAll().entrySet()) {
            if (entry.getKey().startsWith("bubble_mobile_shorts_") && entry.getValue() instanceof Boolean) {
                state.put(entry.getKey(), (Boolean) entry.getValue());
            }
        }
        return state;
    }

    /** Puts back what {@link #shortsGlass} read. */
    public static void setShortsGlass(android.content.Context context, java.util.Map<String, Boolean> state) {
        setAllBubbles(context, true, !Boolean.FALSE.equals(state.get("shorts_bubbles")));
        android.content.SharedPreferences.Editor edit =
                context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit();
        for (java.util.Map.Entry<String, Boolean> entry : state.entrySet()) {
            if (entry.getKey().startsWith("bubble_mobile_shorts_")) {
                edit.putBoolean(entry.getKey(), entry.getValue());
            }
        }
        edit.apply();
    }

    public static void setShortsBubbles(android.content.Context context, boolean on) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean("shorts_bubbles", on).apply();
    }

    /** MEETUBE(glass segmented): Home's topic chips and the search filters, as separate pills or one glass segment. */
    public static final int CHIPS_PILLS = 0;
    public static final int CHIPS_SEGMENT = 1;

    public static int chipStyle(android.content.Context context) {
        // MEETUBE(youtube mode): the track, drawn as YouTube's text tabs, until the user picks a style
        // (issue #287: the pick used to snap back to Segment bubble while YouTube mode was on).
        return context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getInt("chip_style", CHIPS_SEGMENT);
    }

    public static void setChipStyle(android.content.Context context, int style) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putInt("chip_style", style).apply();
    }

    /** Customize: chips that all fit fill their row's width, the same space around each. Off by default. */
    public static boolean chipsSpread(android.content.Context context) {
        return context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getBoolean("chips_spread", false);
    }

    public static void setChipsSpread(android.content.Context context, boolean on) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean("chips_spread", on).apply();
    }

    /** {@link #chipsSpread} for a row of pills, on or off; call it again when the row's chips come and go. */
    public static void spreadChips(android.widget.LinearLayout row) {
        boolean on = chipsSpread(row.getContext());
        if (row.getParent() instanceof android.widget.HorizontalScrollView) {
            ((android.widget.HorizontalScrollView) row.getParent()).setFillViewport(on);
        }
        android.view.View last = null;
        int gap = 0;
        for (int i = 0; i < row.getChildCount(); i++) {
            android.view.View chip = row.getChildAt(i);
            android.widget.LinearLayout.LayoutParams lp = (android.widget.LinearLayout.LayoutParams) chip.getLayoutParams();
            gap = Math.max(gap, lp.getMarginEnd()); // the same after every chip
            lp.weight = on ? 1 : 0;
            if (chip.getVisibility() != android.view.View.GONE) last = chip;
        }
        for (int i = 0; i < row.getChildCount(); i++) { // the last one ends where the row does
            android.view.View chip = row.getChildAt(i);
            android.widget.LinearLayout.LayoutParams lp = (android.widget.LinearLayout.LayoutParams) chip.getLayoutParams();
            lp.setMarginEnd(on && chip == last && i > 0 ? 0 : gap);
            chip.setLayoutParams(lp); // a margin set on its own is not resolved again
        }
    }

    public static boolean isPlayerFrost(android.content.Context context) {
        return playerButtons(context) == BUTTONS_FROSTED;
    }

    /** A top bar's frost tint: the page colour (black, or white in the light theme) at 70%, never washed out. */
    public static int barTint(android.content.Context context) {
        return (androidx.core.content.ContextCompat.getColor(context,
                com.liskovsoft.smartyoutubetv2.tv.R.color.mobile_color_background) & 0xFFFFFF) | 0xB3000000;
    }

    public static void blur(View glass, View source) {
        if (glass instanceof GlassView && source instanceof GlassSource) {
            ((GlassView) glass).setSource((GlassSource) source);
        }
    }
}
