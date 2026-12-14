package com.duonote.BigFire.liquidnote;

import com.duonote.BigFire.R;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

/**
 * 图片编辑 / 涂鸦全屏页的公共外观：沿用双列笔记的皮肤体系——
 * 液态皮肤用流动色团背景 + 半透明白玻璃卡，正常黑白皮肤用纸色底 + 纯色圆角卡。
 */
final class EditorChrome {

    private EditorChrome() {
    }

    static int dp(Activity a, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                a.getResources().getDisplayMetrics()));
    }

    /** 状态栏 / 导航栏沉浸：透明栏 + 内容铺到栏下，深色图标适配浅色液态背景。 */
    static void immersive(Window window) {
        if (window == null) {
            return;
        }
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
                | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
        WindowCompat.setDecorFitsSystemWindows(window, false);
        WindowInsetsControllerCompat controller =
                new WindowInsetsControllerCompat(window, window.getDecorView());
        controller.setAppearanceLightStatusBars(true);
        controller.setAppearanceLightNavigationBars(true);
    }

    /** 全屏根容器：底层是液态背景（或纯色底），返回的 FrameLayout 用来叠放页面内容。 */
    static FrameLayout fullScreen(Activity a, int skin) {
        FrameLayout root = new FrameLayout(a);
        LiquidBackgroundView bg = new LiquidBackgroundView(a);
        bg.setSkin(skin);
        root.addView(bg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return root;
    }

    /** 垂直页面：顶栏 + 画布卡 + 底部工具胶囊。 */
    static LinearLayout page(Activity a) {
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        return page;
    }

    /** 顶部玻璃栏：左按钮（取消 / 返回）/ 标题 / 保存。 */
    static LinearLayout topBar(Activity a, int skin, String title, String leftLabel,
                               View.OnClickListener onCancel, View.OnClickListener onSave) {
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundResource(skin == 0
                ? R.drawable.ln_bg_glass_panel : R.drawable.ln_bg_dialog_solid);
        bar.setElevation(dp(a, 8));
        bar.setPadding(dp(a, 8), 0, dp(a, 8), 0);

        int subColor = a.getColor(R.color.text_secondary);
        int primary = a.getColor(R.color.text_primary);
        int accent = a.getColor(R.color.blue);

        TextView cancel = new TextView(a);
        cancel.setText(leftLabel);
        cancel.setTextSize(14f);
        cancel.setTextColor(subColor);
        cancel.setPadding(dp(a, 10), dp(a, 12), dp(a, 10), dp(a, 12));
        cancel.setOnClickListener(onCancel);
        bar.addView(cancel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView tvTitle = new TextView(a);
        tvTitle.setText(title);
        tvTitle.setTextSize(16f);
        tvTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        tvTitle.setTextColor(primary);
        tvTitle.setGravity(Gravity.CENTER);
        bar.addView(tvTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView save = new TextView(a);
        save.setText("保存");
        save.setTextSize(14f);
        save.setTextColor(accent);
        save.setPadding(dp(a, 10), dp(a, 12), dp(a, 10), dp(a, 12));
        save.setOnClickListener(onSave);
        bar.addView(save, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return bar;
    }

    /** 画布卡片：液态皮肤下让背景色团透过卡片，黑白皮肤用纯色圆角卡。 */
    static FrameLayout canvasCard(Activity a, int skin, View canvas) {
        FrameLayout card = new FrameLayout(a);
        card.setBackgroundResource(skin == 0
                ? R.drawable.ln_bg_liquid_card_fill : R.drawable.ln_bg_dialog_solid);
        card.setClipToOutline(true);
        card.setElevation(dp(a, 6));
        int pad = dp(a, 4);
        card.setPadding(pad, pad, pad, pad);
        card.addView(canvas, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return card;
    }

    /** 底部工具胶囊：液态皮肤半透明白玻璃，黑白皮肤纯色胶囊。 */
    static LinearLayout capsule(Activity a, int skin) {
        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundResource(skin == 0 ? R.drawable.ln_bg_dock : R.drawable.ln_bg_dock_solid);
        panel.setElevation(dp(a, 10));
        int padH = dp(a, 8);
        int padV = dp(a, 5);
        panel.setPadding(padH, padV, padH, padV);
        return panel;
    }

    /** 胶囊里的文字工具按钮。 */
    static TextView toolButton(Activity a, String label, int color) {
        TextView tv = new TextView(a);
        tv.setText(label);
        tv.setTextSize(13f);
        tv.setTextColor(color);
        tv.setGravity(Gravity.CENTER);
        tv.setBackgroundResource(R.drawable.ln_bg_menu_item);
        tv.setClickable(true);
        tv.setPadding(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 8));
        return tv;
    }

    static TextView textButton(Activity a, String label, int color, float sizeSp) {
        TextView tv = new TextView(a);
        tv.setText(label);
        tv.setTextSize(sizeSp);
        tv.setTextColor(color);
        tv.setGravity(Gravity.CENTER_VERTICAL);
        tv.setBackgroundResource(R.drawable.ln_bg_menu_item);
        tv.setClickable(true);
        tv.setPadding(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 8));
        return tv;
    }
}
