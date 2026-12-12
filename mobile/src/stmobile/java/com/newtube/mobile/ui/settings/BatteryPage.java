package com.newtube.mobile.ui.settings;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.browse.HomePreview;
import com.newtube.mobile.ui.common.BatterySaver;
import com.newtube.mobile.ui.common.Glass;
import com.newtube.mobile.ui.common.HighRefresh;
import com.newtube.mobile.ui.common.HomeEffect;
import com.newtube.mobile.ui.common.RgbGlow;
import com.newtube.mobile.ui.common.UsageStats;
import com.newtube.mobile.ui.playback.AmbientGlow;

import java.util.ArrayList;
import java.util.List;

/**
 * MEETUBE(battery): Settings > Battery Saver. What playing cost the battery (today, the last 7 days, per
 * hour), the settings that cost the most and are on now, each one switch away, and what the phone's
 * Battery Saver does to the effects (issue #93).
 */
final class BatteryPage {
    private BatteryPage() {
    }

    static SettingsPages.Page page(Context context) {
        String title = context.getString(R.string.mobile_settings_battery);
        List<SettingsRow> rows = new ArrayList<>();
        UsageStats.flush();
        rows.add(SettingsRow.custom(title, (parent, page) -> card(parent.getContext())));
        rows.add(SettingsRow.note(context.getString(R.string.mobile_battery_stats_note)));

        rows.add(SettingsRow.header(context.getString(R.string.mobile_battery_suggest_header)));
        List<SettingsRow> heavy = suggestions(context);
        if (heavy.isEmpty()) {
            rows.add(SettingsRow.note(context.getString(R.string.mobile_battery_suggest_none)));
        } else {
            rows.addAll(heavy);
            rows.add(SettingsRow.action(R.drawable.ic_settings_battery, context.getString(R.string.mobile_battery_suggest_all),
                    null, page -> {
                        for (SettingsRow row : heavy) row.toggle.set(false);
                        page.rebuild();
                    }));
        }

        rows.add(SettingsRow.header(context.getString(R.string.mobile_battery_effects_header)));
        rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_battery_manual),
                context.getString(R.string.mobile_settings_battery_manual_summary),
                () -> BatterySaver.isManual(context), on -> BatterySaver.setManual(context, on)));
        rows.add(SettingsRow.<Integer>choice(context.getString(R.string.mobile_settings_battery_when))
                .option(context.getString(R.string.mobile_settings_battery_light),
                        context.getString(R.string.mobile_settings_battery_light_desc), BatterySaver.LIGHT)
                .option(context.getString(R.string.mobile_settings_battery_keep),
                        context.getString(R.string.mobile_settings_battery_keep_desc), BatterySaver.KEEP)
                .bind(() -> BatterySaver.mode(context), mode -> BatterySaver.setMode(context, mode)));
        rows.add(SettingsRow.note(context.getString(R.string.mobile_settings_battery_note)));
        return new SettingsPages.Page(title, rows);
    }

    /**
     * The battery-heavy settings that are on when the page opens, as switches. Turned back on, a
     * setting with several values gets the one it had. ponytail: video quality is left out, its
     * presets need the Quality page's own rules; add it if 4K on a phone screen shows up in reports.
     */
    private static List<SettingsRow> suggestions(Context context) {
        List<SettingsRow> rows = new ArrayList<>();
        if (HighRefresh.isEnabled(context)) {
            rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_high_refresh),
                    context.getString(R.string.mobile_battery_suggest_refresh, HighRefresh.topRate(context)),
                    () -> HighRefresh.isEnabled(context), on -> HighRefresh.setEnabled(context, on)));
        }
        boolean ambient = AmbientGlow.isOn(context);
        boolean ambientShorts = AmbientGlow.isOnShorts(context);
        if (ambient || ambientShorts) {
            rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_ambient),
                    context.getString(R.string.mobile_battery_suggest_ambient),
                    () -> AmbientGlow.isOn(context) || AmbientGlow.isOnShorts(context), on -> {
                        AmbientGlow.setOn(context, on && ambient);
                        AmbientGlow.setOnShorts(context, on && ambientShorts);
                    }));
        }
        int homeAutoplay = HomePreview.mode(context);
        if (homeAutoplay != HomePreview.OFF) {
            rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_home_autoplay),
                    context.getString(R.string.mobile_battery_suggest_autoplay),
                    () -> HomePreview.mode(context) != HomePreview.OFF,
                    on -> HomePreview.setMode(context, on ? homeAutoplay : HomePreview.OFF)));
        }
        int feedAutoplay = HomePreview.feedMode(context);
        if (feedAutoplay != HomePreview.OFF) {
            rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_feed_autoplay),
                    context.getString(R.string.mobile_battery_suggest_autoplay),
                    () -> HomePreview.feedMode(context) != HomePreview.OFF,
                    on -> HomePreview.setFeedMode(context, on ? feedAutoplay : HomePreview.OFF)));
        }
        int effect = HomeEffect.get(context);
        if (effect != HomeEffect.OFF) {
            rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_home_effect),
                    context.getString(R.string.mobile_battery_suggest_effect),
                    () -> HomeEffect.get(context) != HomeEffect.OFF,
                    on -> HomeEffect.set(context, on ? effect : HomeEffect.OFF)));
        }
        if (Glass.isLiquid(context)) {
            rows.add(SettingsRow.toggle(context.getString(R.string.mobile_settings_liquid_glass),
                    context.getString(R.string.mobile_settings_liquid_glass_summary),
                    () -> Glass.isLiquid(context), on -> Glass.setLiquid(context, on)).needsRestart());
        }
        if (RgbGlow.isRgb(context)) {
            rows.add(SettingsRow.toggle(context.getString(R.string.mobile_battery_rgb),
                    context.getString(R.string.mobile_battery_suggest_rgb),
                    () -> RgbGlow.isRgb(context), on -> RgbGlow.setRgb(context, on)));
        }
        return rows;
    }

    private static View card(Context context) {
        LinearLayout root = Tiles.column(context);
        Tiles.heading(root, context.getString(R.string.mobile_battery_stats_heading));
        long weekMs = 0;
        long weekPercent = 0;
        long weekUnplugged = 0;
        for (int day = 0; day < 7; day++) {
            weekMs += playedMs(day);
            weekPercent += UsageStats.batteryPercent(day);
            weekUnplugged += UsageStats.unpluggedMs(day);
        }
        StoragePage.line(root, context.getString(R.string.mobile_stats_today), 12)[1].setText(context.getString(
                R.string.mobile_battery_stats_value, UsageStats.duration(playedMs(0)), UsageStats.batteryPercent(0)));
        StoragePage.line(root, context.getString(R.string.mobile_battery_stats_week), 8)[1].setText(context.getString(
                R.string.mobile_battery_stats_value, UsageStats.duration(weekMs), weekPercent));
        // Under 15 minutes on battery, one whole percent more or less swings the rate too far to show.
        StoragePage.line(root, context.getString(R.string.mobile_battery_stats_rate), 8)[1].setText(
                weekUnplugged < 15 * 60_000 ? context.getString(R.string.mobile_battery_stats_rate_none)
                        : context.getString(R.string.mobile_battery_stats_rate_value,
                        Math.round(weekPercent * 3_600_000d / weekUnplugged)));
        return root;
    }

    /** MeeTube videos and MeeTune songs both: the battery line counts all playback. */
    private static long playedMs(int daysAgo) {
        return UsageStats.watchMs(daysAgo) + UsageStats.listenMs(daysAgo);
    }
}
