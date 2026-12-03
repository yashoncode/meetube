package com.newtube.mobile.ui.common;

import android.view.View;
import android.view.ViewTreeObserver;

import androidx.recyclerview.widget.RecyclerView;

/**
 * NEWTUBE(motion): hands a list over from its loading skeleton to its first cards. The skeleton
 * fades out only once the cards are laid out under it, and those first cards skip the item
 * animator's own fade-in: faded together, both were half transparent at once and the screen dipped
 * to the background for ~150 ms (cold start, Pixel 9 and emulator).
 */
public final class SkeletonReveal {
    /** A list that never lays out its cards (an error lands meanwhile) still loses the skeleton. */
    private static final long WAIT_MS = 400;

    private SkeletonReveal() {
    }

    /**
     * Fade {@code skeleton} out over {@code grid}'s first cards, then run {@code onGone} (which
     * hides it). {@code stillWanted} is asked again once the cards are in: false = a new load put
     * the skeleton back meanwhile, leave it.
     */
    public static void fadeOverCards(@androidx.annotation.Nullable View skeleton, RecyclerView grid, Condition stillWanted, Runnable onGone) {
        if (grid.getChildCount() > 0 && !grid.hasPendingAdapterUpdates()) {
            fade(skeleton, grid, onGone);
            return;
        }
        RecyclerView.ItemAnimator animator = grid.getItemAnimator();
        grid.setItemAnimator(null); // decided at layout: the first cards appear whole
        boolean[] done = {false};
        Runnable reveal = () -> {
            if (done[0]) {
                return;
            }
            done[0] = true;
            if (grid.getItemAnimator() == null) {
                grid.setItemAnimator(animator);
            }
            if (stillWanted.holds()) {
                fade(skeleton, grid, onGone);
            }
        };
        grid.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                if (done[0]) {
                    removeSelf();
                    return true;
                }
                if (grid.getChildCount() == 0 || grid.hasPendingAdapterUpdates()) {
                    return true; // not yet
                }
                removeSelf();
                // This frame draws the cards under the still-opaque skeleton; the fade starts next.
                grid.post(reveal);
                return true;
            }

            private void removeSelf() {
                ViewTreeObserver observer = grid.getViewTreeObserver();
                if (observer.isAlive()) {
                    observer.removeOnPreDrawListener(this);
                }
            }
        });
        grid.postDelayed(reveal, WAIT_MS);
    }

    private static void fade(@androidx.annotation.Nullable View skeleton, RecyclerView grid, Runnable onGone) {
        if (skeleton != null) {
            skeleton.animate().cancel();
        }
        popCards(grid, skeleton, onGone);
    }

    /**
     * MEETUBE(card pop-in): the first cards rise into place one after another (fade, a short lift and
     * a slight grow) while {@code skeleton} (may be null) fades away, then {@code onGone} runs. One
     * clock for all, and a frame counts at most 20 ms: a cold start stalls the main thread ~200 ms
     * right here, and a time-based animation jumped to its end, so the cards still landed at once.
     */
    public static void popCards(RecyclerView grid, @androidx.annotation.Nullable View skeleton,
                                @androidx.annotation.Nullable Runnable onGone) {
        grid.animate().cancel();
        grid.setAlpha(1f);
        float lift = 24 * grid.getResources().getDisplayMetrics().density;
        android.view.animation.Interpolator ease = new android.view.animation.DecelerateInterpolator(2f);
        int count = grid.getChildCount();
        View[] cards = new View[count];
        for (int i = 0; i < count; i++) {
            cards[i] = grid.getChildAt(i);
            cards[i].animate().cancel();
        }
        // the skeleton is drawn over the cards: it clears first, or the rising cards show through its
        // grey blocks (a muddy double image); the cards start as it is nearly gone
        long each = 360, gap = 55, skeletonMs = skeleton != null ? 110 : 0, lead = skeleton != null ? 80 : 0;
        long total = Math.max(skeletonMs, lead + each + gap * Math.min(Math.max(count - 1, 0), 8));
        float startSkeleton = skeleton != null ? skeleton.getAlpha() : 0f;
        long[] played = new long[1];
        android.animation.TimeAnimator pop = new android.animation.TimeAnimator();
        pop.setTimeListener((anim, totalMs, delta) -> {
            played[0] += Math.min(delta, 20);
            long now = Math.min(played[0], total);
            for (int i = 0; i < count; i++) {
                float f = Math.max(0f, Math.min(1f, (now - lead - gap * Math.min(i, 8)) / (float) each));
                float e = ease.getInterpolation(f);
                View card = cards[i];
                card.setAlpha(e);
                card.setTranslationY(lift * (1f - e));
                card.setScaleX(0.96f + 0.04f * e);
                card.setScaleY(0.96f + 0.04f * e);
            }
            if (skeleton != null) {
                skeleton.setAlpha(startSkeleton * (1f - Math.min(1f, now / (float) Math.max(1, skeletonMs))));
            }
            if (now >= total) {
                anim.end();
            }
        });
        pop.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                for (View card : cards) {
                    card.setAlpha(1f);
                    card.setTranslationY(0f);
                    card.setScaleX(1f);
                    card.setScaleY(1f);
                }
                if (onGone != null) {
                    onGone.run();
                }
            }
        });
        pop.start();
    }

    public interface Condition {
        boolean holds();
    }
}
