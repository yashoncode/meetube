package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.widget.ImageView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** Artwork snapshots and swipe blur levels stay bounded during track transitions. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class MeeTuneArtSnapshotTest {
    @Test
    public void largeArtworkSnapshotIsScaledTo512Pixels() {
        Application context = RuntimeEnvironment.getApplication();
        Bitmap source = Bitmap.createBitmap(1200, 800, Bitmap.Config.ARGB_8888);
        ImageView image = new ImageView(context);
        image.setImageDrawable(new BitmapDrawable(context.getResources(), source));

        BitmapDrawable snapshot = (BitmapDrawable) MeeTunePlayerSkin.ownCopy(image);
        Bitmap copy = snapshot.getBitmap();

        assertNotSame(source, copy);
        assertEquals(512, copy.getWidth());
        assertEquals(341, copy.getHeight());
        assertTrue(copy.getWidth() <= 512 && copy.getHeight() <= 512);
    }

    @Test
    public void smallArtworkSnapshotKeepsItsOriginalDimensions() {
        Application context = RuntimeEnvironment.getApplication();
        Bitmap source = Bitmap.createBitmap(256, 128, Bitmap.Config.ARGB_8888);
        ImageView image = new ImageView(context);
        image.setImageDrawable(new BitmapDrawable(context.getResources(), source));

        BitmapDrawable snapshot = (BitmapDrawable) MeeTunePlayerSkin.ownCopy(image);

        assertNotSame(source, snapshot.getBitmap());
        assertEquals(256, snapshot.getIntrinsicWidth());
        assertEquals(128, snapshot.getIntrinsicHeight());
    }

    @Test
    public void swipeBlurUsesThirtyThreeBoundedLevels() {
        assertEquals(0, MeeTunePlayerSkin.swingBlurRadiusDp(0f));
        assertEquals(16, MeeTunePlayerSkin.swingBlurRadiusDp(-0.5f));
        assertEquals(32, MeeTunePlayerSkin.swingBlurRadiusDp(1f));
        assertEquals(32, MeeTunePlayerSkin.swingBlurRadiusDp(-2f));
        assertEquals(0, MeeTunePlayerSkin.swingBlurRadiusDp(Float.NaN));
    }
}
