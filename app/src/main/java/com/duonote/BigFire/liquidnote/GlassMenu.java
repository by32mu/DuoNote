package com.duonote.BigFire.liquidnote;

import com.duonote.BigFire.R;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

/**
 * 液态玻璃风格弹出菜单：替代系统 PopupMenu，自动向上弹出并对齐触发按钮。
 * 支持紧凑版（少量短文字），框体颜色沿用原来的半透白玻璃。
 */
public final class GlassMenu {

    public interface OnItemClick {
        void onClick(int index);
    }

    private GlassMenu() {
    }

    public static void show(View anchor, String[] items, OnItemClick listener) {
        showInternal(anchor, items, null, false, listener);
    }

    public static void showCompact(View anchor, String[] items, OnItemClick listener) {
        showInternal(anchor, items, null, true, listener);
    }

    /** 带前置图标的紧凑菜单：icons[i] 为 0 表示该项不加图标。 */
    public static void showCompact(View anchor, String[] items, int[] icons, OnItemClick listener) {
        showInternal(anchor, items, icons, true, listener);
    }

    private static void showInternal(View anchor, String[] items, int[] icons,
                                     boolean compact, OnItemClick listener) {
        if (anchor == null || items == null || items.length == 0) {
            return;
        }
        Context ctx = anchor.getContext();
        float density = ctx.getResources().getDisplayMetrics().density;
        int pad = Math.round((compact ? 4 : 6) * density);
        int itemWidth = Math.round((compact ? 86 : 190) * density);
        float textSize = compact ? 12.5f : 13.5f;
        int padH = Math.round((compact ? 8 : 14) * density);
        int padV = Math.round((compact ? 8 : 11) * density);

        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.ln_bg_glass_menu);
        box.setPadding(pad, pad, pad, pad);
        box.setElevation(12 * density);

        PopupWindow popup = new PopupWindow(box,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setElevation(0f);

        int iconSize = Math.round(16 * density);
        int textColor = ContextCompat.getColor(ctx, R.color.text_primary);
        for (int i = 0; i < items.length; i++) {
            final int index = i;
            int iconRes = icons != null && i < icons.length ? icons[i] : 0;
            View item;
            if (iconRes != 0) {
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(padH, padV, padH, padV);
                row.setBackgroundResource(R.drawable.ln_bg_menu_item);
                row.setClickable(true);

                ImageView icon = new ImageView(ctx);
                icon.setImageResource(iconRes);
                icon.setImageTintList(ColorStateList.valueOf(textColor));
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(iconSize, iconSize);
                ilp.setMarginEnd(Math.round(6 * density));
                row.addView(icon, ilp);

                TextView tv = new TextView(ctx);
                tv.setText(items[i]);
                tv.setTextSize(textSize);
                tv.setTextColor(textColor);
                tv.setIncludeFontPadding(false);
                row.addView(tv, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                row.setOnClickListener(v -> {
                    popup.dismiss();
                    listener.onClick(index);
                });
                item = row;
            } else {
                TextView tv = new TextView(ctx);
                tv.setText(items[i]);
                tv.setTextSize(textSize);
                tv.setTextColor(textColor);
                tv.setPadding(padH, padV, padH, padV);
                tv.setBackgroundResource(R.drawable.ln_bg_menu_item);
                tv.setClickable(true);
                tv.setOnClickListener(v -> {
                    popup.dismiss();
                    listener.onClick(index);
                });
                item = tv;
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    itemWidth, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                lp.topMargin = Math.round(2 * density);
            }
            box.addView(item, lp);
        }

        int spec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        box.measure(spec, spec);
        int width = box.getMeasuredWidth();
        int height = box.getMeasuredHeight();

        int[] loc = new int[2];
        anchor.getLocationOnScreen(loc);
        int x = loc[0] + anchor.getWidth() - width;
        int gap = Math.round((compact ? 6 : 10) * density);
        int minX = Math.round(8 * density);
        int minY = Math.round(8 * density);
        int y = loc[1] - height - gap;
        if (y < minY) {
            // 上方空间不足时改为在触发视图下方展开
            int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
            y = Math.min(loc[1] + anchor.getHeight() + gap, screenH - height - minY);
            y = Math.max(y, minY);
        }
        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, Math.max(minX, x), y);

        box.setAlpha(0f);
        box.animate().alpha(1f).setDuration(130).start();
    }
}
