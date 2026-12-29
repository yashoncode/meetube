package com.newtube.mobile.ui.settings;

import android.content.Context;

import androidx.annotation.StringRes;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Glass;
import com.newtube.mobile.ui.common.GlowProgressBar;
import com.newtube.mobile.ui.common.NavLens;
import com.newtube.mobile.ui.playback.AmbientGlow;
import com.newtube.mobile.ui.search.GlowEditText;
import com.newtube.mobile.ui.search.SiriGlow;

/**
 * MEETUBE(setup): how much glass, glow and motion this phone gets, set in one go from its memory,
 * cores and top clock ({@link NavLens#lowEnd}, {@link NavLens#highEnd}). It only writes the switches
 * Settings already has, so each can still be changed on its own afterwards.
 */
public final class EffectsTier {
    static final int LIGHT = 0;
    static final int BALANCED = 1;
    static final int FULL = 2;

    private static final String KEY = "effects_tier";

    private EffectsTier() {
    }

    static int recommended(Context context) {
        return NavLens.lowEnd(context) ? LIGHT : NavLens.highEnd(context) ? FULL : BALANCED;
    }

    /** The one picked in the setup, else the one this phone would be given. */
    static int current(Context context) {
        return context.getSharedPreferences("meetube_app", Context.MODE_PRIVATE).getInt(KEY, recommended(context));
    }

    @StringRes
    static int name(int tier) {
        return tier == FULL ? R.string.setup_tier_full : tier == LIGHT ? R.string.setup_tier_light : R.string.setup_tier_balanced;
    }

    /** MEETUBE(profiles): a new profile never sees the setup, so it gets the look the setup would have proposed. */
    public static void applyRecommended(Context context) {
        apply(context, recommended(context));
    }

    static void apply(Context context, int tier) {
        context.getSharedPreferences("meetube_app", Context.MODE_PRIVATE).edit().putInt(KEY, tier).apply();
        Glass.setBlur(context, tier != LIGHT);
        Glass.setLiquid(context, tier == FULL);
        NavLens.setEnabled(context, tier != LIGHT);
        GlowProgressBar.setEnabled(context, tier != LIGHT);
        SiriGlow.setEnabled(context, tier != LIGHT);
        GlowEditText.setEnabled(context, tier == FULL);
        AmbientGlow.setSpeed(context, tier == FULL ? 2 : 3); // Normal, or Slow: fewer frames sampled
        AmbientGlow.reset(context); // the glow's own default follows the theme
        if (tier == LIGHT) {
            AmbientGlow.setOn(context, false);
        }
        if (tier != FULL) {
            AmbientGlow.setOnShorts(context, false);
        } else if (NavLens.lowEnd(context)) { // off there until asked for, and Full asks
            AmbientGlow.setOnShorts(context, true);
        }
    }
}
