package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = android.app.Application.class)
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

        assertEquals(ViewGroupWidth.MATCH_PARENT, line.getLayoutParams().width);
        assertTrue("long lyric text should wrap inside the parent", line.getLineCount() > 1);
    }

    private static final class ViewGroupWidth {
        static final int MATCH_PARENT = LinearLayout.LayoutParams.MATCH_PARENT;
    }
}
