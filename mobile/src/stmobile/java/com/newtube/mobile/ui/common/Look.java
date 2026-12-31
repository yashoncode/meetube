package com.newtube.mobile.ui.common;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.loader.ResourcesLoader;
import android.content.res.loader.ResourcesProvider;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.util.SparseIntArray;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.liskovsoft.smartyoutubetv2.common.misc.NetPath;
import com.liskovsoft.smartyoutubetv2.tv.R;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * MEETUBE(themes): Settings > Customization > Theme and colours > Themes. A theme is a page colour, a
 * card colour, a text colour, an accent and a page pattern; the app's other colours are worked out
 * from those ({@link #colors}). They reach every screen as a small resource table laid over the
 * app's own ({@link ColorTable}), so layouts, drawables and code read them with nothing changed.
 *
 * <p>A theme is dark or light, and its table only counts on that side: with the Theme setting on
 * System, a dark theme shows at night and the plain light app by day. Widgets, notifications and the
 * launch splash are drawn outside our screens and keep the app's own colours.</p>
 */
public final class Look {
    public static final int NONE = 0;
    public static final int GLOW = 1;
    public static final int SUNSET = 2;
    public static final int LINES = 3;
    public static final int DOTS = 4;
    public static final int GRID = 5;

    /** The parts {@link #edit} changes, in {@link #parts}' order. */
    public static final int PAGE = 0;
    public static final int CARDS = 1;
    public static final int TEXT = 2;
    public static final int ACCENT = 3;
    public static final int PATTERN = 4;

    /** The app as it comes: no table, the user's own accent. */
    private static final Look DARK = new Look("dark", "MeeTube", 0x000000, 0x1C1C21, 0xF5F5F7, 0xFF453A, NONE);
    private static final Look LIGHT = new Look("light", "MeeTube", 0xFFFFFF, 0xF2F2F2, 0x0F0F0F, 0xFF453A, NONE);

    /** The one being made; it gets a name when it is saved. */
    private static final String CUSTOM = "custom";

    private static final Look[] BUILT_IN = {
            DARK,
            new Look("neoncoast", "Neon Coast", 0x150A26, 0x2A1342, 0xFDF0FA, 0xFF6A9E, Scene.COAST),
            new Look("neondistrict", "Neon District", 0x06080F, 0x121829, 0xE6F9FF, 0xF5EE30, Scene.DISTRICT),
            new Look("deepsea", "Deep Sea", 0x041A2B, 0x0B2C45, 0xE8F7FF, 0x2EC4F0, Scene.SEA),
            new Look("lava", "Lava", 0x1C0A08, 0x33130F, 0xFFEEE3, 0xFF7A2A, Scene.LAVA),
            new Look("firefly", "Firefly Woods", 0x0A1A14, 0x14302A, 0xF3F7E6, 0xF2D64B, Scene.WOODS),
            new Look("starrytown", "Starry Town", 0x0A1030, 0x1A2456, 0xF3F2E8, 0xFFD166, Scene.TOWN),
            new Look("arcade", "Arcade", 0x14002B, 0x2A0D4F, 0xFFF3C2, 0xFF4F9A, Scene.ARCADE), // the TV's too
            new Look("mainframe", "Mainframe", 0x020A05, 0x0A2012, 0xCFFFDC, 0x35E070, Scene.MAINFRAME),
            new Look("mission", "Mission Control", 0x071318, 0x0F2C36, 0xE4F9FF, 0x00D1FF, Scene.ORBIT), // the TV's too
            new Look("aurora", "Aurora", 0x070F26, 0x142447, 0xEDF6FF, 0x3BE0A0, Scene.AURORA),
            new Look("crimsonsnow", "Crimson Snow", 0x141416, 0x242428, 0xF6F3F2, 0xFF5A66, Scene.TORII),
            new Look("velvet", "Velvet", 0x1A0507, 0x33100F, 0xF9EEDC, 0xE8B04B, Scene.CINEMA), // the TV's too

            LIGHT,
            new Look("blossom", "Blossom", 0xFFF1F4, 0xFFE0E8, 0x3A1626, 0xC2245C, Scene.BLOSSOM),
            new Look("manga", "Manga", 0xF8F6F0, 0xEBE7DC, 0x111111, 0xC8202C, Scene.MANGA),
            new Look("candy", "Candy", 0xFFE9F3, 0xFFD6E8, 0x44102E, 0xB81560, Scene.CANDY),
            new Look("cloudnine", "Cloud Nine", 0xEAF5FE, 0xD7E9FA, 0x0B2036, 0x1A62C4, Scene.CLOUDS),
            new Look("bauhaus", "Bauhaus", 0xF1ECE0, 0xE2DBCB, 0x141414, 0xBF2A1C, Scene.BAUHAUS),
            new Look("paper", "Paper", 0xF8F3E8, 0xECE3D3, 0x2B2118, 0xB83A0C, Scene.NOTEBOOK), // the TV's too
    };

    public final String id;
    private final String mName;
    public final int page;
    public final int cards;
    public final int text;
    public final int accent;
    public final int pattern;
    /** Light text on a dark page. */
    public final boolean dark;

    /** The text and the cards give way when they can't be read: any page colour may be picked. */
    Look(String id, String name, int page, int cards, int text, int accent, int pattern) {
        this.id = id;
        mName = name;
        this.page = page | 0xFF000000;
        text |= 0xFF000000;
        if (ColorUtils.calculateContrast(text, this.page) < 3) {
            // One of the two always reaches 4.5:1; anything softer doesn't on a middle grey.
            text = ColorUtils.calculateContrast(Color.WHITE, this.page) > ColorUtils.calculateContrast(Color.BLACK, this.page)
                    ? Color.WHITE : Color.BLACK;
        }
        this.text = text;
        cards |= 0xFF000000;
        this.cards = ColorUtils.calculateContrast(text, cards) < 3 ? ColorUtils.blendARGB(this.page, text, 0.08f) : cards;
        this.accent = accent | 0xFF000000;
        this.pattern = pattern;
        dark = ColorUtils.calculateLuminance(this.page) < ColorUtils.calculateLuminance(text);
    }

    private boolean isStock() {
        return this == DARK || this == LIGHT;
    }

    /** Saved by the user, so it can be deleted. */
    public boolean isSaved() {
        return id.startsWith("my:");
    }

    /** Being made: not saved under a name yet. */
    public boolean isCustom() {
        return CUSTOM.equals(id);
    }

    public CharSequence name(Context context) {
        return isCustom() ? context.getString(R.string.mobile_accent_custom) : mName;
    }

    /** Has a drawn scene ({@link Scene}), not a plain pattern. */
    public boolean hasScene() {
        return Scene.is(pattern);
    }

    /** The colour or the pattern {@code part} has. */
    public int part(int part) {
        return parts()[part];
    }

    private int[] parts() {
        return new int[] {page, cards, text, accent, pattern};
    }

    // ---- the lists ----

    /** ponytail: Android 11+ only, older versions can't lay a table over the app's; they keep Light and Dark. */
    public static boolean supported() {
        return Build.VERSION.SDK_INT >= 30;
    }

    public static List<Look> builtIn(boolean dark) {
        List<Look> looks = new ArrayList<>();
        for (Look look : BUILT_IN) {
            if (look.dark == dark) {
                looks.add(look);
            }
        }
        return looks;
    }

    /** The one being made, then the saved ones. */
    public static List<Look> mine(Context context) {
        List<Look> looks = new ArrayList<>();
        try {
            JSONArray saved = new JSONArray(prefs(context).getString("look_mine", "[]"));
            for (int i = 0; i < saved.length(); i++) {
                JSONArray look = saved.getJSONArray(i);
                looks.add(new Look(look.getString(0), look.getString(1), look.getInt(2), look.getInt(3), look.getInt(4),
                        look.getInt(5), look.getInt(6)));
            }
        } catch (JSONException e) {
            NetPath.log("look saved list unreadable " + e.getMessage());
        }
        return looks;
    }

    /** Puts {@code look} in the list ({@code null}: nothing) and takes the one with the id {@code out} from it. */
    private static void keep(Context context, @Nullable Look look, String out) {
        JSONArray saved = new JSONArray();
        List<Look> looks = mine(context);
        looks.removeIf(l -> l.id.equals(out) || look != null && l.id.equals(look.id));
        if (look != null) {
            looks.add(CUSTOM.equals(look.id) ? 0 : looks.size(), look);
        }
        for (Look l : looks) {
            JSONArray item = new JSONArray().put(l.id).put(l.mName);
            for (int part : l.parts()) {
                item.put(part);
            }
            saved.put(item);
        }
        prefs(context).edit().putString("look_mine", saved.toString()).apply();
    }

    @Nullable
    public static Look find(Context context, String id) {
        for (Look look : BUILT_IN) {
            if (look.id.equals(id)) {
                return look;
            }
        }
        for (Look look : mine(context)) {
            if (look.id.equals(id)) {
                return look;
            }
        }
        return null;
    }

    // ---- the pick ----

    @Nullable private static Look sLook;
    private static boolean sRead;

    /** The picked theme, whichever side is showing; null for the app's own colours. */
    @Nullable
    private static Look picked(Context context) {
        if (!sRead) {
            Look look = supported() ? find(context, prefs(context).getString("look", "")) : null;
            sLook = look != null && !look.isStock() ? look : null;
            sRead = true;
        }
        return sLook;
    }

    /** The theme on screen now: the picked one on its own side, else the app's own colours. */
    public static Look current(Context context) {
        boolean night = ThemeMode.desiredNight(context) == Configuration.UI_MODE_NIGHT_YES;
        Look look = picked(context);
        return look != null && look.dark == night ? look : night ? DARK : LIGHT;
    }

    /** Changes whenever the picked theme does. */
    static String key(Context context) {
        Look look = picked(context);
        return look == null ? "" : look.id + java.util.Arrays.toString(look.parts());
    }

    /**
     * Picks {@code look} and repaints every open screen. The theme brings its accent; the user's own
     * comes back with the app's own colours, unless they picked another one meanwhile.
     */
    public static void set(Context context, @NonNull Look look) {
        Look was = picked(context);
        SharedPreferences prefs = prefs(context);
        if (!look.isStock()) {
            if (was == null) {
                int own = Accent.index(context);
                prefs.edit().putInt("look_own_accent", own).putInt("look_own_custom", Accent.custom(context)).apply();
            }
            Accent.setCustom(context, look.accent);
        } else if (was != null && Accent.key(context) == was.accent) {
            Accent.setCustom(context, prefs.getInt("look_own_custom", Accent.custom(context)));
            Accent.set(context, prefs.getInt("look_own_accent", 0));
        }
        dressUp(context, was == null ? NONE : was.pattern, look.pattern);
        sLook = look.isStock() ? null : look;
        prefs.edit().putString("look", look.isStock() ? "" : look.id).apply();
        NetPath.log("look set id=" + (look.isSaved() ? "saved" : look.id));
        if (supported()) {
            Table.refresh(context);
        }
        if (current(context).dark != look.dark) {
            ThemeMode.set(context, look.dark ? ThemeMode.DARK : ThemeMode.LIGHT);
        }
        for (MobileActivity screen : ThemeMode.liveScreens()) {
            screen.checkTheme();
        }
    }

    /**
     * Swaps the font, corners, loader and card style of one scene for another's. A plain pattern has
     * none: the user's own come back, as do any they changed while the old scene was on.
     */
    private static void dressUp(Context context, int from, int to) {
        if (from == to) { // only a colour changed
            return;
        }
        Scene.Kit was = Scene.kit(from);
        Scene.Kit kit = Scene.kit(to);
        SharedPreferences own = prefs(context);
        SharedPreferences.Editor edit = own.edit();
        String font = AppFont.current(context);
        String loader = Loader.current(context);
        int corner = YouTubeMode.corner(context, false);
        int card = AccentCard.style(context);
        if (was == null || !font.equals(was.font)) edit.putString("look_own_font", font);
        if (was == null || !loader.equals(was.loader)) edit.putString("look_own_loader", loader);
        if (was == null || corner != was.corner) edit.putInt("look_own_corner", corner);
        if (was == null || card != was.card) edit.putInt("look_own_card", card);
        edit.apply();
        AppFont.put(context, kit != null ? kit.font : own.getString("look_own_font", AppFont.SYSTEM));
        Loader.set(context, kit != null ? kit.loader : own.getString("look_own_loader", Loader.NEON));
        YouTubeMode.setCorner(context, false, kit != null ? kit.corner : own.getInt("look_own_corner", -1));
        AccentCard.setStyle(context, kit != null ? kit.card : own.getInt("look_own_card", AccentCard.PLAIN));
    }

    /** What moves over the theme's scene ({@link HomeEffect}), unless switched off. */
    static int motion(Context context) {
        Scene.Kit kit = Scene.kit(current(context).pattern);
        return kit != null && isMoving(context) ? kit.motion : HomeEffect.OFF;
    }

    public static boolean isMoving(Context context) {
        return prefs(context).getBoolean("look_moving", true);
    }

    public static void setMoving(Context context, boolean on) {
        prefs(context).edit().putBoolean("look_moving", on).apply();
    }

    /** The theme on screen has a scene with something moving in it. */
    public static boolean canMove(Context context) {
        Scene.Kit kit = Scene.kit(current(context).pattern);
        return kit != null && kit.motion != HomeEffect.OFF;
    }

    /** Changes one part of the theme on screen, which becomes the custom one. */
    public static void edit(Context context, int part, int value) {
        int[] parts = current(context).parts();
        parts[ACCENT] = Accent.START[Accent.index(context)]; // may have been changed on its own since
        parts[part] = value;
        Look look = new Look(CUSTOM, "", parts[0], parts[1], parts[2], parts[3], parts[4]);
        keep(context, look, CUSTOM);
        set(context, look);
    }

    /** Saves the theme on screen under {@code name}, over an earlier one of that name. */
    public static void save(Context context, String name) {
        int[] parts = current(context).parts();
        parts[ACCENT] = Accent.START[Accent.index(context)];
        Look look = new Look("my:" + name, name, parts[0], parts[1], parts[2], parts[3], parts[4]);
        keep(context, look, CUSTOM);
        set(context, look);
    }

    /** Deletes a saved theme; the app's own colours come back if it was the one on. */
    public static void delete(Context context, Look look) {
        keep(context, null, look.id);
        set(context, look.dark ? DARK : LIGHT);
    }

    // ---- the colours ----

    /** Every colour resource this theme changes. What sits on a video or a picture keeps its own. */
    SparseIntArray colors() {
        SparseIntArray c = new SparseIntArray();
        int link = accent;
        for (float mix = 0.2f; mix <= 1f && ColorUtils.calculateContrast(link, page) < 4.5; mix += 0.2f) {
            link = ColorUtils.blendARGB(accent, text, mix);
        }
        c.put(R.color.mobile_color_background, page);
        c.put(R.color.mobile_color_navigation_bar, page);
        c.put(R.color.mobile_color_on_inverse_surface, page);

        c.put(R.color.mobile_color_surface, cards);
        c.put(R.color.mobile_color_card, Scene.is(pattern) ? ColorUtils.setAlphaComponent(cards, 200) : cards); // the scene shows through
        c.put(R.color.mobile_color_field, cards);
        c.put(R.color.mobile_color_placeholder, cards);
        c.put(R.color.dialog_bg_color, cards);
        c.put(R.color.meetube_watch_card, cards);
        c.put(R.color.meetube_watch_card_solid, cards);
        c.put(R.color.meetube_glass_fill_solid, cards);
        c.put(R.color.mobile_color_skeleton_highlight, ColorUtils.blendARGB(cards, text, 0.08f));
        c.put(R.color.mobile_color_subscribed_button, ColorUtils.blendARGB(cards, text, 0.08f));
        c.put(R.color.mobile_color_menu_surface, ColorUtils.blendARGB(cards, text, 0.04f));
        c.put(R.color.meetube_glass_sheen_solid, ColorUtils.blendARGB(cards, text, 0.07f));
        c.put(R.color.meetube_switch_off, ColorUtils.blendARGB(cards, text, 0.12f));

        c.put(R.color.mobile_color_on_surface, text);
        c.put(R.color.mobile_color_inverse_surface, text);
        c.put(R.color.dialog_text_color, text);
        c.put(R.color.meetube_nav_bloom_plain, text);
        c.put(R.color.mobile_color_on_surface_secondary, see(text, 0.68f, 0.72f));
        c.put(R.color.mobile_color_comment_handle, see(text, 0.82f, 0.82f));
        c.put(R.color.meetube_nav_inactive, see(text, 0.68f, 0.66f));
        c.put(R.color.dialog_proxy_hint_color, see(text, 0.50f, 0.54f));
        c.put(R.color.dialog_hint_color, see(text, 0.38f, 0.38f));
        c.put(R.color.mobile_color_track, see(text, 0.20f, 0.12f));
        c.put(R.color.mobile_color_divider, see(text, 0.12f, 0.10f));
        c.put(R.color.mobile_color_pill, see(text, 0.12f, 0.06f));
        c.put(R.color.mobile_color_comment_parent, see(text, 0.06f, 0.05f));
        c.put(R.color.mobile_color_comment_creator_pill, see(text, 0.14f, 0.08f));
        c.put(R.color.meetube_glass_pill_tint, see(text, 0.12f, 0.08f));
        c.put(R.color.meetube_glass_fill, see(text, 0.09f, 0.05f));
        c.put(R.color.meetube_glass_stroke, see(text, 0.14f, 0.10f));
        c.put(R.color.meetube_glass_rim, see(text, 0.24f, 0.12f));
        c.put(R.color.meetube_glass_sheen, dark ? see(text, 0.10f, 0) : 0x80FFFFFF);
        c.put(R.color.meetube_glass_selected, see(text, 0.14f, 0.08f));

        c.put(R.color.mobile_color_link, link);
        c.put(R.color.mobile_color_cast_active, link);
        c.put(R.color.meetune_accent, link);
        c.put(R.color.meetune_on_accent, page); // the link colour is picked to read on the page, so this reads on it

        c.put(R.color.mobile_color_inverse_ripple, see(page, 0.20f, 0.20f));
        c.put(R.color.mobile_color_background_scrim, see(page, 0.40f, 0.40f));
        c.put(R.color.meetube_glass_tint, see(page, 0.40f, 0.40f));
        c.put(R.color.meetube_frost_tint, dark ? see(text, 0.18f, 0) : see(page, 0, 0.70f));
        c.put(R.color.meetube_glass_button, dark ? see(page, 0.40f, 0) : see(text, 0, 0.07f));
        c.put(R.color.meetube_youtube_nav_tint, see(page, 0.78f, 0.85f));
        c.put(R.color.meetube_bar_tint, see(page, 0.72f, 0.78f));
        c.put(R.color.meetube_search_glass_tint, see(page, 0.40f, 0.85f));
        c.put(R.color.meetube_dialog_glass_tint, see(page, 0.65f, 0.72f));
        c.put(R.color.meetube_greet_glass_tint, see(page, 0.40f, 0.70f));
        c.put(R.color.meetube_sheet_glass, see(page, 0.65f, 0.84f));
        c.put(R.color.meetube_sheet_mist, see(cards, 0.55f, 0.72f));
        c.put(R.color.meetube_sheet_liquid, see(page, 0.44f, 0.70f));
        return c;
    }

    private int see(int color, float inDark, float inLight) {
        return ColorUtils.setAlphaComponent(color, Math.round(255 * (dark ? inDark : inLight)));
    }

    // ---- the screens ----

    /** Before the screen reads a colour: lays the theme's table over its resources, for good. */
    static void attach(Activity screen) {
        if (supported()) {
            Table.attach(screen);
        }
    }

    /** The page behind a screen: its colour, with the theme's pattern. */
    public static Drawable page(Context context) {
        int color = ContextCompat.getColor(context, R.color.mobile_color_background);
        Look look = current(context);
        return look.pattern == NONE || color != look.page ? new ColorDrawable(color)
                : new LookArt.Page(look, context.getResources().getDisplayMetrics().density);
    }

    /** Puts the theme's pattern on every full-size page in {@code root}; bars and panels stay plain. */
    public static void dress(View root) {
        if (current(root.getContext()).pattern == NONE) {
            return;
        }
        ViewGroup.LayoutParams params = root.getLayoutParams();
        if (root.getBackground() instanceof ColorDrawable && params != null
                && fills(params.width) && fills(params.height)
                && ((ColorDrawable) root.getBackground()).getColor()
                == ContextCompat.getColor(root.getContext(), R.color.mobile_color_background)) {
            root.setBackground(page(root.getContext()));
        }
        if (root instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
                dress(((ViewGroup) root).getChildAt(i));
            }
        }
    }

    /** match_parent, or the 0dp of a constraint or a weight. */
    private static boolean fills(int size) {
        return size == ViewGroup.LayoutParams.MATCH_PARENT || size == 0;
    }

    /** One loader for all screens: a new table in it reaches those already open too. */
    @RequiresApi(30)
    private static final class Table {
        @Nullable private static ResourcesLoader sLoader;

        static void attach(Activity screen) {
            try {
                if (sLoader == null) {
                    sLoader = new ResourcesLoader();
                    refresh(screen);
                }
                screen.getResources().addLoaders(sLoader);
            } catch (RuntimeException e) { // the app's own colours, then
                NetPath.log("look attach failed " + e);
            }
        }

        static void refresh(Context context) {
            if (sLoader == null) {
                return;
            }
            Look look = picked(context);
            if (look == null) {
                sLoader.clearProviders();
                return;
            }
            SparseIntArray colors = look.colors();
            String[] names = new String[colors.size()];
            for (int i = 0; i < names.length; i++) {
                names[i] = context.getResources().getResourceEntryName(colors.keyAt(i));
            }
            byte[] table = ColorTable.build(context.getResources().getResourcePackageName(colors.keyAt(0)), colors, names, look.dark);
            try {
                // A file of its own, gone from the folder once it is open: never rewritten under a loaded table.
                File file = File.createTempFile("look", ".arsc", context.getCacheDir());
                try {
                    try (FileOutputStream out = new FileOutputStream(file)) {
                        out.write(table);
                    }
                    try (ParcelFileDescriptor in = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)) {
                        sLoader.setProviders(Collections.singletonList(ResourcesProvider.loadFromTable(in, null)));
                    }
                } finally {
                    file.delete();
                }
            } catch (IOException | RuntimeException e) {
                NetPath.log("look table failed " + e);
            }
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences("meetube_app", Context.MODE_PRIVATE);
    }
}
