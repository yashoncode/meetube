package com.newtube.mobile.ui.common;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Activity;
import android.app.Application;
import android.view.View;
import android.view.Window;

import androidx.core.content.ContextCompat;

import com.liskovsoft.smartyoutubetv2.tv.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** MEETUBE(issue #796): a menu with no blurred page behind it still has a surface, and an opaque one. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 24, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class SheetGlassTest {
    @Test
    public void android7HasNoPageCopySoTheMenuIsSolid() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        View menu = new View(activity);
        SheetGlass.frost(menu, activity.getWindow(), 20f);
        assertNotNull(menu.getBackground());
    }

    @Test
    @Config(sdk = 28)
    public void aPageThatIsGoneLeavesASolidMenu() {
        View menu = new View(Robolectric.buildActivity(Activity.class).setup().get());
        SheetGlass.frost(menu, (Window) null, 20f);
        assertNotNull(menu.getBackground());
    }

    @Test
    @Config(qualifiers = "night")
    public void theDarkSurfaceIsOpaque() {
        assertOpaque();
    }

    @Test
    @Config(qualifiers = "notnight")
    public void theLightSurfaceIsOpaque() {
        assertOpaque();
    }

    private static void assertOpaque() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        assertEquals(0xFF, Glass.opaque(activity, ContextCompat.getColor(activity, R.color.meetube_sheet_glass)) >>> 24);
    }
}
