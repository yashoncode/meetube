package com.newtube.mobile.ui.common;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;

import androidx.core.graphics.ColorUtils;

import com.liskovsoft.smartyoutubetv2.tv.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** MEETUBE(themes): every theme can be read, and its table really replaces the app's colours on its side only. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = android.app.Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class LookTest {
    @Test
    public void everyThemeCanBeRead() {
        List<Look> looks = new ArrayList<>(Look.builtIn(true));
        looks.addAll(Look.builtIn(false));
        Set<String> ids = new HashSet<>();
        StringBuilder bad = new StringBuilder();
        for (Look look : looks) {
            assertTrue(look.id, ids.add(look.id));
            int soft = look.colors().get(R.color.mobile_color_on_surface_secondary);
            check(bad, look, "text on page", look.text, look.page, 7);
            check(bad, look, "text on cards", look.text, look.cards, 7);
            check(bad, look, "soft text on cards", soft, look.cards, 4.5);
            check(bad, look, "MeeTune accent", look.colors().get(R.color.meetune_accent), look.page, 4.5);
            if (!"MeeTube".contentEquals(look.name(RuntimeEnvironment.getApplication()))) {
                check(bad, look, "accent on page", look.accent, look.page, 4);
                check(bad, look, "accent on cards", look.accent, look.cards, 3);
            }
        }
        assertEquals("", bad.toString());
    }

    private static void check(StringBuilder bad, Look look, String what, int color, int on, double least) {
        double contrast = ColorUtils.calculateContrast(color, on);
        if (contrast < least) {
            bad.append(String.format("%s: %s %.1f, not %.1f\n", look.id, what, contrast, least));
        }
    }

    @Test
    public void anyColoursStayReadable() {
        for (int page : new int[] {0x000000, 0x777777, 0x808080, 0xFF0000, 0xFFFF00, 0x0000FF, 0xFFFFFF}) {
            Look look = new Look("custom", "", page, page, page, 0xFF0000, Look.NONE);
            assertTrue(ColorUtils.calculateContrast(look.text, look.page) >= 4.5);
            assertTrue(ColorUtils.calculateContrast(look.text, look.cards) >= 3);
        }
    }

    @Test
    public void tableReplacesTheColoursOnItsSide() {
        Look aurora = Look.find(RuntimeEnvironment.getApplication(), "aurora");
        ThemeMode.init(RuntimeEnvironment.getApplication(), false); // dark
        Look.set(RuntimeEnvironment.getApplication(), aurora);
        Activity screen = Robolectric.buildActivity(Activity.class).get();
        Look.attach(screen);

        Resources night = side(screen, Configuration.UI_MODE_NIGHT_YES);
        assertEquals(aurora.page, night.getColor(R.color.mobile_color_background, null));
        assertEquals(aurora.page, night.getColor(R.color.mobile_color_navigation_bar, null));
        assertEquals(aurora.cards, night.getColor(R.color.mobile_color_surface, null));
        assertEquals(0xFF2F80ED, night.getColor(R.color.meetube_speed_mode, null)); // not in the table
        assertEquals(aurora.accent, Accent.key(screen));

        Resources day = side(screen, Configuration.UI_MODE_NIGHT_NO);
        assertEquals(0xFFFFFFFF, day.getColor(R.color.mobile_color_background, null));

        // Another theme reaches a screen that is already open, and the light side beats values-v27.
        Look paper = Look.find(screen, "paper");
        Look.set(screen, paper);
        assertEquals(paper.page, side(screen, Configuration.UI_MODE_NIGHT_NO).getColor(R.color.mobile_color_navigation_bar, null));

        Look.set(screen, Look.find(screen, "dark")); // the app's own colours and accent again
        assertEquals(0xFF000000, side(screen, Configuration.UI_MODE_NIGHT_YES).getColor(R.color.mobile_color_background, null));
        assertEquals(0, Accent.key(screen));
    }

    @Test
    public void ownThemesAreSavedAndDeleted() {
        Context context = RuntimeEnvironment.getApplication();
        ThemeMode.init(RuntimeEnvironment.getApplication(), false);
        Look.set(context, Look.find(context, "lava"));
        Look.edit(context, Look.PAGE, 0xFF102030);
        assertTrue(Look.current(context).isCustom());
        Look.save(context, "Mine");
        Look mine = Look.find(context, "my:Mine");
        assertEquals(0xFF102030, mine.page);
        assertEquals(1, Look.mine(context).size());
        assertEquals(mine.id, Look.current(context).id);
        Look.delete(context, mine);
        assertTrue(Look.mine(context).isEmpty());
        assertFalse(Look.current(context).isSaved());
    }

    /** Titles sit straight on the scene, so nearly all of it has to let the text be read. */
    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // really draws
    public void textReadsOnEveryScene() {
        StringBuilder bad = new StringBuilder();
        Set<Integer> scenes = new HashSet<>();
        for (boolean dark : new boolean[] {true, false}) {
            for (Look look : Look.builtIn(dark)) {
                if (!look.hasScene()) {
                    continue;
                }
                assertTrue(look.id, scenes.add(look.pattern));
                android.graphics.Bitmap scene = Scene.draw(look, 180, 400);
                String out = System.getenv("LOOK_PICTURES");
                if (out != null) { // to look at them
                    try (java.io.FileOutputStream file = new java.io.FileOutputStream(out + "/" + look.id + ".png")) {
                        Scene.draw(look, 540, 1200).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, file);
                    } catch (java.io.IOException e) {
                        throw new AssertionError(e);
                    }
                }
                int soft = look.colors().get(R.color.mobile_color_on_surface_secondary);
                int hard = 0;
                int faint = 0;
                for (int i = 0; i < 180 * 400; i++) {
                    int at = scene.getPixel(i % 180, i / 180) | 0xFF000000;
                    if (ColorUtils.calculateContrast(look.text, at) < 4.5) hard++;
                    if (ColorUtils.calculateContrast(ColorUtils.compositeColors(soft, at), at) < 2.8) faint++;
                }
                if (hard > 720 || faint > 720) { // 1%: stars and sparks
                    bad.append(String.format("%s: %.1f%% hard to read, %.1f%% faint\n", look.id, hard / 720f, faint / 720f));
                }
            }
        }
        assertEquals("", bad.toString());
    }

    /** A theme brings its font, corners, loader and cards; the user's own come back after it. */
    @Test
    public void aThemeGivesBackWhatItChanged() {
        Context context = RuntimeEnvironment.getApplication();
        ThemeMode.init(RuntimeEnvironment.getApplication(), false);
        Look.set(context, Look.find(context, "dark"));
        AppFont.put(context, "manrope");
        YouTubeMode.setCorner(context, false, 9);
        Look.set(context, Look.find(context, "arcade"));
        assertEquals("minecraft", AppFont.current(context));
        assertEquals(0, YouTubeMode.corner(context, false));
        assertEquals(HomeEffect.STARS, Look.motion(context));
        AccentCard.setStyle(context, AccentCard.DUAL_LIGHT); // changed by hand meanwhile: that one stays
        Look.edit(context, Look.PAGE, 0xFF000000);
        assertEquals("minecraft", AppFont.current(context));
        Look.set(context, Look.find(context, "lava"));
        assertEquals(12, YouTubeMode.corner(context, false));
        Look.set(context, Look.find(context, "dark"));
        assertEquals("manrope", AppFont.current(context));
        assertEquals(9, YouTubeMode.corner(context, false));
        assertEquals(Loader.NEON, Loader.current(context));
        assertEquals(AccentCard.DUAL_LIGHT, AccentCard.style(context));
        assertEquals(HomeEffect.OFF, Look.motion(context));
    }

    @SuppressWarnings("deprecation")
    private static Resources side(Activity screen, int night) {
        Resources res = screen.getResources();
        Configuration config = new Configuration(res.getConfiguration());
        config.uiMode = config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK | night;
        res.updateConfiguration(config, null);
        return res;
    }
}
