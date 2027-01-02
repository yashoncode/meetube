package com.newtube.mobile.ui.common;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.View;
import android.view.ViewGroup;

/**
 * MEETUBE(tablet): a page of rows keeps a readable width in the middle of a tablet held sideways,
 * its switches near their names, instead of running edge to edge. Nothing changes on a phone.
 */
public final class PageWidth {
    private static final int MAX_DP = 840;

    private PageWidth() {
    }

    /**
     * By the screen itself: with the player docked, Android calls a page that is just opening 259dp
     * wide (the floating window's size), and it kept a phone's layout.
     */
    public static boolean isTablet(Context context) {
        DisplayMetrics screen = new DisplayMetrics();
        context.getApplicationContext().getSystemService(DisplayManager.class)
                .getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(screen);
        return Math.min(screen.widthPixels, screen.heightPixels) >= 600 * screen.density;
    }

    /** The screen's width in this context's own dp (they follow UI scale, screenWidthDp does not). */
    public static int widthDp(Context context) {
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        return Math.round(metrics.widthPixels / metrics.density);
    }

    /** The room left on each side of the page, in pixels. */
    public static int side(Context context) {
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        return isTablet(context) ? side(metrics.widthPixels, metrics.density) : 0;
    }

    static int side(int width, float density) {
        return Math.max(0, Math.round((width - MAX_DP * density) / 2));
    }

    /** Side padding for a list or column of rows, again when the tablet is turned. */
    public static void pad(View page) {
        int left = page.getPaddingLeft();
        int right = page.getPaddingRight();
        follow(page, () -> {
            int side = side(page.getContext());
            if (page.getPaddingLeft() != left + side) {
                page.setPadding(left + side, page.getPaddingTop(), right + side, page.getPaddingBottom());
            }
        });
    }

    /** The same for a bar that floats over the rows: margins. */
    public static void inset(View bar) {
        ViewGroup.MarginLayoutParams first = (ViewGroup.MarginLayoutParams) bar.getLayoutParams();
        int start = first.getMarginStart();
        int end = first.getMarginEnd();
        follow(bar, () -> {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) bar.getLayoutParams();
            int side = side(bar.getContext());
            if (lp.getMarginStart() != start + side) {
                lp.setMarginStart(start + side);
                lp.setMarginEnd(end + side);
                bar.setLayoutParams(lp);
            }
        });
    }

    private static void follow(View view, Runnable apply) {
        apply.run();
        view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol) {
                v.post(apply);
            }
        });
    }
}
