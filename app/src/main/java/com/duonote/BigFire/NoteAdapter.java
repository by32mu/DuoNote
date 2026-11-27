package com.duonote.BigFire;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class NoteAdapter extends RecyclerView.Adapter<NoteAdapter.VH> {

    public interface Listener {
        void onOpen(NoteStore.Note note);

        void onMenu(NoteStore.Note note, View anchor);

        /** 多选模式下勾选数量变化。 */
        void onSelectionChanged(int count);
    }

    private final List<NoteStore.Note> items = new ArrayList<>();
    private final Set<String> selected = new LinkedHashSet<>();
    private final Listener listener;
    private boolean selecting;
    private boolean grid;

    public NoteAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setGrid(boolean on) {
        grid = on;
        notifyDataSetChanged();
    }

    public void submit(List<NoteStore.Note> notes) {
        items.clear();
        items.addAll(notes);
        if (selecting) {
            selected.retainAll(ids());
        }
        notifyDataSetChanged();
    }

    private Set<String> ids() {
        Set<String> all = new LinkedHashSet<>();
        for (NoteStore.Note n : items) {
            all.add(n.id);
        }
        return all;
    }

    public boolean isSelecting() {
        return selecting;
    }

    public void setSelecting(boolean on, String initialId) {
        selecting = on;
        selected.clear();
        if (on && initialId != null) {
            selected.add(initialId);
        }
        notifyDataSetChanged();
        if (on) {
            listener.onSelectionChanged(selected.size());
        }
    }

    public int selectedCount() {
        return selected.size();
    }

    public List<String> selectedIds() {
        return new ArrayList<>(selected);
    }

    public boolean allSelected() {
        return !items.isEmpty() && selected.size() == items.size();
    }

    /** 全选 / 全不选切换。 */
    public void toggleSelectAll() {
        if (allSelected()) {
            selected.clear();
        } else {
            selected.addAll(ids());
        }
        notifyDataSetChanged();
        listener.onSelectionChanged(selected.size());
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_note, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        NoteStore.Note n = items.get(position);
        boolean checked = selected.contains(n.id);
        applyGridMetrics(holder.itemView, position % 2);
        holder.title.setText(n.displayTitle());
        String preview = n.preview();
        holder.preview.setText(preview.isEmpty() ? "空白笔记" : preview);
        holder.preview.setVisibility(View.VISIBLE);
        holder.time.setText(Ui.noteTime(n.updatedAt));
        holder.count.setText(Ui.countText(n.body, n.draft));
        holder.check.setVisibility(selecting ? View.VISIBLE : View.GONE);
        holder.check.setImageResource(checked ? R.drawable.ic_check_on : R.drawable.ic_check_off);
        holder.itemView.setBackgroundResource(checked
                ? R.drawable.bg_glass_card_sel : R.drawable.bg_glass_card_ripple);
        holder.itemView.setOnClickListener(v -> {
            if (selecting) {
                toggle(holder, n);
            } else {
                listener.onOpen(n);
            }
        });
        holder.itemView.setOnLongClickListener(v -> {
            if (!selecting) {
                listener.onMenu(n, v);
            }
            return true;
        });
    }

    /**
     * 宫格模式：左列贴屏幕左边、右列贴屏幕右边，与列表模式左右边缘对齐；
     * 两列中间保留 10dp 间距，内边距收窄、统一最小高度。
     */
    private void applyGridMetrics(View itemView, int column) {
        float d = itemView.getResources().getDisplayMetrics().density;
        ViewGroup.LayoutParams raw = itemView.getLayoutParams();
        if (raw instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) raw;
            int gap = grid ? (int) (5 * d) : 0;
            lp.leftMargin = column == 1 ? gap : 0;
            lp.rightMargin = column == 0 ? gap : 0;
            lp.bottomMargin = (int) (10 * d);
            itemView.setLayoutParams(lp);
        }
        int ph = (int) ((grid ? 14 : 18) * d);
        int pv = (int) (16 * d);
        itemView.setPadding(ph, pv, ph, pv);
        itemView.setMinimumHeight(grid ? (int) (132 * d) : 0);
    }

    private void toggle(VH holder, NoteStore.Note n) {
        if (!selected.remove(n.id)) {
            selected.add(n.id);
        }
        int pos = holder.getBindingAdapterPosition();
        if (pos != RecyclerView.NO_POSITION) {
            notifyItemChanged(pos);
        }
        listener.onSelectionChanged(selected.size());
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final TextView title;
        final TextView preview;
        final TextView time;
        final TextView count;
        final ImageView check;

        VH(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.noteTitle);
            preview = itemView.findViewById(R.id.notePreview);
            time = itemView.findViewById(R.id.noteTime);
            count = itemView.findViewById(R.id.noteCount);
            check = itemView.findViewById(R.id.selCheck);
        }
    }
}
