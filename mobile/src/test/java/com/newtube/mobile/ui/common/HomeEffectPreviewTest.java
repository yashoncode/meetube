package com.newtube.mobile.ui.common;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

/** The effect's sample in Settings shows the pick with the phone's animations off too: it was an empty box. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = android.app.Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HomeEffectPreviewTest {
    private final Context context = RuntimeEnvironment.getApplication();

    @After
    public void tearDown() {
        scale(1f);
        HomeEffect.set(context, HomeEffect.OFF);
    }

    @Test
    public void withAnimationsOffTheSampleStillShowsThePick() {
        scale(0f);
        for (int effect : new int[] {HomeEffect.SNOW, HomeEffect.SAKURA, HomeEffect.STARS}) {
            HomeEffect.set(context, HomeEffect.OFF);
            Bitmap off = sample(400);
            HomeEffect.set(context, effect);
            assertTrue("effect " + effect, !off.sameAs(sample(400)));
        }
    }

    @Test
    public void theBoxFitsItsCardsOnAnyWidth() {
        for (int width : new int[] {300, 400, 800}) {
            assertEquals((width - 54) / 2f * 9 / 16 + 65, sample(width).getHeight(), 1f);
        }
    }

    private Bitmap sample(int width) { // density 1 here
        HomeEffect view = HomeEffect.preview(context);
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
        view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
        view.setHome(true);
        Bitmap drawn = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(drawn));
        return drawn;
    }

    private static void scale(float scale) {
        ReflectionHelpers.callStaticMethod(ValueAnimator.class, "setDurationScale", ClassParameter.from(float.class, scale));
    }
}
