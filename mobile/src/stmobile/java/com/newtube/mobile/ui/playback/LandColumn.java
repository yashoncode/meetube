package com.newtube.mobile.ui.playback;

import android.content.Context;
import android.content.res.Configuration;
import android.util.AttributeSet;
import android.widget.LinearLayout;

/**
 * The music player's controls. Sideways the column takes the height it needs, even past the screen's:
 * held to the screen, its last rows were squashed onto each other (issue #851) and
 * {@code MeeTunePlayerSkin.fitLandColumn}, which shrinks it to fit, never saw how tall it really is.
 */
public final class LandColumn extends LinearLayout {
    public LandColumn(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        boolean land = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        super.onMeasure(widthSpec, land && MeasureSpec.getMode(heightSpec) == MeasureSpec.AT_MOST
                ? MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED) : heightSpec);
    }
}
