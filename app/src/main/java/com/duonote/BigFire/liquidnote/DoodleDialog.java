package com.duonote.BigFire.liquidnote;

import com.duonote.BigFire.R;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/**
 * 图片涂鸦编辑：外观沿用双列笔记皮肤（液态 / 正常黑白）。
 * 顶栏 取消 / 涂鸦 / 保存，圆角玻璃画布卡，底部胶囊放颜色、笔触、撤销、清空。
 */
public final class DoodleDialog {

    public interface OnSave {
        void onSave(Bitmap result);
    }

    private static final int[] COLORS = {
            0xFF111111, 0xFFFFFFFF, 0xFFE53935, 0xFFFF9800,
            0xFFFFD600, 0xFF34C759, 0xFF007AFF};

    private DoodleDialog() {
    }

    public static void show(final Activity activity, final Bitmap source, final int skin,
                            final OnSave onSave) {
        if (activity == null || activity.isFinishing() || source == null) {
            return;
        }
        final int textColor = activity.getColor(R.color.text_primary);
        final int subColor = activity.getColor(R.color.text_secondary);
        final int accent = activity.getColor(R.color.blue);

        final FrameLayout root = EditorChrome.fullScreen(activity, skin);
        final LinearLayout page = EditorChrome.page(activity);

        final Dialog dialog = new Dialog(activity, R.style.LnDialogFull);

        final Runnable[] saveAction = new Runnable[1];
        LinearLayout top = EditorChrome.topBar(activity, skin, "涂鸦", "返回",
                v -> dialog.dismiss(), v -> {
                    if (saveAction[0] != null) {
                        saveAction[0].run();
                    }
                });
        page.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, EditorChrome.dp(activity, 52)));

        // 画布卡
        final DoodleView canvas = new DoodleView(activity);
        canvas.setBitmap(source);
        FrameLayout card = EditorChrome.canvasCard(activity, skin, canvas);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        int side = EditorChrome.dp(activity, 12);
        clp.setMargins(side, EditorChrome.dp(activity, 10), side, EditorChrome.dp(activity, 10));
        page.addView(card, clp);

        // 底部工具胶囊
        LinearLayout panel = EditorChrome.capsule(activity, skin);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.setMargins(side, 0, side, side);
        page.addView(panel, plp);

        final LinearLayout colorRow = new LinearLayout(activity);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        colorRow.setGravity(Gravity.CENTER);
        panel.addView(colorRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final View[] dots = new View[COLORS.length];
        final int[] selectedColor = {COLORS[2]};
        final Runnable[] refreshDots = new Runnable[1];
        refreshDots[0] = () -> {
            for (int i = 0; i < dots.length; i++) {
                GradientDrawable dotBg = new GradientDrawable();
                dotBg.setShape(GradientDrawable.OVAL);
                dotBg.setColor(COLORS[i]);
                boolean sel = COLORS[i] == selectedColor[0];
                // 选中圈用主题蓝，未选中加一圈淡灰描边，白点也能看清
                dotBg.setStroke(EditorChrome.dp(activity, sel ? 3f : 1f),
                        sel ? accent : 0x33000000);
                dots[i].setBackground(dotBg);
            }
        };
        int dotSize = EditorChrome.dp(activity, 26);
        for (int i = 0; i < COLORS.length; i++) {
            final int color = COLORS[i];
            View dot = new View(activity);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dotSize, dotSize);
            lp.setMarginStart(EditorChrome.dp(activity, 5));
            lp.setMarginEnd(EditorChrome.dp(activity, 5));
            dot.setOnClickListener(v -> {
                selectedColor[0] = color;
                canvas.setStrokeColor(color);
                refreshDots[0].run();
            });
            dots[i] = dot;
            colorRow.addView(dot, lp);
        }
        refreshDots[0].run();

        // 第二行：撤销 / 清空 / 笔触粗细
        LinearLayout tools = new LinearLayout(activity);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = EditorChrome.dp(activity, 6);
        panel.addView(tools, tlp);

        final TextView undo = EditorChrome.toolButton(activity, "撤销", accent);
        tools.addView(undo, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final TextView clear = EditorChrome.toolButton(activity, "清空", accent);
        LinearLayout.LayoutParams clpBtn = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clpBtn.setMarginStart(EditorChrome.dp(activity, 6));
        tools.addView(clear, clpBtn);

        SeekBar seek = new SeekBar(activity);
        seek.setMax(100);
        seek.setProgress(30);
        seek.setProgressTintList(ColorStateList.valueOf(accent));
        seek.setThumbTintList(ColorStateList.valueOf(accent));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        slp.setMarginStart(EditorChrome.dp(activity, 10));
        slp.setMarginEnd(EditorChrome.dp(activity, 6));
        tools.addView(seek, slp);

        TextView sizeLabel = new TextView(activity);
        sizeLabel.setText("笔触");
        sizeLabel.setTextSize(12f);
        sizeLabel.setTextColor(subColor);
        tools.addView(sizeLabel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        canvas.setStrokeColor(selectedColor[0]);
        canvas.setStrokeWidth(EditorChrome.dp(activity, 2 + 14 * 0.3f));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                canvas.setStrokeWidth(EditorChrome.dp(activity, 2 + 14 * progress / 100f));
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
            }
        });

        final Runnable refreshTools = () -> {
            boolean has = canvas.hasStrokes();
            undo.setAlpha(has ? 1f : 0.35f);
            clear.setAlpha(has ? 1f : 0.35f);
            undo.setEnabled(has);
            clear.setEnabled(has);
        };
        canvas.setListener((canUndo, canClear) -> refreshTools.run());
        refreshTools.run();
        undo.setOnClickListener(v -> canvas.undo());
        clear.setOnClickListener(v -> canvas.clear());

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.ime());
            page.setPadding(EditorChrome.dp(activity, 10), bars.top,
                    EditorChrome.dp(activity, 10), bars.bottom);
            return insets;
        });

        root.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        dialog.setContentView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        dialog.setCanceledOnTouchOutside(false);

        // 顶栏的「保存」：涂鸦结果交给调用方保存
        saveAction[0] = () -> {
            Bitmap result = canvas.export();
            dialog.dismiss();
            if (result != null && onSave != null) {
                onSave.onSave(result);
            } else if (result != null) {
                result.recycle();
            }
        };

        dialog.setOnDismissListener(d -> {
            if (!source.isRecycled()) {
                source.recycle();
            }
        });
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
            EditorChrome.immersive(window);
        }
    }
}
