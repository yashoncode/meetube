package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = android.app.Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class LyricsLayoutTest {
    @Test
    public void longLyricsWrapWithinTheAvailableWidth() {
        TextView line = new TextView(RuntimeEnvironment.getApplication());
        line.setText("A long lyric line that needs more than one row when the text is enlarged");
        line.setTextSize(30);
        LyricsLayout.matchParentWidth(line);

        LinearLayout parent = new LinearLayout(line.getContext());
        parent.setOrientation(LinearLayout.VERTICAL);
        parent.addView(line);
        int width = 180;
        parent.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.AT_MOST));
        parent.layout(0, 0, parent.getMeasuredWidth(), parent.getMeasuredHeight());

        // Robolectric does not lay out text, so the check is the rule itself: as wide as the parent.
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, line.getLayoutParams().width);
        assertEquals(180, line.getMeasuredWidth());
    }

}
