package com.newtube.mobile.ui.settings;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.playback.WatchLook;

import java.util.List;

/** Settings > Player buttons: the buttons under the video, dragged into any order (#393). YouSectionEditor's cards. */
final class WatchButtonsEditor extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private final Context mContext;
    private final List<String> mItems;
    private final ItemTouchHelper mTouchHelper = new ItemTouchHelper(new Drag());

    static SettingsRow row(Context context) {
        return SettingsRow.custom(context.getString(R.string.mobile_settings_watch_buttons_order), (parent, page) -> {
            RecyclerView list = new RecyclerView(parent.getContext());
            list.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            list.setLayoutManager(new LinearLayoutManager(parent.getContext()));
            list.setNestedScrollingEnabled(false);
            list.setOverScrollMode(View.OVER_SCROLL_NEVER);
            WatchButtonsEditor editor = new WatchButtonsEditor(parent.getContext());
            list.setAdapter(editor);
            editor.mTouchHelper.attachToRecyclerView(list);
            return list;
        });
    }

    private WatchButtonsEditor(Context context) {
        mContext = context;
        mItems = WatchLook.watchOrder(context);
    }

    private String title(String button) {
        switch (button) {
            case "mobile_watch_like":
                return mContext.getString(R.string.mobile_watch_like) + " / " + mContext.getString(R.string.mobile_watch_dislike);
            case "mobile_watch_save": return mContext.getString(R.string.mobile_watch_save);
            case "mobile_watch_share": return mContext.getString(R.string.mobile_watch_share);
            case "mobile_watch_ask": return mContext.getString(R.string.mobile_ask);
            case "mobile_watch_music": return mContext.getString(R.string.mobile_lyrics);
            default: return mContext.getString(R.string.dialog_download);
        }
    }

    @Override
    public int getItemCount() {
        return mItems.size();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_mobile_you_section_editor, parent, false);
        view.findViewById(R.id.settings_row_switch).setVisibility(View.GONE);
        return new RecyclerView.ViewHolder(view) {};
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        String title = title(mItems.get(position));
        ((TextView) holder.itemView.findViewById(R.id.settings_row_title)).setText(title);
        holder.itemView.setContentDescription(title);
        holder.itemView.findViewById(R.id.you_section_grip).setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN
                    && holder.getBindingAdapterPosition() != RecyclerView.NO_POSITION) {
                mTouchHelper.startDrag(holder);
            }
            return true;
        });
    }

    private final class Drag extends ItemTouchHelper.SimpleCallback {
        Drag() {
            super(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
        }

        @Override
        public boolean onMove(@NonNull RecyclerView list, @NonNull RecyclerView.ViewHolder holder,
                              @NonNull RecyclerView.ViewHolder target) {
            int from = holder.getBindingAdapterPosition(), to = target.getBindingAdapterPosition();
            if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION || from == to) return false;
            mItems.add(to, mItems.remove(from));
            notifyItemMoved(from, to);
            Haptics.tick(list);
            WatchLook.setWatchOrder(mContext, mItems);
            return true;
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) {
        }
    }
}
