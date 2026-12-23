package com.duonote.BigFire.liquidnote;

import com.duonote.BigFire.R;

import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class NoteAdapter extends RecyclerView.Adapter<NoteAdapter.VH> {

    public interface Listener {
        void onOpen(NoteStore.Note note);

        void onMenu(NoteStore.Note note, View anchor);

        /** 写作卡片头像被点击：选择照片 / 表情 / 恢复默认。 */
        void onAvatar(NoteStore.Note note, View anchor);

        /** 多选模式下勾选数量变化。 */
        void onSelectionChanged(int count);
    }

    private final List<NoteStore.Note> items = new ArrayList<>();
    private final Set<String> selected = new LinkedHashSet<>();
    private final Listener listener;
    private boolean selecting;
    private boolean grid;
    /** 液态皮肤·浅色：卡片换成参考版半透明玻璃。 */
    private boolean liquidGlass;
    /** 写作模式：卡片换成参考图的纵向书写排版。 */
    private boolean writing;
    /** 正常黑白皮肤：头像圆底跟随底部“+”按钮的柔和底色。 */
    private boolean solidSkin;
    /** 当前搜索词：非空时标题 / 预览 / 正文里的命中词高亮。 */
    private String query = "";
    /** 上一个 / 下一个跳转到的结果位置；-1 表示不高亮当前结果。 */
    private int focusPos = -1;

    private static final int TYPE_LIST = 0;
    private static final int TYPE_WRITING = 1;

    /** 酷安黄脸表情包张数（res/drawable-nodpi/ln_ka_01.png ... ln_ka_72.png）。 */
    public static final int KA_EMOJI_COUNT = 72;

    /** 第 index 个表情（0 起）对应的 drawable 资源；找不到返回 0。 */
    public static int kaEmojiRes(android.content.Context c, int index) {
        return c.getResources().getIdentifier(
                String.format(java.util.Locale.ROOT, "ln_ka_%02d", index + 1),
                "drawable", c.getPackageName());
    }

    public NoteAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setGrid(boolean on) {
        grid = on;
        notifyDataSetChanged();
    }

    public void setWriting(boolean on) {
        if (writing != on) {
            writing = on;
            notifyDataSetChanged();
        }
    }

    public void setLiquidGlass(boolean on) {
        if (liquidGlass != on) {
            liquidGlass = on;
            notifyDataSetChanged();
        }
    }

    public void setSolidSkin(boolean on) {
        if (solidSkin != on) {
            solidSkin = on;
            notifyDataSetChanged();
        }
    }

    public void submit(List<NoteStore.Note> notes) {
        items.clear();
        items.addAll(notes);
        focusPos = -1;
        if (selecting) {
            selected.retainAll(ids());
        }
        notifyDataSetChanged();
    }

    /** 搜索词：用于卡片文字高亮。调用后由 submit 统一刷新列表。 */
    public void setQuery(String q) {
        query = q == null ? "" : q.trim();
    }

    /** 当前跳转到的搜索结果位置；-1 表示取消高亮。 */
    public void setFocusPos(int pos) {
        if (focusPos == pos) {
            return;
        }
        int old = focusPos;
        focusPos = pos;
        if (old >= 0 && old < items.size()) {
            notifyItemChanged(old);
        }
        if (pos >= 0 && pos < items.size()) {
            notifyItemChanged(pos);
        }
    }

    /** 多选分享：按列表当前顺序返回选中的笔记。 */
    public List<NoteStore.Note> selectedNotesInOrder() {
        List<NoteStore.Note> out = new ArrayList<>();
        for (NoteStore.Note n : items) {
            if (selected.contains(n.id)) {
                out.add(n);
            }
        }
        return out;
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
        int layout = viewType == TYPE_WRITING ? R.layout.ln_item_writing : R.layout.ln_item_note;
        View v = LayoutInflater.from(parent.getContext()).inflate(layout, parent, false);
        return new VH(v);
    }

    @Override
    public int getItemViewType(int position) {
        return writing ? TYPE_WRITING : TYPE_LIST;
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        NoteStore.Note n = items.get(position);
        boolean checked = selected.contains(n.id);
        boolean focused = position == focusPos;
        if (writing) {
            bindWriting(holder, n, checked, focused);
            return;
        }
        applyGridMetrics(holder.itemView, holder.card, position % 2);
        View card = holder.card != null ? holder.card : holder.itemView;
        holder.title.setText(highlight(n.displayTitle(), query));
        // 宫格高度自适应内容：标题 1 行、正文最多 6 行；宫格预览保留正文自带换行
        holder.preview.setMaxLines(grid ? 6 : 2);
        String preview;
        if (grid && (query == null || query.isEmpty())) {
            preview = gridPreview(n);
        } else {
            preview = previewFor(n, query);
        }
        holder.preview.setText(highlight(preview.isEmpty() ? "空白笔记" : preview, query));
        holder.preview.setVisibility(View.VISIBLE);
        holder.time.setText(n.publishAt > 0 ? Ui.dateOnly(n.publishAt) : Ui.noteTime(n.updatedAt));
        holder.count.setText(Ui.countText(n.body, n.draft));
        holder.check.setVisibility(selecting ? View.VISIBLE : View.GONE);
        holder.check.setImageResource(checked ? R.drawable.ln_ic_check_on : R.drawable.ln_ic_check_off);
        card.setBackgroundResource(checked || focused
                ? (liquidGlass ? R.drawable.ln_bg_liquid_card_sel : R.drawable.ln_bg_glass_card_sel)
                : (liquidGlass ? R.drawable.ln_bg_liquid_card_ripple : R.drawable.ln_bg_glass_card_ripple));
        card.setOnClickListener(v -> {
            if (selecting) {
                toggle(holder, n);
            } else {
                listener.onOpen(n);
            }
        });
        card.setOnLongClickListener(v -> {
            if (!selecting) {
                listener.onMenu(n, v);
            }
            return true;
        });
    }

    /**
     * 宫格模式：左列贴屏幕左边、右列贴屏幕右边，与列表模式左右边缘对齐；
     * 两列中间保留 10dp 间距，内边距收窄。
     * 宫格每行 item 会被 GridLayoutManager 拉成同高，所以卡片本身包在透明外层里按内容自适应。
     */
    private void applyGridMetrics(View itemView, View card, int column) {
        float d = itemView.getResources().getDisplayMetrics().density;
        ViewGroup.LayoutParams raw = itemView.getLayoutParams();
        if (raw instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) raw;
            // 瀑布流里卡片会按高度自动落到左右任一列，左右边距对称留出列间距
            int gap = grid ? (int) (2.5 * d) : 0;
            lp.leftMargin = gap;
            lp.rightMargin = gap;
            lp.bottomMargin = (int) (10 * d);
            itemView.setLayoutParams(lp);
        }
        if (card == null) {
            card = itemView;
        }
        int ph = (int) ((grid ? 14 : 18) * d);
        int pv = (int) (16 * d);
        card.setPadding(ph, pv, ph, pv);
        card.setMinimumHeight(0);
    }

    /** 写作模式：参考图排版，头像/标题/日期 + 正文卡 + 标签 + 底部图标，数据与交互沿用双列笔记。 */
    private void bindWriting(VH h, NoteStore.Note n, boolean checked, boolean focused) {
        float d = h.itemView.getResources().getDisplayMetrics().density;
        ViewGroup.LayoutParams raw = h.itemView.getLayoutParams();
        if (raw instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) raw;
            lp.leftMargin = 0;
            lp.rightMargin = 0;
            lp.bottomMargin = (int) (16 * d);
            h.itemView.setLayoutParams(lp);
        }
        h.itemView.setBackground(null);
        // 创作卡片不限制标题长度：有标题用完整标题，没有则取正文首行（不截断）
        String title = n.title == null ? "" : n.title.trim();
        if (title.isEmpty()) {
            String plain = RichText.toPlain(n.body).trim();
            if (plain.isEmpty()) {
                plain = RichText.toPlain(n.draft).trim();
            }
            if (plain.isEmpty()) {
                title = "无标题";
            } else {
                int nl = plain.indexOf('\n');
                title = (nl > 0 ? plain.substring(0, nl) : plain).trim();
            }
        }
        bindAvatar(h, n);
        h.wrTitle.setText(highlight(title, query));
        h.wrTime.setText(n.publishAt > 0 ? Ui.dateOnly(n.publishAt) : Ui.noteTime(n.updatedAt));
        String cat = n.category == null || n.category.trim().isEmpty()
                ? "未分类" : n.category.trim();
        h.wrTag.setText("#" + cat);
        String body = RichText.toPlain(n.body).trim();
        if (body.isEmpty()) {
            body = RichText.toPlain(n.draft).trim();
        }
        h.wrBody.setText(highlight(body.isEmpty() ? "暂无内容" : body, query));
        h.wrBody.setBackgroundResource(checked || focused
                ? (liquidGlass ? R.drawable.ln_bg_liquid_card_sel : R.drawable.ln_bg_glass_card_sel)
                : (liquidGlass ? R.drawable.ln_bg_liquid_card_fill : R.drawable.ln_bg_glass_card));
        // 阅读浏览框按正文篇幅自适应：一两行时明显收缩，长文保留原来的卡片高度。
        // 必须放在 setBackgroundResource 之后，避免带 padding 的 drawable 覆盖这里的值。
        int chars = body.length();
        int breaks = 0;
        for (int i = 0; i < chars; i++) {
            if (body.charAt(i) == '\n') {
                breaks++;
            }
        }
        // 14.5sp 正文每行约 20 字，取「字数估算」与「显式换行」的较大者
        int lines = Math.max(breaks + 1, (chars + 19) / 20);
        int padV;
        int minH;
        if (lines <= 2) {
            padV = (int) (12 * d);
            minH = 0;
        } else if (lines <= 5) {
            padV = (int) (16 * d);
            minH = (int) (72 * d);
        } else {
            padV = (int) (22 * d);
            minH = (int) (120 * d);
        }
        int padH = (int) (22 * d);
        h.wrBody.setMinHeight(minH);
        h.wrBody.setPadding(padH, padV, padH, padV);
        h.wrChevron.setVisibility(selecting ? View.GONE : View.VISIBLE);
        h.wrCheck.setVisibility(selecting ? View.VISIBLE : View.GONE);
        h.wrCheck.setImageResource(checked ? R.drawable.ln_ic_check_on : R.drawable.ln_ic_check_off);
        h.itemView.setOnClickListener(v -> {
            if (selecting) {
                toggle(h, n);
            } else {
                listener.onOpen(n);
            }
        });
        h.itemView.setOnLongClickListener(v -> {
            if (!selecting) {
                listener.onMenu(n, v);
            }
            return true;
        });
    }

    /** 搜索高亮底色：主题蓝 33% 透明度。 */
    private static final int HL_BG = 0x554E7CF6;

    /** 搜索词高亮：命中处淡蓝底色 + 加粗，忽略大小写。 */
    static CharSequence highlight(String text, String q) {
        if (text == null || q == null || q.isEmpty() || text.isEmpty()) {
            return text;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        String ql = q.toLowerCase(Locale.ROOT);
        if (ql.isEmpty()) {
            return text;
        }
        SpannableString sp = new SpannableString(text);
        int from = 0;
        boolean any = false;
        while (true) {
            int i = lower.indexOf(ql, from);
            if (i < 0) {
                break;
            }
            int e = i + ql.length();
            if (e > text.length()) {
                break;
            }
            sp.setSpan(new BackgroundColorSpan(HL_BG), i, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sp.setSpan(new StyleSpan(Typeface.BOLD), i, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            any = true;
            from = e;
        }
        return any ? sp : text;
    }

    /** 宫格预览：保留正文自带的换行，按正文里的行来显示，最多取前 6 行。 */
    private static String gridPreview(NoteStore.Note n) {
        String b = RichText.toPlain(n.body);
        if (b.trim().isEmpty()) {
            b = RichText.toPlain(n.draft);
        }
        b = b.replace("\r", "").trim();
        if (b.isEmpty()) {
            return "";
        }
        int lines = 0;
        int pos = 0;
        while (pos < b.length()) {
            int nl = b.indexOf('\n', pos);
            if (nl < 0) {
                pos = b.length();
                break;
            }
            pos = nl + 1;
            lines++;
            if (lines == 6) {
                // 第 7 行还有内容时，在第 6 行末尾加省略号
                if (pos < b.length()) {
                    return b.substring(0, nl) + "…";
                }
                break;
            }
        }
        return b;
    }

    /** 搜索结果预览：开头预览里没有命中词时，从正文中截取包含命中词的片段。 */
    private static String previewFor(NoteStore.Note n, String q) {
        String p = n.preview();
        if (q == null || q.isEmpty()) {
            return p;
        }
        String ql = q.toLowerCase(Locale.ROOT);
        if (p.toLowerCase(Locale.ROOT).contains(ql)) {
            return p;
        }
        String[] sources = {RichText.toPlain(n.body), RichText.toPlain(n.draft)};
        for (String src : sources) {
            String flat = src.replace("\r", "").replace("\n", "  ").trim();
            int i = flat.toLowerCase(Locale.ROOT).indexOf(ql);
            if (i < 0) {
                continue;
            }
            int start = Math.max(0, i - 12);
            int end = Math.min(flat.length(), i + ql.length() + 44);
            String piece = flat.substring(start, end).trim();
            return (start > 0 ? "…" : "") + piece + (end < flat.length() ? "…" : "");
        }
        return p;
    }

    private static String initial(String title) {
        if (title == null) {
            return "笔";
        }
        String t = title.trim();
        return t.isEmpty() ? "笔" : t.substring(0, 1);
    }

    /** 头像：自定义照片 > 酷安黄脸表情包 > 文字表情 > 标题首字。 */
    private void bindAvatar(VH h, NoteStore.Note n) {
        String a = n.avatar == null ? "" : n.avatar;
        android.graphics.Bitmap bmp = a.startsWith("f:")
                ? loadAvatar(h.itemView.getContext(), a.substring(2)) : null;
        int kaRes = 0;
        if (a.startsWith("k:")) {
            try {
                kaRes = kaEmojiRes(h.itemView.getContext(), Integer.parseInt(a.substring(2)));
            } catch (NumberFormatException ignored) {
            }
        }
        if (bmp != null) {
            h.avatarText.setText("");
            // 透明圆形底只提供圆形轮廓，配合 clipToOutline 把照片裁成圆形
            h.avatarBox.setBackgroundResource(R.drawable.ln_bg_circle_mask);
            h.avatarBox.setClipToOutline(true);
            h.avatarPhoto.setScaleType(ImageView.ScaleType.CENTER_CROP);
            h.avatarPhoto.setVisibility(View.VISIBLE);
            h.avatarPhoto.setImageBitmap(bmp);
        } else if (kaRes != 0) {
            // 表情包整张按头像框大小完整显示，不再画圆形底
            h.avatarText.setText("");
            h.avatarBox.setBackground(null);
            h.avatarBox.setClipToOutline(false);
            h.avatarPhoto.setScaleType(ImageView.ScaleType.FIT_CENTER);
            h.avatarPhoto.setVisibility(View.VISIBLE);
            h.avatarPhoto.setImageResource(kaRes);
        } else {
            h.avatarPhoto.setVisibility(View.GONE);
            h.avatarPhoto.setImageDrawable(null);
            h.avatarBox.setClipToOutline(true);
            // 圆底与底部“+”按钮同款：液态用紫色渐变，正常黑白用柔和纯色
            h.avatarBox.setBackgroundResource(solidSkin
                    ? R.drawable.ln_bg_accent_circle_soft : R.drawable.ln_bg_accent_circle);
            h.avatarText.setTextColor(h.itemView.getContext().getColor(solidSkin
                    ? R.color.ln_fab_icon : android.R.color.white));
            h.avatarText.setText(a.startsWith("e:") ? a.substring(2) : initial(n.displayTitle()));
        }
        h.avatarBox.setClickable(true);
        h.avatarBox.setOnClickListener(v -> listener.onAvatar(n, h.avatarBox));
    }

    private static android.graphics.Bitmap loadAvatar(android.content.Context c, String name) {
        try {
            java.io.File f = new java.io.File(c.getFilesDir(), "liquidnote/avatars/" + name);
            if (!f.exists()) {
                return null;
            }
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inSampleSize = 2;
            return android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        } catch (Exception e) {
            return null;
        }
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
        /** 列表卡片本体：包在透明外层里，高度按内容自适应。 */
        final View card;
        final TextView title;
        final TextView preview;
        final TextView time;
        final TextView count;
        final ImageView check;

        final FrameLayout avatarBox;
        final TextView avatarText;
        final ImageView avatarPhoto;
        final TextView wrTitle;
        final TextView wrTime;
        final TextView wrBody;
        final TextView wrTag;
        final ImageView wrChevron;
        final ImageView wrCheck;

        VH(@NonNull View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.noteCard);
            title = itemView.findViewById(R.id.noteTitle);
            preview = itemView.findViewById(R.id.notePreview);
            time = itemView.findViewById(R.id.noteTime);
            count = itemView.findViewById(R.id.noteCount);
            check = itemView.findViewById(R.id.selCheck);

            avatarBox = itemView.findViewById(R.id.wrAvatarBox);
            avatarText = itemView.findViewById(R.id.wrAvatarText);
            avatarPhoto = itemView.findViewById(R.id.wrAvatarPhoto);
            wrTitle = itemView.findViewById(R.id.wrTitle);
            wrTime = itemView.findViewById(R.id.wrTime);
            wrBody = itemView.findViewById(R.id.wrBody);
            wrTag = itemView.findViewById(R.id.wrTag);
            wrChevron = itemView.findViewById(R.id.wrChevron);
            wrCheck = itemView.findViewById(R.id.wrCheck);
        }
    }
}
