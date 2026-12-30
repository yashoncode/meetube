package com.newtube.mobile.ui.meetune;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.app.Activity;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import com.liskovsoft.smartyoutubetv2.tv.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** Issue #833: the search on MeeTune's settings, over the real pages. */
@ConscryptMode(ConscryptMode.Mode.OFF)
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = android.app.Application.class)
public class MeeTuneSettingsSearchTest {
    private int mOpened;

    @Test
    public void findsSettingsAndOpensTheirPage() {
        org.robolectric.android.controller.ActivityController<Activity> screen = Robolectric.buildActivity(Activity.class);
        Activity activity = screen.get();
        activity.setTheme(R.style.Theme_NewTube);
        View page = MeeTuneSettings.page(activity, MeeTuneSettings.SETTINGS, which -> mOpened = which);
        screen.create();
        android.widget.FrameLayout root = new android.widget.FrameLayout(activity); // MeeTune's screen
        root.setId(R.id.meetune_root);
        root.addView(page);
        activity.setContentView(root);
        screen.start().resume().visible();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        EditText field = find(root, EditText.class, null);
        assertNotNull("the search pill is not on the screen", field);

        field.requestFocus(); // nothing typed: suggestions, and no past searches yet
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertNotNull(text(page, activity.getString(R.string.mobile_settings_search_suggested)));
        assertNotNull(text(page, activity.getString(R.string.meetune_local_folders)));
        assertNull(text(page, activity.getString(R.string.mobile_settings_search_recent)));

        assertEquals(MeeTuneSettings.SOUND, open(page, field, "8d", "Spatial sound and 8D"));
        assertEquals(MeeTuneSettings.SOUND, open(page, field, "surround", "Spatial sound and 8D"));
        assertEquals(MeeTuneSettings.PLAYBACK, open(page, field, "crossf", "Crossfade"));
        assertEquals(MeeTuneSettings.LYRICS, open(page, field, "lyrics font", "Lyrics font"));
        assertEquals(MeeTuneSettings.LIBRARY, open(page, field, "sync with", "Sync with YouTube Music"));
        assertEquals(MeeTuneSettings.EQUALIZER, open(page, field, "balance", "Balance"));
        assertEquals(MeeTuneSettings.EQUALIZER, open(page, field, "equalizer", "MeeTune Equalizer"));
        assertEquals(MeeTuneSettings.EQUALIZER, open(page, field, "bass", "MeeTune Equalizer"));

        type(field, "zzqq");
        assertNull(find(page, TextView.class, R.id.settings_result_title));
        type(field, "");
        field.requestFocus();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertNotNull(text(page, activity.getString(R.string.mobile_settings_search_recent)));
        assertNotNull("a search that led somewhere is remembered", text(page, "bass"));
        assertNull("one that found nothing is not", text(page, "zzqq"));
        field.clearFocus();
        root.setFocusableInTouchMode(true);
        root.requestFocus();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(View.VISIBLE, page.findViewById(R.id.settings_row_title).getVisibility());
        assertNull(find(page, TextView.class, R.id.settings_result_title));

        root.removeView(page); // another page: the pill goes with this one
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertNull(find(root, EditText.class, null));
    }

    /** These redraw the page they are on: its first note once looked for a header that was already gone. */
    @Test
    public void theEqualizerPageRedrawsForItsModeAndBandCount() {
        org.robolectric.android.controller.ActivityController<Activity> screen = Robolectric.buildActivity(Activity.class);
        Activity activity = screen.get();
        activity.setTheme(R.style.Theme_NewTube);
        MeeTuneEq.setMode(activity, 1);
        View page = MeeTuneSettings.page(activity, MeeTuneSettings.EQUALIZER, which -> mOpened = which);
        screen.create();
        activity.setContentView(page);
        screen.start().resume().visible();
        for (int bands : new int[] {12, 7, 12}) {
            tap(page, activity.getString(R.string.meetune_eq_band_count, bands));
            assertEquals(bands, find(page, MeeTuneSettings.BandSliders.class, null).mGains.length);
        }
        tap(page, activity.getString(R.string.meetune_eq_dynamic));
        assertNull(find(page, MeeTuneSettings.BandSliders.class, null));
        tap(page, activity.getString(R.string.meetune_eq_manual));
        assertEquals(12, find(page, MeeTuneSettings.BandSliders.class, null).mGains.length);
    }

    private static void tap(View page, String chip) {
        View view = text(page, chip);
        assertNotNull(chip + " is not on the page", view);
        view.performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));
    }

    @Test
    public void aSwipeOverTheBandsMovesNoneUnlessItStartsOnAKnob() {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        activity.setTheme(R.style.Theme_NewTube);
        MeeTuneSettings.BandSliders sliders = new MeeTuneSettings.BandSliders(activity, new float[7]);
        new android.widget.FrameLayout(activity).addView(sliders);
        float dp = activity.getResources().getDisplayMetrics().density;
        sliders.layout(0, 0, Math.round(350 * dp), Math.round(270 * dp));
        float x = 175 * dp;
        drag(sliders, x, 200 * dp, 60 * dp);
        assertEquals(0f, sliders.mGains[3], 0f);
        drag(sliders, x, 135 * dp, 60 * dp); // on the knob, at 0 dB
        assertEquals(10f, sliders.mGains[3], 0.5f);
    }

    private static void drag(View view, float x, float from, float to) {
        float[] ys = {from, to, to};
        for (int action = 0; action < 3; action++) {
            int[] order = {android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_MOVE, android.view.MotionEvent.ACTION_UP};
            if (!view.onTouchEvent(android.view.MotionEvent.obtain(0, action * 20, order[action], x, ys[action], 0))) return;
        }
    }

    /** Types {@code query}, taps the first result, which is {@code title}, and says which page it opened. */
    private int open(View page, EditText field, String query, String title) {
        type(field, query);
        TextView first = find(page, TextView.class, R.id.settings_result_title);
        assertNotNull(query + " found nothing", first);
        assertEquals(title, first.getText().toString());
        mOpened = 0;
        View row = first;
        while (!row.isClickable()) row = (View) row.getParent();
        row.performClick();
        return mOpened;
    }

    private static void type(EditText field, String query) {
        field.setText(query);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static View text(View view, String text) {
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText()) && view.isShown()) return view;
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                View found = text(((ViewGroup) view).getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static <T extends View> T find(View view, Class<T> type, Integer id) {
        if (type.isInstance(view) && (id == null || view.getId() == id)) return type.cast(view);
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                T found = find(((ViewGroup) view).getChildAt(i), type, id);
                if (found != null) return found;
            }
        }
        return null;
    }
}
