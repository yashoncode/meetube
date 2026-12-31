package com.newtube.mobile.ui.common;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Typeface;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.GraphicsMode;

/** MEETUNE(issue #841): a font the phone swaps for its own is told apart from a real one. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = android.app.Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ClockFontTest {
    @Test
    public void onlyARealFontIsItsOwn() {
        Context context = RuntimeEnvironment.getApplication();
        assertFalse(AppFont.isOwn(Typeface.DEFAULT_BOLD));
        assertFalse(AppFont.isOwn(Typeface.create("no-such-family", Typeface.BOLD))); // what a swapped name gives
        for (int i = 0; i < AppFont.IDS.length; i++) {
            assertTrue(AppFont.IDS[i], AppFont.isOwn(Typeface.create(AppFont.bundled(context, i), Typeface.BOLD)));
        }
    }
}
