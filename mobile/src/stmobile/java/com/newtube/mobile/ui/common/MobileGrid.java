package com.newtube.mobile.ui.common;

import android.content.Context;
import android.content.res.Configuration;
import android.util.DisplayMetrics;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.core.util.Predicate;

import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared feed/grid column math (Home, Search, Channel — was copy-pasted per activity).
 *
 * One full-width card per row on phone portrait (tester feedback: "bigger videos",
 * YouTube-style), ~460dp per column beyond that → 2 columns on phone landscape and on a
 * 10" tablet held upright. A window 1200dp or wider (a tablet sideways) gets a column per
 * 320dp: 4 on a 10" tablet, as YouTube's tablet grid (issue #254). A tablet (smallest width
 * 600dp or more) gets that column per 320dp at any width, so a dense tablet sideways (~1024dp)
 * shows 3 columns, not 2 giant ones (issue #616).
 */
public final class MobileGrid {
    private MobileGrid() {
    }

    public static int computeSpanCount(Context context) {
        Configuration configuration = context.getResources().getConfiguration();
        if (configuration.screenWidthDp != Configuration.SCREEN_WIDTH_DP_UNDEFINED) {
            return computeSpanCountForWidthDp(configuration.screenWidthDp, configuration.smallestScreenWidthDp);
        }

        // Old devices/configuration contexts can omit screenWidthDp. Keep a metrics fallback for
        // them, but prefer Configuration above: display metrics can briefly retain the player's
        // landscape/PiP window while another Activity is being brought back to the foreground.
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        int widthDp = Math.round(metrics.widthPixels / metrics.density);
        return computeSpanCountForWidthDp(widthDp);
    }

    /**
     * Configuration-callback variant. Using the callback payload avoids reading display metrics
     * that may still describe the window from before a fullscreen/PiP transition.
     */
    public static int computeSpanCount(Configuration configuration) {
        if (configuration == null
                || configuration.screenWidthDp == Configuration.SCREEN_WIDTH_DP_UNDEFINED) {
            return 1;
        }
        return computeSpanCountForWidthDp(configuration.screenWidthDp, configuration.smallestScreenWidthDp);
    }

    /**
     * A card as wide as the grid (the Shorts row, a post, a channel) that comes mid-line waits until
     * the next cards fill that line, so no hole is left beside the last ones. One column: as they are.
     */
    public static <T> List<T> fillLines(List<T> cards, int columns, Predicate<T> wide) {
        if (columns < 2) {
            return cards;
        }
        List<T> filled = new ArrayList<>(cards.size());
        List<T> waiting = new ArrayList<>();
        int column = 0;
        for (T card : cards) {
            if (wide.test(card)) {
                waiting.add(card);
            } else {
                filled.add(card);
                column = (column + 1) % columns;
            }
            if (column == 0) {
                filled.addAll(waiting);
                waiting.clear();
            }
        }
        filled.addAll(waiting);
        return filled;
    }

    private static final int SKELETON_LINES = 5;

    /** MEETUBE(tablet): mobile_feed_skeleton's ghosts stand in the grid's own columns, not one huge card to a line. */
    public static void fitSkeleton(ViewGroup skeleton, int columns) {
        if (PageWidth.isTablet(skeleton.getContext()) && skeletonColumns(skeleton) != columns) {
            List<View> cards = new ArrayList<>();
            while (cards.size() < columns * SKELETON_LINES) {
                ViewGroup copy = (ViewGroup) LayoutInflater.from(skeleton.getContext())
                        .inflate(R.layout.mobile_feed_skeleton, skeleton, false);
                while (copy.getChildCount() > 0) {
                    cards.add(copy.getChildAt(0));
                    copy.removeViewAt(0);
                }
            }
            skeleton.removeAllViews();
            for (int line = 0; line < SKELETON_LINES; line++) {
                LinearLayout row = new LinearLayout(skeleton.getContext());
                for (int i = 0; i < columns; i++) {
                    View card = cards.get(line * columns + i);
                    LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) card.getLayoutParams();
                    lp.width = 0;
                    lp.weight = 1;
                    row.addView(card);
                }
                skeleton.addView(row, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            }
            return; // laid out first, then called again for the 16:9 thumbs
        }
        for (int i = 0; i < skeleton.getChildCount(); i++) {
            ViewGroup child = (ViewGroup) skeleton.getChildAt(i);
            if (isLine(child)) {
                for (int j = 0; j < child.getChildCount(); j++) {
                    fitThumb((ViewGroup) child.getChildAt(j));
                }
            } else {
                fitThumb(child);
            }
        }
    }

    private static int skeletonColumns(ViewGroup skeleton) {
        ViewGroup first = (ViewGroup) skeleton.getChildAt(0);
        return first != null && isLine(first) ? first.getChildCount() : 1;
    }

    private static boolean isLine(ViewGroup child) {
        return ((LinearLayout) child).getOrientation() == LinearLayout.HORIZONTAL;
    }

    private static void fitThumb(ViewGroup card) {
        View thumb = card.getChildAt(0);
        int height = card.getWidth() * 9 / 16;
        if (height > 0 && thumb.getLayoutParams().height != height) {
            thumb.getLayoutParams().height = height;
            thumb.requestLayout();
        }
    }

    static int computeSpanCountForWidthDp(int widthDp, int smallestWidthDp) {
        int span = computeSpanCountForWidthDp(widthDp);
        // SMALLEST_SCREEN_WIDTH_DP_UNDEFINED is 0, so an unknown smallest width stays on the phone rule
        return smallestWidthDp >= 600 ? Math.max(span, widthDp / 320) : span;
    }

    static int computeSpanCountForWidthDp(int widthDp) {
        if (widthDp >= 1200) {
            return widthDp / 320;
        }
        return Math.max(1, Math.round(widthDp / 460f));
    }
}
