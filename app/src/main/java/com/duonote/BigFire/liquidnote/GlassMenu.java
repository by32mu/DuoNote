package com.duonote.BigFire.liquidnote;

import com.duonote.BigFire.R;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

/**
 * 液态玻璃风格弹出菜单：替代系统 PopupMenu，自动向上弹出并对齐触发按钮。
 */
public final class GlassMenu {

    public interface OnItemClick {
        void onClick(int index);
    }

    private GlassMenu() {
    }

    public static void show(View anchor, String[] items, OnItemClick listener) {
        if (anchor == null || items == null || items.length == 0) {
            return;
        }
        Context ctx = anchor.getContext();
        float density = ctx.getResources().getDisplayMetrics().density;
        int pad = Math.round(6 * density);
        int itemWidth = Math.round(190 * density);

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

        for (int i = 0; i < items.length; i++) {
            final int index = i;
            TextView tv = new TextView(ctx);
            tv.setText(items[i]);
            tv.setTextSize(13.5f);
            tv.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
            tv.setPadding(Math.round(14 * density), Math.round(11 * density),
                    Math.round(14 * density), Math.round(11 * density));
            tv.setBackgroundResource(R.drawable.ln_bg_menu_item);
            tv.setClickable(true);
            tv.setOnClickListener(v -> {
                popup.dismiss();
                listener.onClick(index);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    itemWidth, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                lp.topMargin = Math.round(2 * density);
            }
            box.addView(tv, lp);
        }

        int spec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        box.measure(spec, spec);
        int width = box.getMeasuredWidth();
        int height = box.getMeasuredHeight();

        int[] loc = new int[2];
        anchor.getLocationOnScreen(loc);
        int x = loc[0] + anchor.getWidth() - width;
        int gap = Math.round(10 * density);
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
