package com.newtube.mobile.ui.settings;

import android.annotation.SuppressLint;
import android.app.Activity;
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

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.playback.WatchLook;

import java.util.List;

/**
 * The rows of a player's menu (MeeTube's gear menu, MeeTune's More), dragged into any order. Saved as
 * they move ({@link WatchLook#arrangeMenu} reads it); Usual order forgets it.
 */
public final class MenuOrderDialog extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private final Context mContext;
    private final String mKey;
    private final List<String> mItems;
    private final ItemTouchHelper mTouchHelper = new ItemTouchHelper(new Drag());

    /** {@code labels}: the menu's rows by their name's string, in the usual order. */
    public static void show(Activity activity, String key, int[] labels) {
        MenuOrderDialog adapter = new MenuOrderDialog(activity, key, labels);
        RecyclerView list = new RecyclerView(activity);
        list.setLayoutManager(new LinearLayoutManager(activity));
        list.setAdapter(adapter);
        adapter.mTouchHelper.attachToRecyclerView(list);
        new MaterialAlertDialogBuilder(activity, R.style.MobileAlertDialog)
                .setTitle(R.string.mobile_settings_menu_order)
                .setView(list)
                .setNegativeButton(android.R.string.ok, null)
                .setNeutralButton(R.string.mobile_settings_menu_usual_order, (d, w) -> WatchLook.clearOrder(activity, key))
                .show();
    }

    private MenuOrderDialog(Context context, String key, int[] labels) {
        mContext = context;
        mKey = key;
        String[] names = new String[labels.length];
        for (int i = 0; i < labels.length; i++) names[i] = context.getResources().getResourceEntryName(labels[i]);
        mItems = WatchLook.order(context, key, names);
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

    @SuppressLint({"ClickableViewAccessibility", "DiscouragedApi"})
    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        int label = mContext.getResources().getIdentifier(mItems.get(position), "string", mContext.getPackageName());
        ((TextView) holder.itemView.findViewById(R.id.settings_row_title)).setText(label);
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
            WatchLook.setOrder(mContext, mKey, mItems);
            return true;
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) {
        }
    }
}
