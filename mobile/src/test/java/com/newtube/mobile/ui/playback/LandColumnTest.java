package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** Issue #851: sideways, the music player's last rows were squashed onto each other on a short screen. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = android.app.Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class LandColumnTest {
    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    public void sidewaysItIsAsTallAsItsRows() {
        assertEquals(600, height());
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port")
    public void uprightItStaysInsideTheScreen() {
        assertEquals(360, height());
    }

    /** Three rows of 200 in a page 360 tall. */
    private static int height() {
        Context context = RuntimeEnvironment.getApplication();
        LandColumn column = new LandColumn(context, null);
        column.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < 3; i++) column.addView(new View(context), new LinearLayout.LayoutParams(100, 200));
        FrameLayout page = new FrameLayout(context);
        page.addView(column, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));
        page.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY));
        return column.getMeasuredHeight();
    }
}
