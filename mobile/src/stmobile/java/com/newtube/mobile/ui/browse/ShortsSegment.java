package com.newtube.mobile.ui.browse;

import android.view.LayoutInflater;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Glass;
import com.newtube.mobile.ui.common.GlassChipTrack;
import com.newtube.mobile.ui.common.GlassDrawable;

import java.util.Arrays;

/**
 * MEETUBE(feed segment): the All | Videos | Shorts pill at the top of Subscriptions and of a
 * channel pinned to You, the playlist page's control; History's adds Music. One row in front of
 * the cards, or none.
 */
class ShortsSegment extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    static final int ALL = 0;
    static final int VIDEOS = 1;
    static final int SHORTS = 2;
    static final int MUSIC = 3;

    interface Picked {
        void onPicked(int filter);
    }

    private final Picked mPicked;
    private boolean mShown;
    private int mFilter = ALL;
    private boolean mMusic;

    ShortsSegment(Picked picked) {
        mPicked = picked;
    }

    int filter() {
        return mFilter;
    }

    /** Shown or not, with History's Music chip or without; a new page starts on All. */
    void show(boolean shown, boolean reset, boolean music) {
        if (reset || indexOf(mFilter) < 0) {
            mFilter = ALL;
        }
        if (music != mMusic) {
            mMusic = music;
            if (shown && mShown) {
                notifyItemChanged(0); // its chips change: a holder of the other kind
            }
        }
        if (shown != mShown) {
            mShown = shown;
            if (shown) {
                notifyItemInserted(0);
            } else {
                notifyItemRemoved(0);
            }
        } else if (shown && reset) {
            notifyItemChanged(0);
        }
    }

    @Override
    public int getItemCount() {
        return mShown ? 1 : 0;
    }

    /** MEETUBE(issue #309): Settings > Chips style, as on Home and Search (it was always the segment, YouTube mode's tabs). */
    @Override
    public int getItemViewType(int position) {
        return Glass.chipStyle(mContext) * 2 + (mMusic ? 1 : 0) + (shortsOff() ? 1000 : 0);
    }

    private boolean shortsOff() {
        return mContext != null && com.newtube.mobile.ui.common.ShortsFilter.off(mContext);
    }

    /** The chips' filters, in order: with Shorts off (Settings > Advanced) Videos and Shorts go, All is the same. */
    private int[] filters() {
        boolean shorts = !shortsOff();
        if (mMusic) {
            return shorts ? new int[] {ALL, VIDEOS, SHORTS, MUSIC} : new int[] {ALL, MUSIC};
        }
        return shorts ? new int[] {ALL, VIDEOS, SHORTS} : new int[] {ALL};
    }

    private int indexOf(int filter) {
        int[] filters = filters();
        for (int i = 0; i < filters.length; i++) {
            if (filters[i] == filter) return i;
        }
        return -1;
    }

    private int[] labels() {
        int[] names = {R.string.mobile_playlist_filter_all, R.string.mobile_playlist_filter_videos,
                R.string.mobile_playlist_filter_shorts, R.string.header_music};
        int[] filters = filters();
        int[] labels = new int[filters.length];
        for (int i = 0; i < filters.length; i++) {
            labels[i] = names[filters[i]];
        }
        return labels;
    }

    private android.content.Context mContext;

    @Override
    public void onAttachedToRecyclerView(@NonNull RecyclerView recyclerView) {
        mContext = recyclerView.getContext();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        float dp = parent.getResources().getDisplayMetrics().density;
        FrameLayout frame = new FrameLayout(parent.getContext());
        frame.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        frame.setPadding(Math.round(12 * dp), Math.round(4 * dp), Math.round(12 * dp), Math.round(8 * dp));
        int[] labels = labels();
        if (viewType % 1000 / 2 == Glass.CHIPS_PILLS) {
            LinearLayout row = new LinearLayout(parent.getContext());
            for (int i = 0; i < labels.length; i++) {
                TextView chip = (TextView) LayoutInflater.from(parent.getContext())
                        .inflate(R.layout.mobile_search_chip, row, false);
                chip.setText(labels[i]);
                GlassDrawable.applyPage(chip, null, 0);
                chip.setTag(chip.getBackground());
                int filter = filters()[i];
                chip.setOnClickListener(v -> {
                    mFilter = filter;
                    notifyItemChanged(0);
                    mPicked.onPicked(filter);
                });
                row.addView(chip);
            }
            frame.addView(row);
            return new RecyclerView.ViewHolder(frame) {
            };
        }
        GlassChipTrack track = new GlassChipTrack(parent.getContext());
        track.setGlassSource(null);
        java.util.List<String> chips = new java.util.ArrayList<>();
        for (int label : labels) {
            chips.add(parent.getContext().getString(label));
        }
        track.setChips(chips);
        int[] filters = filters();
        track.setOnPicked(index -> {
            mFilter = filters[index];
            mPicked.onPicked(mFilter);
        });
        frame.addView(track, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(44 * dp)));
        return new RecyclerView.ViewHolder(frame) {
        };
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        android.view.View child = ((ViewGroup) holder.itemView).getChildAt(0);
        if (child instanceof GlassChipTrack) {
            ((GlassChipTrack) child).setSelected(indexOf(mFilter));
            return;
        }
        ViewGroup row = (ViewGroup) child;
        android.content.Context context = row.getContext();
        for (int i = 0; i < row.getChildCount(); i++) {
            // The picked chip is the solid pill (as Search's), the rest glass.
            TextView chip = (TextView) row.getChildAt(i);
            boolean picked = i == indexOf(mFilter);
            if (picked) {
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setCornerRadius(18 * context.getResources().getDisplayMetrics().density);
                bg.setColor(GlassDrawable.pickedPill(context));
                chip.setBackground(bg);
            } else {
                chip.setBackground((android.graphics.drawable.Drawable) chip.getTag());
            }
            chip.setTextColor(picked ? GlassDrawable.pickedInk(context) : GlassDrawable.pageInk(context));
        }
    }
}
