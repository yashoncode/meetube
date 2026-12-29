package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.google.android.material.card.MaterialCardView;
import com.liskovsoft.smartyoutubetv2.tv.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/**
 * The PiP window is a new window size too, and that report comes after MiniPip filled the window with
 * the card: sizing the card for it put the whole mini player, title and all, in the PiP window.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class MiniSizeInPipTest {
    @Test
    public void theFilledCardIsLeftAloneInPip() {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        activity.setTheme(R.style.Theme_NewTube);
        FrameLayout root = new FrameLayout(activity);
        MaterialCardView card = new MaterialCardView(activity);
        card.setId(R.id.mobile_mini_player);
        card.addView(new FrameLayout(activity));
        root.addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        activity.setContentView(root);
        activity.enterPictureInPictureMode();

        MiniSize.apply(activity);

        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, card.getLayoutParams().width);
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, card.getLayoutParams().height);
    }
}
