package com.duonote.BigFire.liquidnote;

import com.duonote.BigFire.R;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * 正文图片编辑（移植自搞机助手「玩机综合区 · 音频图工具 · 照片编辑」）：
 * 旋转 / 翻转 / 框选裁切 / 框选移除 / 添加文字 / 贴纸 / 撤销（文字与贴纸可自由拖动）。
 * 外观沿用双列笔记的皮肤体系：液态色团背景 + 玻璃顶栏与画布卡 + 底部工具胶囊。
 */
public final class PhotoEditorDialog {

    public interface OnSave {
        void onSave(Bitmap result);
    }

    /** 相册选图桥接（自定义贴纸用）：由宿主页面调起系统相册并把选中的图片 Uri 回传。 */
    public interface CollagePicker {
        void pickCollageImages(CollageResult result);
    }

    public interface CollageResult {
        void onImages(List<Uri> uris);

        void onCancel();
    }

    private static final int[] TEXT_COLORS = {
            0xFFFFFFFF, 0xFF111111, 0xFFE53935, 0xFFFF9800,
            0xFFFFD600, 0xFF34C759, 0xFF007AFF};

    private PhotoEditorDialog() {
    }

    public static void show(final Activity activity, final Bitmap source, final int skin,
                            final OnSave onSave) {
        show(activity, source, skin, onSave, null);
    }

