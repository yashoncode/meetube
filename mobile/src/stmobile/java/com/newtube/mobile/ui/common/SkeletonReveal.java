package com.newtube.mobile.ui.common;

import android.view.View;
import android.view.ViewGroup;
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
            trace("cards ready, pop now children=" + grid.getChildCount());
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
            trace("waited for cards, pop children=" + grid.getChildCount() + " pending=" + grid.hasPendingAdapterUpdates());
            if (grid.getItemAnimator() == null) {
                grid.setItemAnimator(animator);
            }
            if (stillWanted.holds()) {
                fade(skeleton, grid, onGone);
            } else {
                trace("waited for cards, a newer load took over");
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
                // Hidden before this frame draws them: the skeleton paints only its grey blocks, and
                // whole cards showed through its gaps for two frames, then vanished as the pop took
                // them (vivo, cold start, runs 4 and 16). The pop starts next frame.
                for (int i = 0; i < grid.getChildCount(); i++) {
                    grid.getChildAt(i).setAlpha(0f);
                }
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
        trace("waiting for cards children=" + grid.getChildCount() + " pending=" + grid.hasPendingAdapterUpdates());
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
            cards[i].setAlpha(0f); // from now, not from the first tick: no frame shows them whole
        }
        // Faded out as a whole before the cards rose, the skeleton left the screen dipping to the
        // background between them (vivo, cold start, 3 runs of 5). A shimmer skeleton now hands over
        // block by block, and drops BEHIND the grid for it (its layout draws it on top): each card
        // fades in over its grey block, which leaves under it (BLOCK_SHARE of the card's rise).
        // Left on top, the grey veiled the rising picture (a washed-out, muddy frame).
        // Any other skeleton (a RecyclerView peek, whose children get recycled) still fades whole.
        View[] blocks = skeleton instanceof ShimmerLinearLayout && count > 0 && canSinkUnderGrid(skeleton)
                ? blocksOf((ViewGroup) skeleton) : new View[0];
        int[] owner = ownersOf(blocks, cards);
        boolean whole = skeleton != null && blocks.length == 0;
        long each = 360, gap = 55, skeletonMs = whole ? 110 : 0, lead = whole ? 80 : 0;
        long total = Math.max(skeletonMs, lead + each + gap * Math.min(Math.max(count - 1, 0), 8));
        float startSkeleton = skeleton != null ? skeleton.getAlpha() : 0f;
        long[] played = new long[1];
        RevealLog log = RevealLog.start(grid, cards, blocks, owner, skeleton);
        // Pages keep landing while the cards rise, and one that brings a new copy of an on-screen
        // video made the item animator swap in a NEW card view, outside this pop and drawn whole
        // (logged on the vivo: "attach @p2 NEW a1.0" mid-pop). Rebound in place, the pop keeps it.
        androidx.recyclerview.widget.SimpleItemAnimator inPlace =
                grid.getItemAnimator() instanceof androidx.recyclerview.widget.SimpleItemAnimator
                        && ((androidx.recyclerview.widget.SimpleItemAnimator) grid.getItemAnimator()).getSupportsChangeAnimations()
                        ? (androidx.recyclerview.widget.SimpleItemAnimator) grid.getItemAnimator() : null;
        if (inPlace != null) {
            inPlace.setSupportsChangeAnimations(false);
        }
        if (blocks.length > 0) {
            skeleton.setTranslationZ(-1f); // under its siblings (no backgrounds there), so under the grid
        }
        android.animation.TimeAnimator pop = new android.animation.TimeAnimator();
        pop.setTimeListener((anim, totalMs, delta) -> {
            if (log != null) {
                log.tick(delta);
            }
            played[0] += Math.min(delta, 20);
            long now = Math.min(played[0], total);
            float[] rise = new float[count];
            for (int i = 0; i < count; i++) {
                float f = Math.max(0f, Math.min(1f, (now - lead - gap * Math.min(i, 8)) / (float) each));
                rise[i] = f;
                float e = ease.getInterpolation(f);
                View card = cards[i];
                card.setAlpha(e);
                card.setTranslationY(lift * (1f - e));
                card.setScaleX(0.96f + 0.04f * e);
                card.setScaleY(0.96f + 0.04f * e);
            }
            for (int j = 0; j < blocks.length; j++) {
                blocks[j].setAlpha(1f - Math.min(1f, rise[owner[j]] / BLOCK_SHARE));
            }
            if (whole) {
                skeleton.setAlpha(startSkeleton * (1f - Math.min(1f, now / (float) Math.max(1, skeletonMs))));
            }
            if (now >= total) {
                anim.end();
            }
        });
        pop.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (inPlace != null) {
                    inPlace.setSupportsChangeAnimations(true);
                }
                for (View card : cards) {
                    card.setAlpha(1f);
                    card.setTranslationY(0f);
                    card.setScaleX(1f);
                    card.setScaleY(1f);
                }
                if (onGone != null) {
                    onGone.run();
                }
                for (View block : blocks) {
                    block.setAlpha(1f); // after onGone hid the skeleton, so it never shows again
                }
                if (blocks.length > 0) {
                    skeleton.setTranslationZ(0f);
                }
                if (log != null) {
                    log.end(played[0]);
                }
            }
        });
        pop.start();
    }

    /** Share of a card's rise its skeleton block (under the card) takes to fade out: ~200 ms. */
    private static final float BLOCK_SHARE = 0.55f;

    /**
     * Whether the skeleton can drop behind the grid for the block handoff: no shown sibling paints a
     * background that would then cover it. Search's results sit in an opaque GlassSource, which hid the
     * whole skeleton in one frame (a black flash before the cards rose); it fades whole there instead.
     * ponytail: siblings only, a sibling's own children with backgrounds would still cover it.
     */
    private static boolean canSinkUnderGrid(View skeleton) {
        if (!(skeleton.getParent() instanceof ViewGroup)) {
            return false;
        }
        ViewGroup parent = (ViewGroup) skeleton.getParent();
        for (int i = 0; i < parent.getChildCount(); i++) {
            View sibling = parent.getChildAt(i);
            if (sibling != skeleton && sibling.getVisibility() == View.VISIBLE && sibling.getBackground() != null) {
                return false;
            }
        }
        return true;
    }

    private static View[] blocksOf(ViewGroup skeleton) {
        View[] blocks = new View[skeleton.getChildCount()];
        for (int j = 0; j < blocks.length; j++) {
            blocks[j] = skeleton.getChildAt(j);
        }
        return blocks;
    }

    /**
     * Each block's card: the first that reaches below the block's top (on screen), else the last.
     * By position, not index: a wide grid puts two or three cards beside one single-column block.
     */
    private static int[] ownersOf(View[] blocks, View[] cards) {
        int[] owner = new int[blocks.length];
        int[] at = new int[2];
        for (int j = 0; j < blocks.length; j++) {
            blocks[j].getLocationInWindow(at);
            int blockTop = at[1];
            owner[j] = cards.length - 1;
            for (int i = 0; i < cards.length; i++) {
                cards[i].getLocationInWindow(at);
                if (at[1] + cards[i].getHeight() > blockTop + 1) {
                    owner[j] = i;
                    break;
                }
            }
        }
        return owner;
    }

    /**
     * DEBUG builds only (NetPath tag, "reveal"): what the pop grabbed and everything that changes
     * the list under it, hunting a cold start where the cards showed whole for two frames, went
     * black and then rose (vivo, 1 run of 5).
     */
    private static final class RevealLog {
        private final RecyclerView mGrid;
        private final java.util.Set<View> mCards;
        private final long mT0 = android.os.SystemClock.uptimeMillis();
        private int mTicks;
        private final RecyclerView.OnChildAttachStateChangeListener mAttach;
        private final RecyclerView.AdapterDataObserver mData;

        @androidx.annotation.Nullable
        static RevealLog start(RecyclerView grid, View[] cards, View[] blocks, int[] owner,
                               @androidx.annotation.Nullable View skeleton) {
            if (!com.liskovsoft.smartyoutubetv2.tv.BuildConfig.DEBUG) {
                return null;
            }
            return new RevealLog(grid, cards, blocks, owner, skeleton);
        }

        private RevealLog(RecyclerView grid, View[] cards, View[] blocks, int[] owner, @androidx.annotation.Nullable View skeleton) {
            mGrid = grid;
            mCards = new java.util.HashSet<>(java.util.Arrays.asList(cards));
            StringBuilder s = new StringBuilder("reveal pop start @").append(mT0).append(" cards=").append(cards.length)
                    .append(" gridAlpha=").append(grid.getAlpha())
                    .append(" pending=").append(grid.hasPendingAdapterUpdates())
                    .append(" animator=").append(grid.getItemAnimator() != null)
                    .append(" skeleton=").append(skeleton == null ? "none" : skeleton.getClass().getSimpleName()
                            + "/a" + skeleton.getAlpha() + "/v" + skeleton.getVisibility())
                    .append(" [");
            for (View card : cards) {
                s.append(' ').append(id(card)).append("@p").append(grid.getChildAdapterPosition(card))
                        .append("/a").append(card.getAlpha()).append("/y").append(card.getTop());
            }
            s.append(" ] owners=").append(java.util.Arrays.toString(owner)).append(" blocks=").append(blocks.length);
            log(s.toString());
            mAttach = new RecyclerView.OnChildAttachStateChangeListener() {
                @Override
                public void onChildViewAttachedToWindow(View view) {
                    child("attach", view);
                }

                @Override
                public void onChildViewDetachedFromWindow(View view) {
                    child("detach", view);
                }
            };
            grid.addOnChildAttachStateChangeListener(mAttach);
            mData = new RecyclerView.AdapterDataObserver() {
                @Override
                public void onChanged() {
                    log("reveal data changed (all)");
                }

                @Override
                public void onItemRangeChanged(int start, int n) {
                    log("reveal data changed " + start + "+" + n);
                }

                @Override
                public void onItemRangeInserted(int start, int n) {
                    log("reveal data inserted " + start + "+" + n);
                }

                @Override
                public void onItemRangeRemoved(int start, int n) {
                    log("reveal data removed " + start + "+" + n);
                }

                @Override
                public void onItemRangeMoved(int from, int to, int n) {
                    log("reveal data moved " + from + "->" + to);
                }
            };
            if (grid.getAdapter() != null) {
                grid.getAdapter().registerAdapterDataObserver(mData);
            }
        }

        void tick(long delta) {
            mTicks++;
            if (delta > 50 || mTicks == 1) {
                log("reveal tick " + mTicks + " delta=" + delta + "ms gridAlpha=" + mGrid.getAlpha()
                        + " children=" + mGrid.getChildCount());
            }
        }

        void end(long played) {
            mGrid.removeOnChildAttachStateChangeListener(mAttach);
            if (mGrid.getAdapter() != null) {
                mGrid.getAdapter().unregisterAdapterDataObserver(mData);
            }
            log("reveal pop end ticks=" + mTicks + " played=" + played + "ms");
        }

        private void child(String what, View view) {
            log("reveal " + what + " " + id(view) + "@p" + mGrid.getChildAdapterPosition(view)
                    + (mCards.contains(view) ? " popping" : " NEW") + " a" + view.getAlpha());
        }

        private void log(String message) {
            com.liskovsoft.smartyoutubetv2.common.misc.NetPath.log(
                    "+" + (android.os.SystemClock.uptimeMillis() - mT0) + "ms " + message);
        }

        private static String id(View view) {
            return Integer.toHexString(System.identityHashCode(view));
        }
    }

    /** DEBUG builds only: one step of a list's skeleton hand-off (NetPath tag). */
    public static void trace(String step) {
        if (com.liskovsoft.smartyoutubetv2.tv.BuildConfig.DEBUG) {
            com.liskovsoft.smartyoutubetv2.common.misc.NetPath.log("reveal " + step + " @"
                    + android.os.SystemClock.uptimeMillis());
        }
    }

    public interface Condition {
        boolean holds();
    }
}
