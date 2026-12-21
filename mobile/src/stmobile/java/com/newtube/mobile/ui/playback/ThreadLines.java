package com.newtube.mobile.ui.playback;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * MEETUBE(threads): the lines of a replies page. One runs down from the page's own comment and
 * curves into every reply; a reply that others answered (CommentsAdapter#thread) sends its own
 * branch down into theirs, so who is talking to whom shows without reading the "@handles".
 *
 * <p>Drawn over the rows, in the gutter left of the avatars where a row has nothing: the page's
 * comment sits on its own ground, which would hide a line drawn under it.</p>
 */
public final class ThreadLines extends RecyclerView.ItemDecoration {
    /** Settings > Playback > Under the video: off, a replies page is the plain list it was. */
    public static boolean isOn(@NonNull Context context) {
        return context.getSharedPreferences("meetube_app", Context.MODE_PRIVATE).getBoolean("thread_lines", true);
    }

    public static void setOn(@NonNull Context context, boolean on) {
        context.getSharedPreferences("meetube_app", Context.MODE_PRIVATE).edit().putBoolean("thread_lines", on).apply();
    }

    /** How far each level of the thread steps in. */
    static final int INDENT_DP = 32;

    private final CommentsAdapter mAdapter;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private final int mAlpha;
    private final float mDp;

    ThreadLines(@NonNull RecyclerView list, @NonNull CommentsAdapter adapter) {
        mAdapter = adapter;
        mDp = list.getResources().getDisplayMetrics().density;
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(1.5f * mDp);
        mPaint.setStrokeCap(Paint.Cap.ROUND);
        mPaint.setColor(ContextCompat.getColor(list.getContext(), R.color.mobile_color_on_surface_secondary));
        mAlpha = Math.round(mPaint.getAlpha() * 0.45f);
    }

    @Override
    public void onDrawOver(@NonNull Canvas canvas, @NonNull RecyclerView list, @NonNull RecyclerView.State state) {
        boolean rtl = ViewCompat.getLayoutDirection(list) == ViewCompat.LAYOUT_DIRECTION_RTL;
        float half = list.getResources().getDimensionPixelSize(R.dimen.mobile_comment_avatar) / 2f;
        float gap = 4 * mDp;
        float radius = 10 * mDp;
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            int position = list.getChildAdapterPosition(row);
            if (position == RecyclerView.NO_POSITION) {
                continue;
            }
            int depth = mAdapter.threadDepth(position);
            boolean rootsAfter = mAdapter.threadRootsAfter(position);
            if (depth == 0 && !rootsAfter) {
                continue;
            }
            mPaint.setAlpha(Math.round(mAlpha * row.getAlpha()));
            float top = row.getTop() + row.getTranslationY();
            float bottom = row.getBottom() + row.getTranslationY();
            View avatar = row.findViewById(R.id.comment_avatar);
            // x of a line: the middle of the avatar at that level, measured from the row's start.
            float spine = x(row, rtl, 12 * mDp + half);
            float branch = x(row, rtl, (12 + INDENT_DP) * mDp + half);
            if (depth == 0) { // the page's comment, or its "N replies" line
                float from = avatar != null ? top + avatar.getBottom() + gap : top;
                canvas.drawLine(spine, from, spine, bottom, mPaint);
                continue;
            }
            float middle = top + avatar.getTop() + avatar.getHeight() / 2f;
            float into = x(row, rtl, (12 + INDENT_DP * depth) * mDp - gap);
            float from = depth == 1 ? spine : branch;
            curve(canvas, from, top, middle, into, radius, rtl);
            if (rootsAfter) {
                canvas.drawLine(spine, depth == 1 ? middle - radius : top, spine, bottom, mPaint);
            }
            if (mAdapter.threadBranchGoesOn(position)) {
                canvas.drawLine(branch, depth == 1 ? top + avatar.getBottom() + gap : middle - radius,
                        branch, bottom, mPaint);
            }
        }
    }

    /** Down from the row's top, then round into the avatar. */
    private void curve(Canvas canvas, float x, float top, float y, float into, float radius, boolean rtl) {
        float turn = rtl ? -radius : radius;
        mPath.reset();
        mPath.moveTo(x, top);
        mPath.lineTo(x, y - radius);
        mPath.quadTo(x, y, x + turn, y);
        mPath.lineTo(into, y);
        canvas.drawPath(mPath, mPaint);
    }

    private static float x(View row, boolean rtl, float fromStart) {
        return rtl ? row.getRight() - fromStart : row.getLeft() + fromStart;
    }
}
