package com.newtube.mobile.ui.channel;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * MEETUBE(playlist page): the one Play all button. It sits in the header's button row and, as the
 * list scrolls, glides up to stay beside the name in the top bar. Laid out at its small top bar
 * size; everything else is drawn or transformed, so scrolling never causes a layout pass.
 */
public class PlayAllPill extends MaterialButton {
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** How much wider than the view the pill is drawn, on each side. */
    private float mExtra;

    public PlayAllPill(@NonNull Context context, AttributeSet attrs) {
        super(context, attrs);
        mPaint.setColor(ContextCompat.getColor(context, R.color.mobile_color_inverse_surface));
        setStateListAnimator(null);
        setElevation(0);
    }

    /** Centers the pill at a point of its parent, drawn at the given size. */
    void place(float centerX, float centerY, float width, float height) {
        float scale = height / getHeight();
        setScaleX(scale);
        setScaleY(scale);
        setTranslationX(centerX - getLeft() - getWidth() / 2f);
        setTranslationY(centerY - getTop() - getHeight() / 2f);
        float extra = (width / scale - getWidth()) / 2f;
        if (extra != mExtra) {
            mExtra = extra;
            invalidate();
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float radius = getHeight() / 2f;
        canvas.drawRoundRect(-mExtra, 0, getWidth() + mExtra, getHeight(), radius, radius, mPaint);
        super.onDraw(canvas);
    }
}