    public static void show(final Activity activity, final Bitmap source, final int skin,
                            final OnSave onSave, final CollagePicker picker) {
        if (activity == null || activity.isFinishing() || source == null) {
            return;
        }
        final int accent = activity.getColor(R.color.blue);

        final FrameLayout root = EditorChrome.fullScreen(activity, skin);
        final LinearLayout page = EditorChrome.page(activity);
        final Dialog dialog = new Dialog(activity, R.style.LnDialogFull);
        // 当前浮在胶囊上方的小胶囊（翻转方向 / 框选形状 / 文字贴纸的取消完成）
        final PopupWindow[] activeBar = new PopupWindow[1];

        final EditorView editor = new EditorView(activity);
        editor.setBitmap(source);
        final ArrayDeque<Bitmap> undoStack = new ArrayDeque<>();
        final boolean[] handedOff = {false};

        final Runnable[] saveAction = new Runnable[1];
        LinearLayout top = EditorChrome.topBar(activity, skin, "照片编辑", "返回",
                v -> dialog.dismiss(), v -> {
                    if (saveAction[0] != null) {
                        saveAction[0].run();
                    }
                });
        page.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, EditorChrome.dp(activity, 46)));

        FrameLayout card = EditorChrome.canvasCard(activity, skin, editor);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        int side = EditorChrome.dp(activity, 8);
        clp.setMargins(side, EditorChrome.dp(activity, 6), side, EditorChrome.dp(activity, 6));
        page.addView(card, clp);

        // 底部工具胶囊
        LinearLayout panel = EditorChrome.capsule(activity, skin);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.setMargins(side, 0, side, side);
        page.addView(panel, plp);

        LinearLayout tools = new LinearLayout(activity);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setGravity(android.view.Gravity.CENTER_VERTICAL);
        panel.addView(tools, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 点画布上的贴纸 → 重新弹出「删除 / +1」胶囊
        editor.setOnOverlayTapListener(sticker -> {
            if (!sticker) {
                return;
            }
            panel.postDelayed(() -> {
                if (dialog.isShowing() && editor.hasOverlay()) {
                    showStickerCapsule(activity, skin, editor, undoStack, panel, activeBar);
                }
            }, 60);
        });

        // 顺序：旋转 / 翻转 / 框选 / 保留选区 / 移除选区 / 文字 / 贴纸 / 撤销
        addTool(activity, tools, "旋转", R.drawable.ln_ic_rotate, accent, v -> {
            commitLayers(editor);
            Bitmap src = editor.getBitmap();
            if (src == null) {
                return;
            }
            Matrix m = new Matrix();
            m.postRotate(90);
            pushAndSet(editor, undoStack,
                    Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true));
        });
        final ToolCell[] flipRef = new ToolCell[1];
        flipRef[0] = addTool(activity, tools, "翻转", R.drawable.ln_ic_flip_h, accent, v -> {
            dismissBar(activeBar);
            activeBar[0] = showSubCapsule(activity, skin, flipRef[0].root,
                    new String[]{"水平", "垂直"},
                    new int[]{R.drawable.ln_ic_flip_h, R.drawable.ln_ic_flip_v},
                    index -> flip(editor, undoStack, index == 0));
        });

        final ToolCell boxBtn = toolWithIcon(activity, "框选", R.drawable.ln_ic_shape_rect, accent);
        final ToolCell cropBtn = toolWithIcon(activity, "保留", R.drawable.ln_ic_keep, accent);
        final ToolCell removeBtn = toolWithIcon(activity, "移除", R.drawable.ln_ic_remove, accent);

        boxBtn.root.setOnClickListener(v -> {
            if (editor.isSelectMode()) {
                editor.setSelectMode(false);
                boxBtn.label.setText("框选");
                cropBtn.root.setVisibility(View.GONE);
                removeBtn.root.setVisibility(View.GONE);
                return;
            }
            // 先选形状：矩形 / 椭圆 / 套索（在「框选」按钮正上方弹一个胶囊）
            dismissBar(activeBar);
            activeBar[0] = showSubCapsule(activity, skin, boxBtn.root,
                    new String[]{"矩形", "椭圆", "套索"},
                    new int[]{R.drawable.ln_ic_shape_rect, R.drawable.ln_ic_shape_ellipse,
                            R.drawable.ln_ic_shape_lasso},
                    index -> {
                        editor.setShape(index == 0 ? EditorView.SHAPE_RECT
                                : index == 1 ? EditorView.SHAPE_ELLIPSE : EditorView.SHAPE_FREE);
                        editor.setSelectMode(true);
                        boxBtn.label.setText("取消框选");
                        cropBtn.root.setVisibility(View.GONE);
                        removeBtn.root.setVisibility(View.GONE);
                    });
        });
        tools.addView(boxBtn.root, toolParams(activity));

        cropBtn.root.setOnClickListener(v -> {
            commitLayers(editor);
            Bitmap out = editor.cropSelection();
            if (out == null) {
                return;
            }
            editor.clearSelection();
            editor.setSelectMode(false);
            boxBtn.label.setText("框选");
            pushAndSet(editor, undoStack, out);
        });
        cropBtn.root.setVisibility(View.GONE);
        tools.addView(cropBtn.root, toolParams(activity));

        removeBtn.root.setOnClickListener(v -> {
            commitLayers(editor);
            final Bitmap src = editor.getBitmap();
            if (src == null) {
                return;
            }
            final Rect r = editor.selectionBitmapRect();
            if (r == null) {
                return;
            }
            new Thread(() -> {
                Bitmap out;
                try {
                    out = cutOut(src, r);
                } catch (Throwable t) {
                    out = null;
                }
                final Bitmap result = out;
                activity.runOnUiThread(() -> {
                    if (result == null) {
                        return;
                    }
                    if (!dialog.isShowing()) {
                        result.recycle();
                        return;
                    }
                    editor.clearSelection();
                    editor.setSelectMode(false);
                    boxBtn.label.setText("框选");
                    pushAndSet(editor, undoStack, result);
                });
            }, "remove-region").start();
        });
        removeBtn.root.setVisibility(View.GONE);
        tools.addView(removeBtn.root, toolParams(activity));

        addTool(activity, tools, "文字", R.drawable.ln_ic_text, accent,
                v -> showTextInputDialog(activity, skin, editor, undoStack, panel, activeBar));
        addTool(activity, tools, "贴纸", R.drawable.ln_ic_sticker, accent,
                v -> showStickerDialog(activity, skin, editor, undoStack, panel, activeBar, picker, dialog));


        addTool(activity, tools, "撤销", R.drawable.ln_ic_undo_arrow, accent, v -> {
            if (undoStack.isEmpty()) {
                return;
            }
            Bitmap prev = undoStack.pop();
            Bitmap old = editor.getBitmap();
            editor.setSelectMode(false);
            boxBtn.label.setText("框选");
            editor.setBitmap(prev);
            if (old != null && old != prev && !old.isRecycled()) {
                old.recycle();
            }
            editor.clearSelection();
        });

        editor.setSelectionListener(has -> {
            cropBtn.root.setVisibility(has ? View.VISIBLE : View.GONE);
            removeBtn.root.setVisibility(has ? View.VISIBLE : View.GONE);
        });

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.ime());
            page.setPadding(EditorChrome.dp(activity, 6), bars.top,
                    EditorChrome.dp(activity, 6), bars.bottom);
            return insets;
        });
        root.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        dialog.setContentView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        dialog.setCanceledOnTouchOutside(false);

        saveAction[0] = () -> {
            Bitmap result;
            if (editor.hasOverlay()) {
                // 还有正在拖动的文字 / 贴纸：保存时自动落到当前位置
                Bitmap base = editor.getBitmap();
                result = editor.applyOverlay();
                if (base != null && base != result && !base.isRecycled()) {
                    base.recycle();
                }
            } else {
                result = editor.getBitmap();
            }
            if (result == null) {
                dialog.dismiss();
                return;
            }
            handedOff[0] = true;
            editor.setBitmap(null);
            dismissBar(activeBar);
            dialog.dismiss();
            recycleStack(undoStack);
            if (onSave != null) {
                onSave.onSave(result);
            } else {
                result.recycle();
            }
        };
        dialog.setOnDismissListener(d -> {
            dismissBar(activeBar);
            editor.cancelOverlay();
            if (!handedOff[0]) {
                Bitmap cur = editor.getBitmap();
                editor.setBitmap(null);
                if (cur != null && !cur.isRecycled()) {
                    cur.recycle();
                }
                recycleStack(undoStack);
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

    private static LinearLayout.LayoutParams toolParams(Activity activity) {
        // 权重均分胶囊宽度，间距随屏幕自适应
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        return lp;
    }

    /** 工具按钮：图标 + 文字固定 3dp 间距（与图片胶囊「编辑 / 涂鸦」一致），整体在均分格内居中。 */
    private static final class ToolCell {
        final LinearLayout root;
        final ImageView icon;
        final TextView label;

        ToolCell(LinearLayout root, ImageView icon, TextView label) {
            this.root = root;
            this.icon = icon;
            this.label = label;
        }
    }

    private static ToolCell toolWithIcon(Activity activity, String text, int iconRes, int color) {
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(android.view.Gravity.CENTER);
        root.setBackgroundResource(R.drawable.ln_bg_menu_item);
        root.setClickable(true);
        root.setMinimumHeight(EditorChrome.dp(activity, 38));
        root.setPadding(EditorChrome.dp(activity, 2), EditorChrome.dp(activity, 5),
                EditorChrome.dp(activity, 2), EditorChrome.dp(activity, 5));

        ImageView iv = new ImageView(activity);
        iv.setImageResource(iconRes);
        iv.setImageTintList(ColorStateList.valueOf(color));
        int is = EditorChrome.dp(activity, 18);
        root.addView(iv, new LinearLayout.LayoutParams(is, is));

        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextSize(13f);
        tv.setTextColor(color);
        tv.setSingleLine(true);
        tv.setIncludeFontPadding(false);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMarginStart(EditorChrome.dp(activity, 3));
        root.addView(tv, tlp);
        return new ToolCell(root, iv, tv);
    }

    private static ToolCell addTool(Activity activity, LinearLayout parent, String label,
                                    int iconRes, int color) {
        ToolCell cell = toolWithIcon(activity, label, iconRes, color);
        parent.addView(cell.root, toolParams(activity));
        return cell;
    }

    private static ToolCell addTool(Activity activity, LinearLayout parent, String label,
                                    int iconRes, int color, View.OnClickListener click) {
        ToolCell cell = toolWithIcon(activity, label, iconRes, color);
        cell.root.setOnClickListener(click);
        parent.addView(cell.root, toolParams(activity));
        return cell;
    }

    private static void dismissBar(PopupWindow[] ref) {
        if (ref != null && ref[0] != null) {
            try {
                ref[0].dismiss();
            } catch (Throwable ignored) {
            }
            ref[0] = null;
        }
    }

    private static void dismissBar(PopupWindow bar) {
        if (bar != null) {
            try {
                bar.dismiss();
            } catch (Throwable ignored) {
            }
        }
    }

    private interface OnIndexPick {
        void onPick(int index);
    }

    /**
     * 在底部胶囊上方再弹一个小胶囊（翻转方向 / 框选形状 / 文字贴纸的取消与完成）。
     * 液态皮肤沿用半透明白胶囊，正常黑白皮肤用纯色胶囊。
     */
    private static PopupWindow showSubCapsule(final Activity activity, final int skin,
                                             final View anchor, final String[] labels,
                                             final int[] icons, final OnIndexPick pick) {
        if (anchor == null) {
            return null;
        }
        final int accent = activity.getColor(R.color.blue);
        final int textColor = activity.getColor(R.color.text_primary);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(android.view.Gravity.CENTER_VERTICAL);
        box.setPadding(EditorChrome.dp(activity, 4), EditorChrome.dp(activity, 2),
                EditorChrome.dp(activity, 4), EditorChrome.dp(activity, 2));

        final PopupWindow[] self = new PopupWindow[1];
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            TextView item = new TextView(activity);
            item.setText(labels[i]);
            item.setTextSize(12.5f);
            item.setTextColor(textColor);
            if (icons != null && i < icons.length && icons[i] != 0) {
                item.setCompoundDrawablesRelativeWithIntrinsicBounds(icons[i], 0, 0, 0);
                item.setCompoundDrawableTintList(ColorStateList.valueOf(accent));
                item.setCompoundDrawablePadding(EditorChrome.dp(activity, 3));
            }
            item.setGravity(android.view.Gravity.CENTER);
            item.setBackgroundResource(R.drawable.ln_bg_menu_item);
            item.setPadding(EditorChrome.dp(activity, 9), EditorChrome.dp(activity, 8),
                    EditorChrome.dp(activity, 9), EditorChrome.dp(activity, 8));
            item.setIncludeFontPadding(false);
            item.setClickable(true);
            item.setOnClickListener(v -> {
                if (self[0] != null) {
                    self[0].dismiss();
                }
                pick.onPick(index);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                lp.setMarginStart(EditorChrome.dp(activity, 3));
            }
            box.addView(item, lp);
        }

        PopupWindow popup = new PopupWindow(box,
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(ContextCompat.getDrawable(activity,
                skin == 0 ? R.drawable.ln_bg_dock : R.drawable.ln_bg_dock_solid));
        popup.setOutsideTouchable(true);
        popup.setElevation(EditorChrome.dp(activity, 8));
        self[0] = popup;

        int spec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        box.measure(spec, spec);
        int w = box.getMeasuredWidth();
        int h = box.getMeasuredHeight();
        int[] loc = new int[2];
        anchor.getLocationOnScreen(loc);
        int screenW = activity.getResources().getDisplayMetrics().widthPixels;
        int gap = EditorChrome.dp(activity, 8);
        int x = loc[0] + (anchor.getWidth() - w) / 2;
        x = Math.max(EditorChrome.dp(activity, 10), Math.min(x, screenW - w - EditorChrome.dp(activity, 10)));
        int y = loc[1] - h - gap;
        popup.showAtLocation(anchor, android.view.Gravity.NO_GRAVITY, x, Math.max(EditorChrome.dp(activity, 10), y));
        return popup;
    }

    // ---------- 公共弹窗 ----------

    private static LinearLayout dialogPanel(Activity a, int skin) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(skin == 0 ? R.drawable.ln_bg_dialog : R.drawable.ln_bg_dialog_solid);
        int pad = EditorChrome.dp(a, 18);
        box.setPadding(pad, pad, pad, pad);
        return box;
    }

    private static TextView dialogTitle(Activity a, String text) {
        TextView title = new TextView(a);
        title.setText(text);
        title.setTextSize(16f);
        title.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        title.setTextColor(a.getColor(R.color.text_primary));
        return title;
    }

    private static void showDialogSized(Activity activity, Dialog dlg, View content) {
        dlg.setContentView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dlg.show();
        Window window = dlg.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.width = Math.min((int) (activity.getResources().getDisplayMetrics().widthPixels * 0.86f),
                    EditorChrome.dp(activity, 360));
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            window.setAttributes(lp);
        }
    }

    private static LinearLayout dialogActions(Activity activity, int subColor, int accent,
                                              String okLabel, View.OnClickListener onOk, View.OnClickListener onCancel) {
        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(android.view.Gravity.END);
        TextView cancel = EditorChrome.toolButton(activity, "取消", subColor);
        cancel.setOnClickListener(onCancel);
        actions.addView(cancel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView ok = EditorChrome.toolButton(activity, okLabel, accent);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        olp.setMarginStart(EditorChrome.dp(activity, 8));
        ok.setOnClickListener(onOk);
        actions.addView(ok, olp);
        return actions;
    }

    // ---------- 添加文字（自由拖动） ----------

    private static void showTextInputDialog(final Activity activity, final int skin,
                                            final EditorView editor,
                                            final ArrayDeque<Bitmap> undoStack,
                                            final View anchor, final PopupWindow[] activeBar) {
        final int accent = activity.getColor(R.color.blue);
        final int subColor = activity.getColor(R.color.text_secondary);
        final int textColor = activity.getColor(R.color.text_primary);

        final Dialog dlg = new Dialog(activity, R.style.LnDialogGlass);
        LinearLayout box = dialogPanel(activity, skin);
        box.addView(dialogTitle(activity, "添加文字"), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final EditText input = new EditText(activity);
        input.setHint("输入要添加的文字");
        input.setSingleLine(true);
        input.setTextSize(14.5f);
        input.setTextColor(textColor);
        input.setHintTextColor(activity.getColor(R.color.ln_text_hint));
        input.setBackgroundResource(R.drawable.ln_bg_search);
        input.setPadding(EditorChrome.dp(activity, 12), EditorChrome.dp(activity, 10),
                EditorChrome.dp(activity, 12), EditorChrome.dp(activity, 10));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = EditorChrome.dp(activity, 12);
        box.addView(input, ilp);

        final int[] chosen = {TEXT_COLORS[0]};
        LinearLayout colors = new LinearLayout(activity);
        colors.setOrientation(LinearLayout.HORIZONTAL);
        colors.setGravity(android.view.Gravity.CENTER);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = EditorChrome.dp(activity, 12);
        box.addView(colors, rlp);
        final View[] dots = new View[TEXT_COLORS.length];
        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            for (int i = 0; i < dots.length; i++) {
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                g.setColor(TEXT_COLORS[i]);
                boolean sel = TEXT_COLORS[i] == chosen[0];
                g.setStroke(EditorChrome.dp(activity, sel ? 3f : 1f), sel ? accent : 0x33000000);
                dots[i].setBackground(g);
            }
        };
        int dotSize = EditorChrome.dp(activity, 24);
        for (int i = 0; i < TEXT_COLORS.length; i++) {
            final int color = TEXT_COLORS[i];
            View dot = new View(activity);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dotSize, dotSize);
            lp.setMarginStart(EditorChrome.dp(activity, 4));
            lp.setMarginEnd(EditorChrome.dp(activity, 4));
            dot.setOnClickListener(v -> {
                chosen[0] = color;
                refresh[0].run();
            });
            dots[i] = dot;
            colors.addView(dot, lp);
        }
        refresh[0].run();

        TextView hint = new TextView(activity);
        hint.setText("添加后可拖动到任意位置");
        hint.setTextSize(12f);
        hint.setTextColor(subColor);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = EditorChrome.dp(activity, 8);
        box.addView(hint, hlp);

        LinearLayout actions = dialogActions(activity, subColor, accent, "添加", v -> {
            String text = input.getText().toString().trim();
            if (text.isEmpty()) {
                Toast.makeText(activity, "请输入文字", Toast.LENGTH_SHORT).show();
                return;
            }
            Bitmap src = editor.getBitmap();
            if (src == null) {
                dlg.dismiss();
                return;
            }
            Bitmap block = renderTextBlock(src, text, chosen[0]);
            dlg.dismiss();
            startOverlay(activity, skin, editor, undoStack, anchor, activeBar, block,
                    "拖动文字到合适的位置，点「完成」确认");
        }, v -> dlg.dismiss());
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = EditorChrome.dp(activity, 14);
        box.addView(actions, alp);

        showDialogSized(activity, dlg, box);
        input.requestFocus();
        // 添加文字时自动拉起输入法
        Window win = dlg.getWindow();
        if (win != null) {
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        input.postDelayed(() -> {
            if (dlg.isShowing()) {
                android.view.inputmethod.InputMethodManager imm =
                        (android.view.inputmethod.InputMethodManager)
                                activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(input, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                }
            }
        }, 150);
    }

    /** 把一行文字画成透明底块（原图像素尺寸），用于自由拖动。 */
    private static Bitmap renderTextBlock(Bitmap src, String text, int color) {
        int sw = src.getWidth();
        int sh = src.getHeight();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        float size = Math.min(sw, sh) * 0.085f;
        float maxW = sw * 0.86f;
        p.setTextSize(size);
        float tw = p.measureText(text);
        if (tw > maxW && tw > 0) {
            size *= maxW / tw;
            p.setTextSize(size);
            tw = p.measureText(text);
        }
        p.setColor(color);
        float shadowR = Math.max(2f, size * 0.08f);
        p.setShadowLayer(shadowR, 0, Math.max(1f, size * 0.04f), 0x99000000);
        Paint.FontMetrics fm = p.getFontMetrics();
        float pad = shadowR * 2f + Math.max(2f, size * 0.06f);
        int bw = (int) Math.ceil(tw + pad * 2);
        int bh = (int) Math.ceil((fm.descent - fm.ascent) + pad * 2);
        Bitmap out = Bitmap.createBitmap(Math.max(1, bw), Math.max(1, bh), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawText(text, pad, pad - fm.ascent, p);
        return out;
    }

    /** 进入自由拖动状态：图片上显示可拖动的文字 / 贴纸块，上方胶囊给「取消 / 完成」。 */
    private static void startOverlay(final Activity activity, final int skin, final EditorView editor,
                                     final ArrayDeque<Bitmap> undoStack, final View anchor,
                                     final PopupWindow[] activeBar, final Bitmap block, final String hint) {
        if (block == null) {
            return;
        }
        dismissBar(activeBar);
        editor.addOverlay(block, 1f, false);
        if (hint != null && !hint.isEmpty()) {
            Toast.makeText(activity, hint, Toast.LENGTH_SHORT).show();
        }
        final PopupWindow[] self = new PopupWindow[1];
        self[0] = showSubCapsule(activity, skin, anchor,
                new String[]{"取消", "完成"},
                new int[]{R.drawable.ln_ic_close, R.drawable.ln_ic_done},
                index -> {
                    if (activeBar != null) {
                        activeBar[0] = null;
                    }
                    if (index == 0) {
                        editor.removeActiveOverlay();
                    } else {
                        Bitmap out = editor.applyOverlay();
                        if (out != null) {
                            pushAndSet(editor, undoStack, out);
                        }
                    }
                });
        if (activeBar != null) {
            activeBar[0] = self[0];
        }
    }

    /** 添加贴纸后的胶囊：删除当前贴纸 / +1 再复制一个 / 完成并合成。 */
    private static void showStickerCapsule(final Activity activity, final int skin,
                                           final EditorView editor, final ArrayDeque<Bitmap> undoStack,
                                           final View anchor, final PopupWindow[] activeBar) {
        dismissBar(activeBar);
        final PopupWindow[] self = new PopupWindow[1];
        self[0] = showSubCapsule(activity, skin, anchor,
                new String[]{"删除", "+1", "完成"},
                new int[]{R.drawable.ln_ic_trash, R.drawable.ln_ic_add, R.drawable.ln_ic_done},
                index -> {
                    if (activeBar != null) {
                        activeBar[0] = null;
                    }
                    if (index == 0) {
                        if (editor.removeActiveOverlay()) {
                            showStickerCapsule(activity, skin, editor, undoStack, anchor, activeBar);
                        }
                    } else if (index == 1) {
                        editor.duplicateActiveOverlay();
                        showStickerCapsule(activity, skin, editor, undoStack, anchor, activeBar);
                    } else {
                        // 完成只收起胶囊：贴纸图层保留在画布上，点贴纸仍可再次删除 / +1，保存时统一合成
                        editor.clearActiveOverlay();
                    }
                });
        if (activeBar != null) {
            activeBar[0] = self[0];
        }
    }

    private static void startStickerOverlay(final Activity activity, final int skin,
                                            final EditorView editor,
                                            final ArrayDeque<Bitmap> undoStack,
                                            final View anchor, final PopupWindow[] activeBar,
                                            final Bitmap block, final float initialScale) {
        if (block == null) {
            return;
        }
        dismissBar(activeBar);
        editor.addOverlay(block, initialScale, true);
        showStickerCapsule(activity, skin, editor, undoStack, anchor, activeBar);
    }

    // ---------- 贴纸（内置表情 + 自定义图片，自由拖动） ----------

    private static void showStickerDialog(final Activity activity, final int skin,
                                          final EditorView editor, final ArrayDeque<Bitmap> undoStack,
                                          final View anchor, final PopupWindow[] activeBar,
                                          final CollagePicker picker, final Dialog editorDialog) {
        final int accent = activity.getColor(R.color.blue);
        final int subColor = activity.getColor(R.color.text_secondary);
        final int textColor = activity.getColor(R.color.text_primary);

        final Dialog dlg = new Dialog(activity, R.style.LnDialogGlass);
        LinearLayout box = dialogPanel(activity, skin);

        box.addView(dialogTitle(activity, "添加贴纸"), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView hint = new TextView(activity);
        hint.setText("点表情贴上后可拖动 / 双指缩放；点贴纸可删除或 +1；也可从相册选自定义图片");
        hint.setTextSize(12f);
        hint.setTextColor(subColor);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = EditorChrome.dp(activity, 4);
        box.addView(hint, hlp);

        // 自定义图片入口
        TextView custom = EditorChrome.toolButton(activity, "自定义图片", accent);
        custom.setTextSize(13f);
        custom.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ln_ic_gallery, 0, 0, 0);
        custom.setCompoundDrawableTintList(ColorStateList.valueOf(accent));
        custom.setCompoundDrawablePadding(EditorChrome.dp(activity, 6));
        custom.setGravity(android.view.Gravity.CENTER);
        custom.setBackgroundResource(R.drawable.ln_bg_btn_soft);
        LinearLayout.LayoutParams culp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, EditorChrome.dp(activity, 42));
        culp.topMargin = EditorChrome.dp(activity, 10);
        box.addView(custom, culp);
        custom.setOnClickListener(v -> {
            if (picker == null) {
                Toast.makeText(activity, "当前无法选择图片", Toast.LENGTH_SHORT).show();
                return;
            }
            dlg.dismiss();
            picker.pickCollageImages(new CollageResult() {
                @Override
                public void onImages(List<Uri> uris) {
                    if (uris == null || uris.isEmpty()) {
                        return;
                    }
                    final android.content.Context app = activity.getApplicationContext();
                    new Thread(() -> {
                        Bitmap decoded = null;
                        try {
                            // 自定义贴纸保留更高分辨率，避免放大后发虚 / 被压缩
                            decoded = NoteImages.decodeUri(app, uris.get(0), 2048);
                        } catch (Throwable ignored) {
                        }
                        final Bitmap d = decoded;
                        activity.runOnUiThread(() -> {
                            if (d == null) {
                                return;
                            }
                            if (!editorDialog.isShowing() || editor.getBitmap() == null) {
                                d.recycle();
                                return;
                            }
                            Bitmap src = editor.getBitmap();
                            float initial = Math.min(src.getWidth(), src.getHeight()) * 0.26f
                                    / Math.max(d.getWidth(), d.getHeight());
                            startStickerOverlay(activity, skin, editor, undoStack, anchor, activeBar,
                                    d, initial);
                        });
                    }, "custom-sticker").start();
                }

                @Override
                public void onCancel() {
                }
            });
        });

        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout grid = new LinearLayout(activity);
        grid.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(grid, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout row = null;
        for (int i = 0; i < NoteAdapter.KA_EMOJI_COUNT; i++) {
            if (i % 6 == 0) {
                row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                glp.topMargin = EditorChrome.dp(activity, 6);
                grid.addView(row, glp);
            }
            android.widget.ImageView iv = new android.widget.ImageView(activity);
            iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            iv.setImageResource(NoteAdapter.kaEmojiRes(activity, i));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, EditorChrome.dp(activity, 46), 1f);
            lp.setMarginStart(EditorChrome.dp(activity, 4));
            lp.setMarginEnd(EditorChrome.dp(activity, 4));
            row.addView(iv, lp);
            final int index = i;
            iv.setOnClickListener(v -> {
                Bitmap src = editor.getBitmap();
                if (src == null) {
                    dlg.dismiss();
                    return;
                }
                Bitmap sticker;
                try {
                    sticker = BitmapFactory.decodeResource(activity.getResources(),
                            NoteAdapter.kaEmojiRes(activity, index));
                } catch (Throwable t) {
                    sticker = null;
                }
                if (sticker == null) {
                    return;
                }
                float initial = Math.min(src.getWidth(), src.getHeight()) * 0.16f
                        / Math.max(sticker.getWidth(), sticker.getHeight());
                dlg.dismiss();
                startStickerOverlay(activity, skin, editor, undoStack, anchor, activeBar,
                        sticker, initial);
            });
        }
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, EditorChrome.dp(activity, 290));
        slp.topMargin = EditorChrome.dp(activity, 6);
        box.addView(scroll, slp);

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(android.view.Gravity.END);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = EditorChrome.dp(activity, 10);
        box.addView(actions, alp);
        TextView cancel = EditorChrome.toolButton(activity, "取消", subColor);
        cancel.setOnClickListener(v -> dlg.dismiss());
        actions.addView(cancel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        showDialogSized(activity, dlg, box);
    }

    private static void recycleStack(ArrayDeque<Bitmap> stack) {
        while (!stack.isEmpty()) {
            Bitmap b = stack.pop();
            if (b != null && !b.isRecycled()) {
                b.recycle();
            }
        }
    }

    private static void pushAndSet(EditorView editor, ArrayDeque<Bitmap> undoStack, Bitmap next) {
        if (next == null) {
            return;
        }
        editor.cancelOverlay();
        Bitmap cur = editor.getBitmap();
        if (cur != null) {
            undoStack.push(cur);
            if (undoStack.size() > 8) {
                Bitmap old = undoStack.removeLast();
                if (old != null && old != next && !old.isRecycled()) {
                    old.recycle();
                }
            }
        }
        editor.setBitmap(next);
    }

    /** 把当前浮层合并进底图（旋转 / 翻转 / 裁切等操作前调用，避免贴纸被丢弃）。 */
    private static void commitLayers(EditorView editor) {
        if (!editor.hasOverlay()) {
            return;
        }
        Bitmap merged = editor.applyOverlay();
        if (merged == null) {
            return;
        }
        Bitmap old = editor.getBitmap();
        editor.setBitmap(merged);
        if (old != null && !old.isRecycled()) {
            old.recycle();
        }
    }

    private static void flip(EditorView editor, ArrayDeque<Bitmap> undoStack, boolean horizontal) {
        commitLayers(editor);
        Bitmap src = editor.getBitmap();
        if (src == null) {
            return;
        }
        Matrix m = new Matrix();
        m.postScale(horizontal ? -1f : 1f, horizontal ? 1f : -1f);
        pushAndSet(editor, undoStack,
                Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true));
    }

    /** 选区的长边决定切的方向：宽则切掉一条横带上下拼接，高则切掉一条竖带左右拼接。 */
    private static Bitmap cutOut(Bitmap src, Rect r) {
        int w = src.getWidth();
        int h = src.getHeight();
        Rect rr = new Rect(Math.max(0, r.left), Math.max(0, r.top),
                Math.min(w, r.right), Math.min(h, r.bottom));
        boolean horizontalCut = rr.width() >= rr.height();
        if (horizontalCut && h - rr.height() < 1) {
            horizontalCut = false;
        }
        if (!horizontalCut && w - rr.width() < 1) {
            horizontalCut = true;
        }
        if (horizontalCut) {
            int newH = h - rr.height();
            if (newH < 1) {
                return null;
            }
            Bitmap out = Bitmap.createBitmap(w, newH, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(out);
            cv.drawBitmap(src, 0, 0, null);
            cv.save();
            cv.clipRect(0, rr.top, w, newH);
            cv.drawBitmap(src, 0, -rr.height(), null);
            cv.restore();
            return out;
        }
        int newW = w - rr.width();
        if (newW < 1) {
            return null;
        }
        Bitmap out = Bitmap.createBitmap(newW, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        cv.drawBitmap(src, 0, 0, null);
        cv.save();
        cv.clipRect(rr.left, 0, newW, h);
        cv.drawBitmap(src, -rr.width(), 0, null);
        cv.restore();
        return out;
    }

    /** 显示图片并处理框选手势的画布（移植自宿主 PhotoEditorActivity.EditorView）。 */
    public static class EditorView extends View {
        public static final int SHAPE_RECT = 0;
        public static final int SHAPE_ELLIPSE = 1;
        public static final int SHAPE_FREE = 2;

        private Bitmap bmp;
        private final RectF dst = new RectF();
        private final Paint imagePaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        private final Paint boxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cornerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private RectF sel;
        private Path freePath;
        private int shape = SHAPE_RECT;
        private boolean selectMode;
        private float downX;
        private float downY;
        private SelectionListener listener;
        /** 浮在画布上的文字 / 贴纸图层（可多个），坐标为视图坐标，scale 为相对位图像素的缩放。 */
        private static final class OverlayItem {
            Bitmap bitmap;
            float cx;
            float cy;
            float scale;
            boolean sticker;

            OverlayItem(Bitmap bitmap, float cx, float cy, float scale, boolean sticker) {
                this.bitmap = bitmap;
                this.cx = cx;
                this.cy = cy;
                this.scale = scale;
                this.sticker = sticker;
            }
        }

        private final java.util.ArrayList<OverlayItem> overlays = new java.util.ArrayList<>();
        private OverlayItem activeOverlay;
        private OnOverlayTapListener overlayTapListener;
        private boolean draggingOverlay;
        private float dragDx;
        private float dragDy;
        private android.view.ScaleGestureDetector scaleDetector;

        public interface SelectionListener {
            void onSelectionChanged(boolean hasSelection);
        }

        public EditorView(Context c) {
            super(c);
            initPaints();
        }

        public EditorView(Context c, android.util.AttributeSet attrs) {
            super(c, attrs);
            initPaints();
        }

        private void initPaints() {
            boxPaint.setColor(0x3300A0FF);
            boxPaint.setStyle(Paint.Style.FILL);
            borderPaint.setColor(0xFF2F80ED);
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(dp(2));
            borderPaint.setPathEffect(new android.graphics.DashPathEffect(new float[]{dp(6), dp(4)}, 0));
            cornerPaint.setColor(0xFF2F80ED);
            scaleDetector = new android.view.ScaleGestureDetector(getContext(),
                    new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                        @Override
                        public boolean onScale(android.view.ScaleGestureDetector detector) {
                            if (activeOverlay == null) {
                                return false;
                            }
                            activeOverlay.scale = clamp(activeOverlay.scale * detector.getScaleFactor(),
                                    0.02f, 12f);
                            invalidate();
                            return true;
                        }
                    });
        }

        private float dp(float v) {
            return v * getResources().getDisplayMetrics().density;
        }

        public void setSelectionListener(SelectionListener l) {
            listener = l;
        }

        private void notifySelection() {
            if (listener != null) {
                listener.onSelectionChanged(sel != null);
            }
        }

        public void setBitmap(Bitmap b) {
            bmp = b;
            sel = null;
            freePath = null;
            computeDst();
            notifySelection();
            invalidate();
        }

        public Bitmap getBitmap() {
            return bmp;
        }

        public boolean isSelectMode() {
            return selectMode;
        }

        public int getShape() {
            return shape;
        }

        public void setShape(int s) {
            shape = s;
            sel = null;
            freePath = null;
            notifySelection();
            invalidate();
        }

        public void setSelectMode(boolean on) {
            selectMode = on;
            if (!on) {
                sel = null;
                freePath = null;
            }
            notifySelection();
            invalidate();
        }

        public void clearSelection() {
            sel = null;
            freePath = null;
            notifySelection();
            invalidate();
        }

        public boolean hasOverlay() {
            return !overlays.isEmpty();
        }

        /** 添加一个可拖动 / 双指缩放的浮层（贴纸或文字），初始放在图片正中。 */
        public void addOverlay(Bitmap block, float initialScale, boolean sticker) {
            if (block == null) {
                return;
            }
            OverlayItem item = new OverlayItem(block, dst.centerX(), dst.centerY(), initialScale, sticker);
            overlays.add(item);
            activeOverlay = item;
            draggingOverlay = false;
            invalidate();
        }

        /** 兼容旧调用：按原像素尺度添加浮层。 */
        public void setOverlay(Bitmap block) {
            addOverlay(block, 1f, false);
        }

        public interface OnOverlayTapListener {
            void onOverlayTapped(boolean sticker);
        }

        public void setOnOverlayTapListener(OnOverlayTapListener l) {
            overlayTapListener = l;
        }

        public void clearActiveOverlay() {
            activeOverlay = null;
            draggingOverlay = false;
            invalidate();
        }

        /** 删除当前选中的贴纸 / 文字图层；返回是否还有图层。 */
        public boolean removeActiveOverlay() {
            if (activeOverlay == null) {
                return hasOverlay();
            }
            overlays.remove(activeOverlay);
            if (activeOverlay.bitmap != null && !activeOverlay.bitmap.isRecycled()) {
                activeOverlay.bitmap.recycle();
            }
            activeOverlay = overlays.isEmpty() ? null : overlays.get(overlays.size() - 1);
            draggingOverlay = false;
            invalidate();
            return hasOverlay();
        }

        /** +1：复制当前贴纸，略微错开位置并选中新的一份。 */
        public boolean duplicateActiveOverlay() {
            if (activeOverlay == null || activeOverlay.bitmap == null) {
                return false;
            }
            Bitmap copy;
            try {
                copy = activeOverlay.bitmap.copy(Bitmap.Config.ARGB_8888, true);
            } catch (Throwable t) {
                copy = null;
            }
            if (copy == null) {
                return false;
            }
            float dx = dp(16);
            float dy = dp(16);
            OverlayItem item = new OverlayItem(copy,
                    clamp(activeOverlay.cx + dx, dst.left, dst.right),
                    clamp(activeOverlay.cy + dy, dst.top, dst.bottom),
                    activeOverlay.scale, activeOverlay.sticker);
            overlays.add(item);
            activeOverlay = item;
            draggingOverlay = false;
            invalidate();
            return true;
        }

        public void cancelOverlay() {
            for (OverlayItem item : overlays) {
                if (item.bitmap != null && !item.bitmap.isRecycled()) {
                    item.bitmap.recycle();
                }
            }
            overlays.clear();
            activeOverlay = null;
            draggingOverlay = false;
            invalidate();
        }

        /** 把所有浮层按当前位置 / 缩放合成进原图，返回新位图（原图不变，调用方负责入撤销栈）。 */
        public Bitmap applyOverlay() {
            if (overlays.isEmpty() || bmp == null || dst.isEmpty() || dst.width() <= 0) {
                return null;
            }
            int bw = bmp.getWidth();
            int bh = bmp.getHeight();
            Bitmap out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            c.drawBitmap(bmp, 0, 0, null);
            float sx = bw / dst.width();
            float sy = bh / dst.height();
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            for (OverlayItem item : overlays) {
                float cx = (item.cx - dst.left) * sx;
                float cy = (item.cy - dst.top) * sy;
                float ow = item.bitmap.getWidth() * item.scale;
                float oh = item.bitmap.getHeight() * item.scale;
                c.drawBitmap(item.bitmap, null,
                        new RectF(cx - ow / 2f, cy - oh / 2f, cx + ow / 2f, cy + oh / 2f), p);
                if (!item.bitmap.isRecycled()) {
                    item.bitmap.recycle();
                }
            }
            overlays.clear();
            activeOverlay = null;
            draggingOverlay = false;
            invalidate();
            return out;
        }

        private void computeDst() {
            dst.setEmpty();
            if (bmp == null || getWidth() == 0 || getHeight() == 0) {
                return;
            }
            float s = Math.min(getWidth() / (float) bmp.getWidth(), getHeight() / (float) bmp.getHeight());
            float w = bmp.getWidth() * s;
            float h = bmp.getHeight() * s;
            float left = (getWidth() - w) / 2f;
            float top = (getHeight() - h) / 2f;
            dst.set(left, top, left + w, top + h);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            computeDst();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (bmp == null) {
                return;
            }
            canvas.drawBitmap(bmp, null, dst, imagePaint);
            if (!overlays.isEmpty() && dst.width() > 0) {
                float s = dst.width() / bmp.getWidth();
                for (OverlayItem item : overlays) {
                    float ow = item.bitmap.getWidth() * s * item.scale;
                    float oh = item.bitmap.getHeight() * s * item.scale;
                    RectF r = new RectF(item.cx - ow / 2f, item.cy - oh / 2f,
                            item.cx + ow / 2f, item.cy + oh / 2f);
                    canvas.drawBitmap(item.bitmap, null, r, imagePaint);
                }
            }
            if (sel != null) {
                if (shape == SHAPE_ELLIPSE) {
                    canvas.drawOval(sel, boxPaint);
                    canvas.drawOval(sel, borderPaint);
                } else if (shape == SHAPE_FREE && freePath != null) {
                    canvas.drawPath(freePath, boxPaint);
                    canvas.drawPath(freePath, borderPaint);
                } else {
                    canvas.drawRect(sel, boxPaint);
                    canvas.drawRect(sel, borderPaint);
                }
                float hd = dp(4);
                float[] xs = {sel.left, sel.right};
                float[] ys = {sel.top, sel.bottom};
                for (float x : xs) {
                    for (float y : ys) {
                        canvas.drawCircle(x, y, hd, cornerPaint);
                    }
                }
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (bmp == null || dst.isEmpty()) {
                return false;
            }
            if (!overlays.isEmpty()) {
                return dragOverlay(e);
            }
            if (!selectMode) {
                return false;
            }
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = clampX(e.getX());
                    downY = clampY(e.getY());
                    if (shape == SHAPE_FREE) {
                        freePath = new Path();
                        freePath.moveTo(downX, downY);
                        freePath.lineTo(downX + 0.01f, downY);
                        sel = new RectF(downX, downY, downX + 0.01f, downY + 0.01f);
                    } else {
                        sel = new RectF(downX, downY, downX, downY);
                    }
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float x = clampX(e.getX());
                    float y = clampY(e.getY());
                    if (shape == SHAPE_FREE) {
                        if (freePath != null) {
                            freePath.lineTo(x, y);
                            RectF b = new RectF();
                            freePath.computeBounds(b, true);
                            sel = b;
                        }
                    } else {
                        sel = new RectF(Math.min(downX, x), Math.min(downY, y),
                                Math.max(downX, x), Math.max(downY, y));
                    }
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (shape == SHAPE_FREE && freePath != null) {
                        freePath.close();
                        RectF b = new RectF();
                        freePath.computeBounds(b, true);
                        sel = b;
                    }
                    // 不设最小尺寸限制：轻点或极小框选也保留（至少 1px，避免空选区）
                    if (sel != null && (sel.width() <= 0f || sel.height() <= 0f)) {
                        sel = new RectF(sel.left, sel.top,
                                sel.left + Math.max(0.5f, sel.width()),
                                sel.top + Math.max(0.5f, sel.height()));
                    }
                    notifySelection();
                    invalidate();
                    return true;
                default:
                    return true;
            }
        }

        private boolean dragOverlay(MotionEvent e) {
            scaleDetector.onTouchEvent(e);
            float x = e.getX();
            float y = e.getY();
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_POINTER_DOWN) {
                // 第二根手指落下 → 进入双指缩放，暂停拖动
                draggingOverlay = false;
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                return true;
            }
            if (scaleDetector.isInProgress()) {
                return true;
            }
            switch (action) {
                case MotionEvent.ACTION_DOWN: {
                    float s = dst.width() / bmp.getWidth();
                    float tol = dp(18);
                    // 从上层往下找命中的贴纸，点击即选中它（之后可删除 / +1）
                    for (int i = overlays.size() - 1; i >= 0; i--) {
                        OverlayItem item = overlays.get(i);
                        float ow = item.bitmap.getWidth() * s * item.scale;
                        float oh = item.bitmap.getHeight() * s * item.scale;
                        if (Math.abs(x - item.cx) <= Math.max(ow / 2f, tol)
                                && Math.abs(y - item.cy) <= Math.max(oh / 2f, tol)) {
                            activeOverlay = item;
                            draggingOverlay = true;
                            dragDx = item.cx - x;
                            dragDy = item.cy - y;
                            invalidate();
                            if (overlayTapListener != null) {
                                overlayTapListener.onOverlayTapped(item.sticker);
                            }
                            break;
                        }
                    }
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    return true;
                }
                case MotionEvent.ACTION_MOVE:
                    if (draggingOverlay && activeOverlay != null) {
                        activeOverlay.cx = clamp(x + dragDx, dst.left, dst.right);
                        activeOverlay.cy = clamp(y + dragDy, dst.top, dst.bottom);
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    draggingOverlay = false;
                    return true;
                default:
                    return true;
            }
        }

        private static float clamp(float v, float min, float max) {
            return v < min ? min : Math.min(v, max);
        }

        private float clampX(float x) {
            return Math.max(dst.left, Math.min(dst.right, x));
        }

        private float clampY(float y) {
            return Math.max(dst.top, Math.min(dst.bottom, y));
        }

        /** 把视图坐标里的选区换算成原图坐标；没有有效选区时返回 null。允许 1px 的极小选区。 */
        public Rect selectionBitmapRect() {
            if (sel == null || bmp == null || dst.isEmpty() || dst.width() <= 0 || dst.height() <= 0) {
                return null;
            }
            float sx = bmp.getWidth() / dst.width();
            float sy = bmp.getHeight() / dst.height();
            int left = Math.round((sel.left - dst.left) * sx);
            int top = Math.round((sel.top - dst.top) * sy);
            int right = Math.round((sel.right - dst.left) * sx);
            int bottom = Math.round((sel.bottom - dst.top) * sy);
            left = Math.max(0, Math.min(bmp.getWidth() - 1, left));
            top = Math.max(0, Math.min(bmp.getHeight() - 1, top));
            right = Math.max(left + 1, Math.min(bmp.getWidth(), right));
            bottom = Math.max(top + 1, Math.min(bmp.getHeight(), bottom));
            return new Rect(left, top, right, bottom);
        }

        /** 按当前选区形状取出结果：矩形直接裁切；椭圆 / 套索保留形状内像素，形状外填白。 */
        public Bitmap cropSelection() {
            Rect r = selectionBitmapRect();
            if (r == null || bmp == null) {
                return null;
            }
            if (shape != SHAPE_ELLIPSE && shape != SHAPE_FREE) {
                return Bitmap.createBitmap(bmp, r.left, r.top, r.width(), r.height());
            }
            if (shape == SHAPE_FREE && freePath == null) {
                return Bitmap.createBitmap(bmp, r.left, r.top, r.width(), r.height());
            }
            Bitmap out = Bitmap.createBitmap(r.width(), r.height(), Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            c.drawColor(0xFFFFFFFF);
            Path mask = new Path();
            if (shape == SHAPE_ELLIPSE) {
                mask.addOval(new RectF(0, 0, r.width(), r.height()), Path.Direction.CW);
            } else {
                // 视图坐标 → 原图坐标 → 裁剪结果坐标
                float sx = bmp.getWidth() / dst.width();
                float sy = bmp.getHeight() / dst.height();
                Matrix m = new Matrix();
                m.setScale(sx, sy);
                m.postTranslate(-dst.left * sx - r.left, -dst.top * sy - r.top);
                freePath.transform(m, mask);
            }
            c.save();
            c.clipPath(mask);
            c.drawBitmap(bmp, -r.left, -r.top, imagePaint);
            c.restore();
            return out;
        }
    }
}
