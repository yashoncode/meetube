package com.newtube.mobile.ui.channel;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * MEETUBE(playlist page): the place of Play all, then the round buttons. Side by side while Play all's
 * words fit; else ("Воспроизвести все" lay over Save and took its taps, issue #808) Play all gets the
 * whole width and the buttons a row of their own under it. First child: the place, second: the buttons.
 */
public class PlaylistActionsRow extends ViewGroup {
    private boolean mStacked;

    public PlaylistActionsRow(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        float dp = getResources().getDisplayMetrics().density;
        int width = MeasureSpec.getSize(widthSpec);
        int height = Math.round(48 * dp);
        View place = getChildAt(0);
        View buttons = getChildAt(1);
        buttons.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int left = width - buttons.getMeasuredWidth();
        PlayAllPill pill = getRootView().findViewById(R.id.mobile_channel_uploads_play_all);
        mStacked = pill != null && pill.wordsWidth(height) + 12 * dp > left;
        place.measure(MeasureSpec.makeMeasureSpec(mStacked ? width : left, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        setMeasuredDimension(width, mStacked ? height + Math.round(10 * dp) + buttons.getMeasuredHeight() : height);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        View place = getChildAt(0);
        View buttons = getChildAt(1);
        int width = r - l;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int placeX = rtl ? width - place.getMeasuredWidth() : 0;
        place.layout(placeX, 0, placeX + place.getMeasuredWidth(), place.getMeasuredHeight());
        int buttonsX = rtl ? 0 : width - buttons.getMeasuredWidth();
        if (mStacked) { // centered; the first button's start margin is no part of what is seen
            int margin = Math.round(10 * getResources().getDisplayMetrics().density);
            buttonsX = (width - buttons.getMeasuredWidth() + (rtl ? margin : -margin)) / 2;
        }
        int top = getMeasuredHeight() - buttons.getMeasuredHeight();
        buttons.layout(buttonsX, top, buttonsX + buttons.getMeasuredWidth(), top + buttons.getMeasuredHeight());
    }
}
