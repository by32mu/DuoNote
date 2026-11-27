package com.duonote.BigFire;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.style.StrikethroughSpan;
import android.text.style.UnderlineSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity implements NoteAdapter.Listener {

    private static final String UI_PREFS = "ui";
    private static final String KEY_FONT = "font_size";
    private static final String KEY_THEME = "theme_mode";
    private static final String KEY_RULE_FILL = "rule_fill";
    private static final String KEY_GRID = "grid_mode";
    private static final String KEY_SKIN = "skin";
    /** 胶囊透明度：0 为实心，100 为完全透出背景。 */
    private static final String KEY_DOCK_ALPHA = "dock_alpha";
    /** 皮肤：0 液态渐变、1 正常黑白（黑/白跟随系统深浅色）。 */
    private static final int SKIN_LIQUID = 0;
    private static final int SKIN_SOLID = 1;

    private NoteStore store;
    private WebDavBackup dav;
    private SharedPreferences uiPrefs;

    private View root;
    private View dockHost;
    private ImageButton btnNew, btnList, btnColumns, btnCloud, btnMore, btnRead;
    private View dock, selectBar;
    private TextView selCount, selAll, selDelete, selCancel;
    private boolean selecting;

    private View listScreen, editorScreen;
    private RecyclerView noteList;
    private View emptyState;
    private TextView emptyText;
    private EditText searchEt;
    /** 列表搜索关键词，空串表示不过滤。 */
    private String query = "";
    private TextView cloudChip;
    private ImageButton viewModeBtn;
    private boolean gridMode;
    private NoteAdapter adapter;

    private EditText titleEt;
    private RuledEditText bodyLeft, bodyRight;
    private TextView editorMeta;
    private ImageButton btnDockUndo, btnDockRedo, btnShare, btnDelete;
    /** 选中文字后弹出的格式栏：字号 / 加粗 / 斜体 / 下划线 / 删除线 / 缩进 / 项目符号。 */
    private View formatBar, formatSizePanel;
    private ImageButton btnFmtSize, btnBold, btnItalic, btnUnderline, btnStrike, btnIndent, btnBullet, btnFmtDone;
    private SeekBar sizeSeek;
    private TextView sizeLabel;
    private boolean formatMode;
    private boolean sizeMode;
    private RuledEditText activeEditor;
    private int activeSelStart;
    private int activeSelEnd;
    private final Runnable hideFormatRunnable = this::hideFormatIfCollapsed;
    /** 保存状态文案，显示在标题栏副标题末尾。 */
    private String savedLabel = "";
    /** 阅读模式：内容只读、不弹键盘。 */
    private boolean reading;
    /** 阅读时是否把右栏并入左栏做单列阅读，以及合并前的原始两栏内容。 */
    private boolean readingMerge;
    private String readingLeftText = "";
    private String readingRightText = "";
    private android.text.method.KeyListener titleKl, leftKl, rightKl;
    private android.text.method.MovementMethod leftMv, rightMv;
    /** 撤销栈：每项为 [标题, 左栏, 右栏]；取消撤销栈同理。 */
    private final java.util.ArrayDeque<String[]> undos = new java.util.ArrayDeque<>();
    private final java.util.ArrayDeque<String[]> redos = new java.util.ArrayDeque<>();
    private String[] lastState;
    private boolean restoringState;
    private final Runnable captureUndo = this::captureState;
    private static final int UNDO_LIMIT = 40;
    private View columns;
    /** 编辑页标题栏：阅读时整条隐藏，正文框上移。 */
    private View editorBar;
    /** 右栏卡片（含描边层），隐藏时左栏铺满整行。 */
    private View rightWrap;

    private NoteStore.Note current;
    private boolean dual;
    private boolean binding;
    private boolean inEditor;
    private int fontSize = 17;
    private boolean ruleFill;
    private int skin;
    /** 胶囊透明度 0–100，只影响胶囊底板，不影响图标与文字。 */
    private int dockTransparency;
    private LiquidBackgroundView liquid;
    private int imeBottom;
    /** 导航栏 / 输入法取最大后的底部占用，供胶囊定位使用。 */
    private int bottomInset;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        uiPrefs = getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE);
        fontSize = uiPrefs.getInt(KEY_FONT, 17);
        dockTransparency = uiPrefs.getInt(KEY_DOCK_ALPHA, 0);
        ruleFill = uiPrefs.getBoolean(KEY_RULE_FILL, false);
        gridMode = uiPrefs.getBoolean(KEY_GRID, false);
        skin = uiPrefs.getInt(KEY_SKIN, SKIN_LIQUID);
        if (skin != SKIN_LIQUID) {
            skin = SKIN_SOLID;
        }
        int themeMode = uiPrefs.getInt(KEY_THEME, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        AppCompatDelegate.setDefaultNightMode(themeMode);

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_main);

        liquid = findViewById(R.id.liquid);
        liquid.setSkin(skin);

        store = NoteStore.get(this);
        dav = new WebDavBackup(this);

        bindShell();
        setupInsets();
        setupScreens();
        setupDock();
        setupFormatBar();
        applyDockAlpha();
        setupBack();

        store.setListener(this::onStoreSaved);
        dav.setSyncListener(this::updateCloudChip);
        refreshList();
        setDockMode(false);
        startDockFloat();
        applySystemBarIcons();
        handleShareIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleShareIntent(intent);
    }

    /** 接收系统发送/分享的文本：新建一篇笔记，内容放在双列左栏并直接打开。 */
    private void handleShareIntent(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) {
            return;
        }
        CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        String content = text == null ? "" : text.toString().trim();
        if (content.isEmpty()) {
            // 笔记以 txt 文件形式分享时，从流里读出正文
            Uri stream = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (stream != null) {
                content = readSharedText(stream);
            }
        }
        if (content.isEmpty()) {
            return;
        }
        intent.setAction(null);
        newDualNote(content, intent.getStringExtra(Intent.EXTRA_SUBJECT));
    }

    /** 新建一篇双列笔记：内容放左栏，右栏留空，直接打开且不弹键盘。 */
    private void newDualNote(String content, String title) {
        if (current != null) {
            // 先把正在编辑的笔记落盘，避免打断导致最后一次输入丢失
            closeEditor();
        }
        NoteStore.Note note = store.create();
        if (title != null && !title.trim().isEmpty()) {
            note.title = title.trim();
        }
        note.body = content;
        note.draft = "";
        store.saveNow();
        openEditor(note, true, false);
    }

    /** 长按新建按钮：把剪贴板文字建成双列笔记（小米笔记不支持第三方分享入口时用这个）。 */
    private void pasteFromClipboard() {
        android.content.ClipboardManager cm =
                (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        CharSequence text = null;
        if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                && cm.getPrimaryClip().getItemCount() > 0) {
            text = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
        }
        String content = text == null ? "" : text.toString().trim();
        if (content.isEmpty()) {
            Toast.makeText(this, "剪贴板没有文字", Toast.LENGTH_SHORT).show();
            return;
        }
        newDualNote(content, null);
        Toast.makeText(this, "已从剪贴板新建，内容在左栏", Toast.LENGTH_SHORT).show();
    }

    private String readSharedText(Uri uri) {
        try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) {
                return "";
            }
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int len;
            while ((len = in.read(buffer)) > 0 && out.size() < 2 * 1024 * 1024) {
                out.write(buffer, 0, len);
            }
            return new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8).trim();
        } catch (Exception e) {
            return "";
        }
    }

    private void bindShell() {
        root = findViewById(R.id.root);
        dockHost = findViewById(R.id.dockHost);
        btnNew = findViewById(R.id.btnNew);
        btnList = findViewById(R.id.btnList);
        btnColumns = findViewById(R.id.btnColumns);
        btnCloud = findViewById(R.id.btnCloud);
        btnMore = findViewById(R.id.btnMore);
        btnRead = findViewById(R.id.btnRead);
        dock = findViewById(R.id.dock);
        selectBar = findViewById(R.id.selectBar);
        selCount = findViewById(R.id.selCount);
        selAll = findViewById(R.id.selAll);
        selDelete = findViewById(R.id.selDelete);
        selCancel = findViewById(R.id.selCancel);
        selAll.setOnClickListener(v -> {
            if (adapter != null) {
                adapter.toggleSelectAll();
            }
        });
        selDelete.setOnClickListener(v -> confirmBatchDelete());
        selCancel.setOnClickListener(v -> exitSelection());
    }

    /** 标题栏/胶囊图标：正常黑白皮肤下改成单色，液态保留彩色渐变。 */
    private void applyHeaderIconSkin() {
        if (btnShare == null) {
            return;
        }
        android.content.res.ColorStateList solidTint =
                android.content.res.ColorStateList.valueOf(getColor(R.color.icon));
        android.content.res.ColorStateList tint = skin == SKIN_SOLID ? solidTint : null;
        btnShare.setImageTintList(tint);
        btnDelete.setImageTintList(tint);
        // 编辑页胶囊：撤销/恢复与双列/阅读同色，液态显示渐变，黑白统一单色
        if (btnDockUndo != null) {
            btnDockUndo.setImageTintList(tint);
        }
        if (btnDockRedo != null) {
            btnDockRedo.setImageTintList(tint);
        }
        if (btnRead != null) {
            btnRead.setImageTintList(tint);
        }
        // 首页胶囊的双列入口始终黑色；只有编辑页里的双列才跟随渐变
        if (btnColumns != null) {
            btnColumns.setImageTintList(skin == SKIN_SOLID || !inEditor ? solidTint : null);
        }
        // 首页右上角列表/宫格：正常黑白用默认黑色图标，液态保留强调色
        if (viewModeBtn != null) {
            viewModeBtn.setImageTintList(android.content.res.ColorStateList.valueOf(
                    getColor(skin == SKIN_SOLID ? R.color.icon : R.color.icon_accent)));
        }
    }

    /** 液态皮肤·浅色下搜索框用玻璃底，让液态背景透出来；其余保持原底色。 */
    private void applySearchSkin() {
        if (searchEt == null) {
            return;
        }
        boolean night = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        boolean glass = skin == SKIN_LIQUID && !night;
        if (glass) {
            searchEt.setBackgroundResource(R.drawable.bg_liquid_search);
        } else {
            searchEt.setBackgroundResource(skin == SKIN_SOLID
                    ? R.drawable.bg_search_solid : R.drawable.bg_btn_soft);
        }
    }

    private void setupInsets() {
        final int baseBottom = Ui.dp(this, 14);
        final int baseSide = Ui.dp(this, 16);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) dockHost.getLayoutParams();
        lp.bottomMargin = baseBottom;
        lp.setMarginStart(baseSide);
        lp.setMarginEnd(baseSide);

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            imeBottom = ime.bottom;
            // 液态背景铺满状态栏，仅内容区避开状态栏高度
            v.setPadding(0, 0, 0, 0);
            View contentView = findViewById(R.id.content);
            if (contentView != null) {
                contentView.setPadding(0, bars.top, 0, 0);
            }

            bottomInset = Math.max(bars.bottom, ime.bottom);
            // 胶囊位置与编辑框留白都在 layoutDock 里统一计算
            layoutDock();
            return insets;
        });
    }

    /**
     * 底部胶囊定位：列表页为悬浮小胶囊；编辑页加宽成与编辑框同宽的工具条，
     * 贴在编辑框底部，视觉上融合进输入卡片。
     */
    private void layoutDock() {
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) dockHost.getLayoutParams();
        p.width = FrameLayout.LayoutParams.WRAP_CONTENT;
        p.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        // 编辑页：胶囊漂浮在编辑框内部（贴底但往里收），列表页：屏幕底部居中
        p.setMarginStart(Ui.dp(this, inEditor ? 0 : 16));
        p.setMarginEnd(Ui.dp(this, inEditor ? 0 : 16));
        p.bottomMargin = bottomInset + Ui.dp(this, inEditor ? 10 : 14);
        dockHost.setLayoutParams(p);

        if (columns != null) {
            // 编辑框延伸到屏幕底部，让工具胶囊落在卡片内部
            columns.setPadding(0, 0, 0, bottomInset + Ui.dp(this, inEditor ? 8 : 96));
        }
    }

    private void setupScreens() {
        ViewGroup content = findViewById(R.id.content);
        LayoutInflater inflater = LayoutInflater.from(this);
        listScreen = inflater.inflate(R.layout.layout_list, content, false);
        editorScreen = inflater.inflate(R.layout.layout_editor, content, false);
        editorScreen.setVisibility(View.GONE);
        content.addView(listScreen);
        content.addView(editorScreen);

        noteList = listScreen.findViewById(R.id.noteList);
        noteList.setLayoutManager(new LinearLayoutManager(this));
        adapter = new NoteAdapter(this);
        noteList.setAdapter(adapter);
        viewModeBtn = listScreen.findViewById(R.id.btnViewMode);
        viewModeBtn.setOnClickListener(v -> {
            gridMode = !gridMode;
            uiPrefs.edit().putBoolean(KEY_GRID, gridMode).apply();
            applyViewMode();
        });
        applyViewMode();
        emptyState = listScreen.findViewById(R.id.emptyState);
        emptyText = listScreen.findViewById(R.id.emptyText);
        searchEt = listScreen.findViewById(R.id.searchEt);
        applySearchSkin();
        searchEt.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                query = s.toString().trim();
                refreshList();
            }
        });
        cloudChip = listScreen.findViewById(R.id.cloudChip);
        cloudChip.setOnClickListener(v -> showSettings());

        titleEt = editorScreen.findViewById(R.id.titleEt);
        bodyLeft = editorScreen.findViewById(R.id.bodyLeft);
        bodyRight = editorScreen.findViewById(R.id.bodyRight);
        editorMeta = editorScreen.findViewById(R.id.editorMeta);
        btnShare = editorScreen.findViewById(R.id.btnShare);
        btnShare.setOnClickListener(v -> {
            if (inEditor && current != null) {
                shareNote(current);
            }
        });
        btnDelete = editorScreen.findViewById(R.id.btnDelete);
        btnDelete.setOnClickListener(v -> {
            if (inEditor && current != null) {
                confirmDelete(current);
            }
        });
        applyHeaderIconSkin();
        titleKl = titleEt.getKeyListener();
        leftKl = bodyLeft.getKeyListener();
        rightKl = bodyRight.getKeyListener();
        leftMv = bodyLeft.getMovementMethod();
        rightMv = bodyRight.getMovementMethod();
        columns = editorScreen.findViewById(R.id.columns);
        editorBar = editorScreen.findViewById(R.id.editorBar);
        rightWrap = editorScreen.findViewById(R.id.rightWrap);

        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (binding || current == null) {
                    return;
                }
                current.title = titleEt.getText().toString();
                current.body = RichText.toStored(bodyLeft.getText());
                current.draft = RichText.toStored(bodyRight.getText());
                store.touch(current);
                savedLabel = getString(R.string.saving);
                updateMeta();
                if (!restoringState) {
                    // 停顿 700ms 记一次可撤销状态，避免逐字堆积
                    bodyLeft.removeCallbacks(captureUndo);
                    bodyLeft.postDelayed(captureUndo, 700);
                }
            }
        };
        titleEt.addTextChangedListener(watcher);
        bodyLeft.addTextChangedListener(watcher);
        bodyRight.addTextChangedListener(watcher);
        bodyLeft.setOnSelectionChangedListener((s, e) -> onEditorSelection(bodyLeft, s, e));
        bodyRight.setOnSelectionChangedListener((s, e) -> onEditorSelection(bodyRight, s, e));

        titleEt.setOnEditorActionListener((v, actionId, event) -> {
            bodyLeft.requestFocus();
            return true;
        });

        editorScreen.findViewById(R.id.btnBack).setOnClickListener(v -> closeEditor());
        applyFontSize();
    }

    private void setupDock() {
        btnNew.setOnClickListener(v -> {
            NoteStore.Note n = store.create();
            refreshList();
            openEditor(n, false, true);
        });
        btnNew.setOnLongClickListener(v -> {
            pasteFromClipboard();
            return true;
        });
        btnList.setOnClickListener(v -> closeEditor());
        btnColumns.setOnClickListener(v -> {
            if (inEditor) {
                if (reading) {
                    // 阅读中先回到可编辑的双列，再切换
                    setReading(false);
                }
                setDual(!dual);
            } else {
                NoteStore.Note n = store.create();
                refreshList();
                openEditor(n, true, true);
            }
        });
        btnCloud.setOnClickListener(v -> showSettings());
        btnMore.setOnClickListener(v -> showMoreMenu());
        btnRead.setOnClickListener(v -> toggleReading());
        btnDockUndo = findViewById(R.id.btnDockUndo);
        btnDockUndo.setOnClickListener(v -> undoLast());
        btnDockRedo = findViewById(R.id.btnDockRedo);
        btnDockRedo.setOnClickListener(v -> redoLast());
        // 胶囊里的图标已绑定，补一次着色（液态渐变 / 黑白单色）
        applyHeaderIconSkin();
    }

    private void setupBack() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (selecting) {
                    exitSelection();
                } else if (inEditor) {
                    if (reading) {
                        // 阅读中先退回可编辑状态，再返回才离开笔记
                        exitReading();
                    } else {
                        closeEditor();
                    }
                } else {
                    finish();
                }
            }
        });
    }

    /** 胶囊透明度：只调底板，图标与文字保持不透明。 */
    private void applyDockAlpha() {
        float keep = (100 - dockTransparency) / 100f;
        for (View v : new View[]{dock, formatBar, selectBar}) {
            if (v == null) {
                continue;
            }
            android.graphics.drawable.Drawable bg = v.getBackground();
            if (bg != null) {
                bg.mutate().setAlpha(Math.round(255 * keep));
            }
        }
    }

    private void startDockFloat() {
        ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(3400);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setRepeatMode(ValueAnimator.REVERSE);
        anim.setInterpolator(new AccelerateDecelerateInterpolator());
        anim.addUpdateListener(a -> dockHost.setTranslationY(-Ui.dp(this, 3) * (float) a.getAnimatedValue()));
        anim.start();
    }

    private void applySystemBarIcons() {
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(!night);
        controller.setAppearanceLightNavigationBars(!night);
    }

    // ---------- 列表 ----------

    private void refreshList() {
        List<NoteStore.Note> all = store.notes();
        List<NoteStore.Note> shown = new ArrayList<>();
        if (query.isEmpty()) {
            shown.addAll(all);
        } else {
            String q = query.toLowerCase(Locale.ROOT);
            for (NoteStore.Note n : all) {
                if (n.title.toLowerCase(Locale.ROOT).contains(q)
                        || RichText.toPlain(n.body).toLowerCase(Locale.ROOT).contains(q)
                        || RichText.toPlain(n.draft).toLowerCase(Locale.ROOT).contains(q)) {
                    shown.add(n);
                }
            }
        }
        adapter.submit(shown);
        boolean empty = shown.isEmpty();
        emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        noteList.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (emptyText != null) {
            emptyText.setText(query.isEmpty() ? getString(R.string.empty_tip) : "没有找到匹配的笔记");
        }
        updateCloudChip();
    }

    /** 最近一次 WebDAV 操作结果，显示在设置状态行里，方便排查。 */
    private String davResult = "";

    /** 列表 / 宫格切换：宫格为两列卡片。 */
    private void applyViewMode() {
        adapter.setGrid(gridMode);
        noteList.setLayoutManager(gridMode
                ? new GridLayoutManager(this, 2)
                : new LinearLayoutManager(this));
        viewModeBtn.setImageResource(gridMode
                ? R.drawable.ic_view_list : R.drawable.ic_view_grid);
    }

    private void updateCloudChip() {
        if (!dav.hasConfig()) {
            cloudChip.setText("云端未连接");
            return;
        }
        if (!dav.autoEnabled()) {
            cloudChip.setText("自动同步已关");
            return;
        }
        if (dav.lastSync() > 0) {
            cloudChip.setText("已同步 " + Ui.clock(dav.lastSync()));
        } else {
            cloudChip.setText("等待首次同步");
        }
    }

    @Override
    public void onOpen(NoteStore.Note note) {
        openEditor(note, false, false);
    }

    @Override
    public void onMenu(NoteStore.Note note, View anchor) {
        GlassMenu.show(anchor, new String[]{"打开", "双列打开", "分享", "多选", "删除"}, index -> {
            if (index == 0) {
                openEditor(note, false, false);
            } else if (index == 1) {
                openEditor(note, true, false);
            } else if (index == 2) {
                shareNote(note);
            } else if (index == 3) {
                enterSelection(note.id);
            } else {
                confirmDelete(note);
            }
        });
    }

    /** 长按菜单里的分享：把笔记正文（双列为合并后的文本）交给系统分享。 */
    private void shareNote(NoteStore.Note note) {
        // 分享给别人时不要「〔右栏对照〕」标记；保留各自原有的换行，两栏之间只留一个换行
        String body = RichText.toPlain(note.body == null ? "" : note.body);
        String draft = RichText.toPlain(note.draft == null ? "" : note.draft);
        String text;
        if (draft.trim().isEmpty()) {
            text = body;
        } else if (body.trim().isEmpty()) {
            text = draft;
        } else if (body.endsWith("\n")) {
            text = body + draft;
        } else {
            text = body + "\n" + draft;
        }
        if (text.trim().isEmpty()) {
            toast("空白笔记没有内容可分享");
            return;
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, note.displayTitle());
        send.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(send, "分享笔记"));
    }

    @Override
    public void onSelectionChanged(int count) {
        if (!selecting) {
            return;
        }
        selCount.setText("已选 " + count + " 项");
        selAll.setText(adapter.allSelected() ? "全不选" : "全选");
    }

    private void enterSelection(String initialId) {
        selecting = true;
        adapter.setSelecting(true, initialId);
        dock.setVisibility(View.GONE);
        selectBar.setVisibility(View.VISIBLE);
    }

    private void exitSelection() {
        selecting = false;
        if (adapter != null) {
            adapter.setSelecting(false, null);
        }
        dock.setVisibility(View.VISIBLE);
        selectBar.setVisibility(View.GONE);
    }

    private void confirmBatchDelete() {
        final List<String> ids = adapter.selectedIds();
        if (ids.isEmpty()) {
            toast("请先选择笔记");
            return;
        }
        showConfirm("删除笔记", "已选 " + ids.size() + " 篇笔记，将移入回收箱，可在 设置 → 回收箱 里恢复。", "删除", true, () -> {
            for (String id : ids) {
                store.delete(id);
            }
            store.saveNow();
            exitSelection();
            refreshList();
            toast("已删除 " + ids.size() + " 篇");
        });
    }

    private void confirmDelete(NoteStore.Note note) {
        showConfirm("删除笔记", "「" + note.displayTitle() + "」将移入回收箱，可在 设置 → 回收箱 里恢复。", "删除", true, () -> {
            boolean wasCurrent = current != null && current.id.equals(note.id);
            store.delete(note.id);
            clearMergeSnapshot(note.id);
            if (wasCurrent) {
                current = null;
                switchScreen(listScreen, false);
            }
            refreshList();
        });
    }

    /** 液态玻璃确认弹窗：圆角玻璃面板 + 取消/确认。 */
    private void showConfirm(String title, String message, String okText,
                             boolean destructive, Runnable onOk) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_confirm, null, false);
        Dialog dialog = new Dialog(this, R.style.DialogGlass);
        dialog.setContentView(view);

        ((TextView) view.findViewById(R.id.confirmTitle)).setText(title);
        ((TextView) view.findViewById(R.id.confirmMessage)).setText(message);
        TextView ok = view.findViewById(R.id.confirmOk);
        ok.setText(okText);
        if (destructive) {
            ok.setTextColor(Color.parseColor("#E05252"));
        }
        view.findViewById(R.id.confirmCancel).setOnClickListener(v -> dialog.dismiss());
        ok.setOnClickListener(v -> {
            dialog.dismiss();
            onOk.run();
        });

        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.width = Math.min(
                    (int) (getResources().getDisplayMetrics().widthPixels * 0.86f),
                    Ui.dp(this, 360));
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            window.setAttributes(lp);
        }
    }

    // ---------- 编辑器 ----------

    private void openEditor(NoteStore.Note note, boolean dualMode, boolean focus) {
        if (selecting) {
            exitSelection();
        }
        exitFormatMode();
        current = note;
        // 打开笔记时校验合并快照：正文已不是合并结果（改过）就丢弃，避免错误还原
        String[] snap = loadMergeSnapshot(note.id);
        if (snap != null && !note.body.equals(snap[2])) {
            clearMergeSnapshot(note.id);
        }
        // 保存的文件里带双列标记时自动还原为双列
        dual = dualMode || note.isDual();
        binding = true;
        titleEt.setText(note.title);
        bodyLeft.setText(RichText.fromStored(note.body));
        bodyRight.setText(RichText.fromStored(note.draft));
        binding = false;
        applyFontSize();
        savedLabel = getString(R.string.saved_at, Ui.clock(note.updatedAt));
        applyDualState();
        // 撤销/取消撤销栈按笔记重建，阅读模式复位为可编辑
        undos.clear();
        redos.clear();
        lastState = snapshotNow();
        setReading(false);
        switchScreen(editorScreen, true);
        if (focus) {
            bodyLeft.requestFocus();
            showKeyboard(bodyLeft);
        } else {
            hideKeyboard();
        }
    }

    private void closeEditor() {
        exitFormatMode();
        // 阅读中直接离开时，先恢复胶囊与正文布局，避免列表页缺失底部栏
        if (reading) {
            setReading(false);
        }
        if (current != null) {
            restoreReadingMerge();
            current.title = titleEt.getText().toString();
            current.body = RichText.toStored(bodyLeft.getText());
            current.draft = RichText.toStored(bodyRight.getText());
            store.touch(current);
            store.promote(current);
        }
        store.saveNow();
        hideKeyboard();
        current = null;
        titleEt.clearFocus();
        bodyLeft.clearFocus();
        bodyRight.clearFocus();
        refreshList();
        switchScreen(listScreen, false);
    }

    private void setDual(boolean enabled) {
        if (!enabled && dual) {
            // 退出双列时，右栏内容接到左栏最底部，合并成单列（保留各自格式）
            String rightStored = RichText.toStored(bodyRight.getText());
            if (!RichText.toPlain(rightStored).trim().isEmpty()) {
                String leftStored = RichText.toStored(bodyLeft.getText());
                CharSequence merged = RichText.merge(
                        RichText.fromStored(leftStored), RichText.fromStored(rightStored));
                if (current != null) {
                    // 持久化快照：退出应用/重开笔记后仍能还原（只要左栏没被改动）
                    saveMergeSnapshot(current.id, leftStored, rightStored, RichText.toStored(merged));
                }
                bodyLeft.setText(merged);
                bodyLeft.setSelection(bodyLeft.getText().length());
            }
            // 右栏内容已并入左栏（或本来就是空白），清空避免被当成「双列标记」
            bodyRight.setText("");
        } else if (enabled && !dual && current != null) {
            // 再次切回双列：左栏未被改动则还原右栏内容，记录跨重启有效
            String[] snap = loadMergeSnapshot(current.id);
            if (snap != null) {
                if (RichText.toStored(bodyLeft.getText()).equals(snap[2])) {
                    bodyLeft.setText(RichText.fromStored(snap[0]));
                    bodyRight.setText(RichText.fromStored(snap[1]));
                    bodyLeft.setSelection(bodyLeft.getText().length());
                    bodyRight.setSelection(bodyRight.getText().length());
                }
                clearMergeSnapshot(current.id);
            }
        }
        dual = enabled;
        applyDualState();
        if (reading) {
            // 阅读模式不弹键盘，切双列只改布局
        } else if (enabled) {
            bodyRight.requestFocus();
            showKeyboard(bodyRight);
        } else {
            // 右栏已隐藏，焦点交回左栏，避免合并后继续输入没有反应
            bodyLeft.requestFocus();
            bodyLeft.setSelection(bodyLeft.getText().length());
        }
    }

    private void applyDualState() {
        rightWrap.setVisibility(dual ? View.VISIBLE : View.GONE);
        bodyLeft.setRuled(dual);
        bodyRight.setRuled(dual);
        bodyLeft.setFillEmpty(ruleFill);
        bodyRight.setFillEmpty(ruleFill);
        updateMeta();
    }

    private void updateMeta() {
        // 编写时副标题不占位，只在阅读模式显示字数与保存时间
        if (!reading) {
            editorMeta.setVisibility(View.GONE);
            return;
        }
        editorMeta.setVisibility(View.VISIBLE);
        int chars = bodyLeft.getText().length() + (dual && !readingMerge ? bodyRight.getText().length() : 0);
        String mode = readingMerge ? "单列阅读" : (dual ? "双列对照" : "单列");
        String meta = mode + " · " + chars + " 字";
        editorMeta.setText(savedLabel.isEmpty() ? meta : meta + " · " + savedLabel);
    }

    // ---------- 阅读模式 / 撤销 ----------

    private void toggleReading() {
        if (!inEditor) {
            return;
        }
        setReading(!reading);
        if (!reading) {
            bodyLeft.requestFocus();
            showKeyboard(bodyLeft);
        }
    }

    /** 阅读模式：去掉输入法监听（只读但还能滚动），进入时收起键盘与底部胶囊。 */
    private void setReading(boolean on) {
        reading = on;
        if (on) {
            // 阅读时隐藏底部胶囊，正文铺满底部
            dockHost.setVisibility(View.GONE);
            // 阅读时整条标题栏隐藏，正文框上移到标题文字原来的最上沿
            editorBar.setVisibility(View.GONE);
        } else {
            dockHost.setVisibility(View.VISIBLE);
            editorBar.setVisibility(View.VISIBLE);
        }
        joinEditorCards(on);
        titleEt.setKeyListener(on ? null : titleKl);
        bodyLeft.setKeyListener(on ? null : leftKl);
        bodyRight.setKeyListener(on ? null : rightKl);
        titleEt.setCursorVisible(!on);
        bodyLeft.setCursorVisible(!on);
        bodyRight.setCursorVisible(!on);
        // 阅读时改成滚动模式：手势拖动带惯性，像浏览文档一样顺滑
        bodyLeft.setMovementMethod(on ? null : leftMv);
        bodyRight.setMovementMethod(on ? null : rightMv);
        bodyLeft.setScrollOnly(on);
        bodyRight.setScrollOnly(on);
        // 阅读态禁用长按选词，手势只负责滚动
        bodyLeft.setLongClickable(!on);
        bodyRight.setLongClickable(!on);
        if (on) {
            exitFormatMode();
            // 阅读时右栏内容接到左栏后面，合成单列阅读（退出阅读恢复双列）
            if (dual && !readingMerge) {
                readingLeftText = RichText.toStored(bodyLeft.getText());
                readingRightText = RichText.toStored(bodyRight.getText());
                readingMerge = true;
                binding = true;
                String rightPlain = RichText.toPlain(readingRightText);
                if (!rightPlain.trim().isEmpty()) {
                    String left = RichText.toPlain(readingLeftText);
                    String merged;
                    if (left.trim().isEmpty()) {
                        merged = rightPlain;
                    } else if (left.endsWith("\n")) {
                        merged = left + rightPlain;
                    } else {
                        merged = left + "\n" + rightPlain;
                    }
                    bodyLeft.setText(merged);
                }
                bodyRight.setText("");
                binding = false;
                rightWrap.setVisibility(View.GONE);
                bodyLeft.setRuled(false);
            }
            titleEt.clearFocus();
            bodyLeft.clearFocus();
            bodyRight.clearFocus();
            hideKeyboard();
        } else {
            restoreReadingMerge();
        }
        updateMeta();
    }

    /** 阅读中返回：回到可编辑状态，不离开笔记。 */
    private void exitReading() {
        if (!reading) {
            return;
        }
        setReading(false);
        bodyLeft.requestFocus();
        showKeyboard(bodyLeft);
    }

    /** 阅读态标题栏隐藏，正文框上移到标题文字原来的最上沿；编辑态恢复卡片间距。 */
    private void joinEditorCards(boolean readingLayout) {
        if (editorBar == null || columns == null) {
            return;
        }
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) columns.getLayoutParams();
        // 26dp = 标题栏上边距 6dp + 标题栏内边距 6dp + 标题内边距 2dp + 文字上沿余量
        lp.topMargin = Ui.dp(this, readingLayout ? 26 : 10);
        columns.setLayoutParams(lp);
    }

    /** 退出阅读模式：把单列内容拆回左右两栏。 */
    private void restoreReadingMerge() {
        if (!readingMerge) {
            return;
        }
        readingMerge = false;
        binding = true;
        bodyLeft.setText(RichText.fromStored(readingLeftText));
        bodyRight.setText(RichText.fromStored(readingRightText));
        binding = false;
        applyDualState();
    }

    /** 把当前编辑内容记一次快照，供撤销回退。 */
    private void captureState() {
        if (current == null) {
            return;
        }
        String[] now = snapshotNow();
        if (lastState != null && !java.util.Arrays.equals(lastState, now)) {
            undos.push(lastState);
            while (undos.size() > UNDO_LIMIT) {
                undos.removeLast();
            }
            // 产生新编辑后，之前的取消撤销不再有效
            redos.clear();
        }
        lastState = now;
    }

    /** 以编辑器当前实际内容生成快照（HTML 往返会被规范化，比较时统一用这个）。 */
    private String[] snapshotNow() {
        return new String[]{
                titleEt.getText().toString(),
                RichText.toStored(bodyLeft.getText()),
                RichText.toStored(bodyRight.getText())};
    }

    private void undoLast() {
        if (!inEditor || current == null) {
            return;
        }
        if (readingMerge) {
            // 阅读中的合并视图不参与撤销，先拆回两栏
            setReading(false);
        }
        bodyLeft.removeCallbacks(captureUndo);
        captureState();
        if (undos.isEmpty()) {
            toast("没有可撤销的操作");
            return;
        }
        String[] prev = undos.pop();
        if (lastState != null && !java.util.Arrays.equals(lastState, prev)) {
            redos.push(lastState);
        }
        applySnapshot(prev);
    }

    /** 取消撤销：把刚撤销掉的内容恢复回来。 */
    private void redoLast() {
        if (!inEditor || current == null) {
            return;
        }
        if (readingMerge) {
            setReading(false);
        }
        bodyLeft.removeCallbacks(captureUndo);
        captureState();
        if (redos.isEmpty()) {
            toast("没有可取消撤销的操作");
            return;
        }
        String[] next = redos.pop();
        if (lastState != null && !java.util.Arrays.equals(lastState, next)) {
            undos.push(lastState);
            while (undos.size() > UNDO_LIMIT) {
                undos.removeLast();
            }
        }
        applySnapshot(next);
    }

    private void applySnapshot(String[] s) {
        restoringState = true;
        binding = true;
        titleEt.setText(s[0]);
        bodyLeft.setText(RichText.fromStored(s[1]));
        bodyRight.setText(RichText.fromStored(s[2]));
        binding = false;
        restoringState = false;
        current.title = s[0];
        current.body = s[1];
        current.draft = s[2];
        store.touch(current);
        // 以还原后的实际内容为准，避免 HTML 往返差异被当成一次新编辑
        lastState = snapshotNow();
        updateMeta();
    }

    // ---------- 双列合并快照（持久化，跨重启有效） ----------

    private SharedPreferences mergePrefs() {
        return getSharedPreferences("merge_snap", Context.MODE_PRIVATE);
    }

    /** 退出双列时记录 [原左栏, 原右栏, 合并结果]，只要左栏没改动就能再还原。 */
    private void saveMergeSnapshot(String id, String left, String right, String merged) {
        if (id == null) {
            return;
        }
        try {
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("l", left);
            o.put("r", right);
            o.put("m", merged);
            mergePrefs().edit().putString(id, o.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    private String[] loadMergeSnapshot(String id) {
        if (id == null) {
            return null;
        }
        String raw = mergePrefs().getString(id, null);
        if (raw == null) {
            return null;
        }
        try {
            org.json.JSONObject o = new org.json.JSONObject(raw);
            return new String[]{o.getString("l"), o.getString("r"), o.getString("m")};
        } catch (Exception e) {
            clearMergeSnapshot(id);
            return null;
        }
    }

    private void clearMergeSnapshot(String id) {
        if (id != null) {
            mergePrefs().edit().remove(id).apply();
        }
    }

    private void showMoreMenu() {
        GlassMenu.show(btnMore, new String[]{"字号与云备份设置", "删除本篇"}, index -> {
            if (index == 1) {
                if (current != null) {
                    confirmDelete(current);
                }
            } else {
                showSettings();
            }
        });
    }

    private void applyFontSize() {
        float size = fontSize;
        bodyLeft.setTextSize(size);
        bodyRight.setTextSize(size);
        titleEt.setTextSize(size + 2);
    }

    // ---------- 选中文字的格式栏 ----------

    private void setupFormatBar() {
        formatBar = findViewById(R.id.formatBar);
        btnFmtSize = findViewById(R.id.btnFmtSize);
        btnBold = findViewById(R.id.btnBold);
        btnItalic = findViewById(R.id.btnItalic);
        btnUnderline = findViewById(R.id.btnUnderline);
        btnStrike = findViewById(R.id.btnStrike);
        btnIndent = findViewById(R.id.btnIndent);
        btnBullet = findViewById(R.id.btnBullet);
        btnBold.setOnClickListener(v -> withSelection(ed -> Formatter.toggleBold(ed, activeSelStart, activeSelEnd)));
        btnItalic.setOnClickListener(v -> withSelection(ed -> Formatter.toggleItalic(ed, activeSelStart, activeSelEnd)));
        btnUnderline.setOnClickListener(v -> withSelection(ed -> Formatter.toggleUnderline(ed, activeSelStart, activeSelEnd)));
        btnStrike.setOnClickListener(v -> withSelection(ed -> Formatter.toggleStrikethrough(ed, activeSelStart, activeSelEnd)));
        btnIndent.setOnClickListener(v -> insertAtSelection("\u3000\u3000"));
        btnBullet.setOnClickListener(v -> insertAtSelection("\u2022 "));
        formatSizePanel = findViewById(R.id.formatSizePanel);
        btnFmtDone = findViewById(R.id.btnFmtDone);
        sizeSeek = findViewById(R.id.sizeSeek);
        sizeLabel = findViewById(R.id.sizeLabel);
        btnFmtSize.setOnClickListener(v -> enterSizeMode());
        btnFmtDone.setOnClickListener(v -> exitSizeMode());
        sizeSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                int sp = 12 + progress;
                if (sizeLabel != null) {
                    sizeLabel.setText(sp + "sp");
                }
                if (fromUser) {
                    applySize(sp);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
            }
        });
    }

    /** 点字号：胶囊内就地切换为滑块，其余按钮收起。 */
    private void enterSizeMode() {
        if (!formatMode || activeEditor == null || activeSelStart == activeSelEnd) {
            return;
        }
        sizeMode = true;
        setFormatButtonsVisible(false);
        formatSizePanel.setVisibility(View.VISIBLE);
        int curPx = Formatter.currentFontSizePx(activeEditor.getText(), activeSelStart, activeSelEnd,
                getResources().getDisplayMetrics().density);
        int sp = curPx > 0 ? pxToSp(curPx) : fontSize;
        sp = Math.max(12, Math.min(30, sp));
        sizeSeek.setProgress(sp - 12);
        sizeLabel.setText(sp + "sp");
        keepEditorFocus();
    }

    private void exitSizeMode() {
        if (!sizeMode) {
            return;
        }
        sizeMode = false;
        if (formatSizePanel != null) {
            formatSizePanel.setVisibility(View.GONE);
        }
        setFormatButtonsVisible(true);
        updateFormatToggles();
        keepEditorFocus();
    }

    private void setFormatButtonsVisible(boolean visible) {
        int v = visible ? View.VISIBLE : View.GONE;
        ImageButton[] buttons = {btnFmtSize, btnBold, btnItalic, btnUnderline, btnStrike, btnIndent, btnBullet};
        for (ImageButton b : buttons) {
            if (b != null) {
                b.setVisibility(v);
            }
        }
    }

    /** 保持编辑框焦点，点格式按钮或拖滑块时不收起输入法。 */
    private void keepEditorFocus() {
        if (activeEditor != null && !activeEditor.hasFocus()) {
            activeEditor.requestFocus();
        }
    }

    private void onEditorSelection(RuledEditText editor, int s, int e) {
        if (!inEditor || reading || current == null) {
            if (formatMode) {
                exitFormatMode();
            }
            return;
        }
        if (s < 0) {
            s = 0;
        }
        if (e < 0) {
            e = 0;
        }
        bodyLeft.removeCallbacks(hideFormatRunnable);
        bodyRight.removeCallbacks(hideFormatRunnable);
        if (s == e) {
            // 选区收起：延迟退出，避免拖动手柄过程中来回闪烁
            bodyLeft.postDelayed(hideFormatRunnable, 140);
            return;
        }
        activeEditor = editor;
        activeSelStart = Math.min(s, e);
        activeSelEnd = Math.max(s, e);
        enterFormatMode();
    }

    private void hideFormatIfCollapsed() {
        if (activeEditor == null) {
            exitFormatMode();
            return;
        }
        int s = activeEditor.getSelectionStart();
        int e = activeEditor.getSelectionEnd();
        if (s < 0 || e < 0 || s == e || !activeEditor.hasFocus()) {
            exitFormatMode();
        }
    }

    private void enterFormatMode() {
        if (formatBar == null) {
            return;
        }
        formatMode = true;
        dock.setVisibility(View.GONE);
        formatBar.setVisibility(View.VISIBLE);
        updateFormatToggles();
    }

    private void exitFormatMode() {
        exitSizeMode();
        formatMode = false;
        activeEditor = null;
        activeSelStart = 0;
        activeSelEnd = 0;
        bodyLeft.removeCallbacks(hideFormatRunnable);
        bodyRight.removeCallbacks(hideFormatRunnable);
        if (formatBar != null) {
            formatBar.setVisibility(View.GONE);
        }
        if (dock != null) {
            dock.setVisibility(View.VISIBLE);
        }
    }

    private void updateFormatToggles() {
        if (activeEditor == null || activeSelStart == activeSelEnd) {
            return;
        }
        Editable ed = activeEditor.getText();
        setBtnActive(btnBold, Formatter.coversBold(ed, activeSelStart, activeSelEnd));
        setBtnActive(btnItalic, Formatter.coversItalic(ed, activeSelStart, activeSelEnd));
        setBtnActive(btnUnderline, Formatter.covers(ed, activeSelStart, activeSelEnd, UnderlineSpan.class));
        setBtnActive(btnStrike, Formatter.covers(ed, activeSelStart, activeSelEnd, StrikethroughSpan.class));
    }

    private void setBtnActive(ImageButton b, boolean active) {
        if (b == null) {
            return;
        }
        int color = getColor(active ? R.color.accent_2 : R.color.icon);
        b.setImageTintList(android.content.res.ColorStateList.valueOf(color));
    }

    private void withSelection(java.util.function.Consumer<Editable> action) {
        if (!formatMode || activeEditor == null || activeSelStart == activeSelEnd) {
            return;
        }
        exitSizeMode();
        Editable ed = activeEditor.getText();
        action.accept(ed);
        activeEditor.setSelection(activeSelStart, activeSelEnd);
        keepSelection(activeEditor, activeSelStart, activeSelEnd);
        updateFormatToggles();
        keepEditorFocus();
        // 内容 watcher 已负责持久化与撤销调度
    }

    /** 点完格式按钮后把选区拉回来，避免个别机型在按钮获得触摸时把选区收成光标、格式栏跟着消失。 */
    private void keepSelection(RuledEditText ed, int s, int e) {
        if (ed == null) {
            return;
        }
        ed.post(() -> {
            if (formatMode && activeEditor == ed) {
                ed.requestFocus();
                ed.setSelection(s, e);
                updateFormatToggles();
            }
        });
    }

    /** 在选区起点前插入真实字符（缩进用全角空格，符号用 • ），并保持选区落在原文字上。 */
    private void insertAtSelection(String text) {
        if (!formatMode || activeEditor == null || activeSelStart == activeSelEnd) {
            return;
        }
        exitSizeMode();
        Editable ed = activeEditor.getText();
        int len = text.length();
        ed.insert(activeSelStart, text);
        activeSelStart += len;
        activeSelEnd += len;
        activeEditor.setSelection(activeSelStart, activeSelEnd);
        keepSelection(activeEditor, activeSelStart, activeSelEnd);
        updateFormatToggles();
        keepEditorFocus();
    }

    private void applySize(int sp) {
        if (activeEditor == null || activeSelStart == activeSelEnd) {
            return;
        }
        Formatter.applyFontSizePx(activeEditor.getText(), activeSelStart, activeSelEnd, spToPx(sp));
        activeEditor.setSelection(activeSelStart, activeSelEnd);
        keepEditorFocus();
    }

    private int spToPx(int sp) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp,
                getResources().getDisplayMetrics());
    }

    private int pxToSp(int px) {
        return Math.round(px / getResources().getDisplayMetrics().scaledDensity);
    }

    // ---------- 切换动画 ----------

    private void switchScreen(View target, boolean toEditor) {
        View from = toEditor ? listScreen : editorScreen;
        if (!toEditor) {
            // 离开编辑页时收起格式栏，恢复底部胶囊
            exitFormatMode();
        }
        inEditor = toEditor;
        hideKeyboard();
        setDockMode(toEditor);
        applyHeaderIconSkin();
        layoutDock();
        if (from == target) {
            target.setVisibility(View.VISIBLE);
            target.setAlpha(1f);
            return;
        }
        target.animate().cancel();
        from.animate().cancel();
        target.setVisibility(View.VISIBLE);
        target.setAlpha(0f);
        target.setTranslationY(Ui.dp(this, toEditor ? 18 : -12));
        target.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(260)
                .setInterpolator(new DecelerateInterpolator())
                .start();
        from.animate()
                .alpha(0f)
                .translationY(Ui.dp(this, toEditor ? -12 : 18))
                .setDuration(160)
                .withEndAction(() -> {
                    from.setVisibility(View.GONE);
                    from.setAlpha(1f);
                    from.setTranslationY(0f);
                })
                .start();
    }

    private void setDockMode(boolean editor) {
        // 编辑页胶囊：撤销 / 双列 / 阅读 / 恢复；列表页：加号(居中) / 双列 / 设置
        dockHost.setVisibility(View.VISIBLE);
        // 编辑页胶囊与选中文字的格式栏保持同样大小
        int padH = Ui.dp(this, editor ? 4 : 8);
        int padV = Ui.dp(this, editor ? 3 : 6);
        dock.setPadding(padH, padV, padH, padV);
        if (editor) {
            btnDockUndo.setVisibility(View.VISIBLE);
            btnDockRedo.setVisibility(View.VISIBLE);
            btnNew.setVisibility(View.GONE);
            btnList.setVisibility(View.GONE);
            btnColumns.setVisibility(View.VISIBLE);
            btnRead.setVisibility(View.VISIBLE);
            btnCloud.setVisibility(View.GONE);
            btnMore.setVisibility(View.GONE);
            return;
        }
        btnDockUndo.setVisibility(View.GONE);
        btnDockRedo.setVisibility(View.GONE);
        btnNew.setVisibility(View.VISIBLE);
        btnList.setVisibility(View.GONE);
        btnColumns.setVisibility(View.VISIBLE);
        btnRead.setVisibility(View.GONE);
        btnCloud.setVisibility(View.VISIBLE);
        btnMore.setVisibility(View.GONE);
    }

    // ---------- 设置 ----------

    private void showSettings() {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_settings, null, false);
        Dialog dialog = new Dialog(this, R.style.DialogGlass);
        dialog.setContentView(view);
        applyDialogSkin(view, R.id.dlgDavUrl, R.id.dlgDavUser, R.id.dlgDavPass, R.id.dlgDavDir,
                R.id.dlgDavTest, R.id.dlgDavSync, R.id.dlgDavRestore, R.id.dlgTrash);
        dialog.show();

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.width = (int) (getResources().getDisplayMetrics().widthPixels * 0.9f);
            lp.height = (int) (getResources().getDisplayMetrics().heightPixels * 0.78f);
            // 内容较少时让弹窗贴合内容，避免底部留出大片空白
            view.post(() -> {
                Window w = dialog.getWindow();
                if (w == null) {
                    return;
                }
                int contentH = view.getHeight();
                if (view instanceof ViewGroup && ((ViewGroup) view).getChildCount() > 0) {
                    contentH = ((ViewGroup) view).getChildAt(0).getHeight()
                            + view.getPaddingTop() + view.getPaddingBottom();
                }
                WindowManager.LayoutParams params = w.getAttributes();
                params.height = Math.min(contentH,
                        (int) (getResources().getDisplayMetrics().heightPixels * 0.86f));
                w.setAttributes(params);
            });
            window.setAttributes(lp);
        }

        final EditText davUrl = view.findViewById(R.id.dlgDavUrl);
        final EditText davUser = view.findViewById(R.id.dlgDavUser);
        final EditText davPass = view.findViewById(R.id.dlgDavPass);
        final EditText davDir = view.findViewById(R.id.dlgDavDir);
        final TextView davStatus = view.findViewById(R.id.dlgDavStatus);
        davUrl.setText(dav.url());
        davUser.setText(dav.user());
        davPass.setText(dav.pass());
        davDir.setText(dav.remoteDir());
        updateDavStatus(davStatus);

        // 改动即存，避免用户点「测试连接」时还没落盘
        Runnable saveDav = () -> dav.saveConfig(
                davUrl.getText().toString(), davUser.getText().toString(),
                davPass.getText().toString(), davDir.getText().toString());

        TextView trashBtn = view.findViewById(R.id.dlgTrash);
        trashBtn.setText("回收箱（" + store.trash().size() + " 篇）");
        trashBtn.setOnClickListener(v -> {
            saveDav.run();
            dialog.dismiss();
            showTrashDialog();
        });

        view.findViewById(R.id.dlgDavTest).setOnClickListener(v -> {
            saveDav.run();
            hideKeyboard();
            toast("正在测试连接…");
            dav.test((ok, msg) -> {
                davResult = msg;
                toast(msg);
                updateCloudChip();
                updateDavStatus(davStatus);
            });
        });
        view.findViewById(R.id.dlgDavSync).setOnClickListener(v -> {
            saveDav.run();
            hideKeyboard();
            toast("正在同步…");
            dav.backupNow(store.snapshot(), store.trashSnapshot(), (ok, msg) -> {
                davResult = msg;
                toast(msg);
                updateCloudChip();
                updateDavStatus(davStatus);
            });
        });
        view.findViewById(R.id.dlgDavRestore).setOnClickListener(v -> {
            saveDav.run();
            dialog.dismiss();
            confirmRestore();
        });

        CheckBox auto = view.findViewById(R.id.dlgDavAuto);
        auto.setChecked(dav.autoEnabled());
        auto.setOnCheckedChangeListener((buttonView, checked) -> {
            dav.setAutoEnabled(checked);
            updateCloudChip();
            updateDavStatus(davStatus);
            if (checked && !dav.hasConfig()) {
                toast("请先填写 WebDAV 服务器地址");
            }
        });
        dialog.setOnDismissListener(d -> {
            saveDav.run();
            updateCloudChip();
        });

        SeekBar seek = view.findViewById(R.id.dlgFontSize);
        TextView fontLabel = view.findViewById(R.id.dlgFontLabel);
        seek.setProgress(Math.max(0, fontSize - 14));
        fontLabel.setText(fontSize + "sp");
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                fontSize = 14 + progress;
                fontLabel.setText(fontSize + "sp");
                applyFontSize();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                uiPrefs.edit().putInt(KEY_FONT, fontSize).apply();
            }
        });

        SeekBar dockSeek = view.findViewById(R.id.dlgDockAlpha);
        TextView dockLabel = view.findViewById(R.id.dlgDockAlphaLabel);
        dockSeek.setProgress(dockTransparency);
        dockLabel.setText(dockTransparency + "%");
        dockSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                dockTransparency = progress;
                dockLabel.setText(progress + "%");
                applyDockAlpha();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                uiPrefs.edit().putInt(KEY_DOCK_ALPHA, dockTransparency).apply();
            }
        });

        CheckBox ruleFillBox = view.findViewById(R.id.dlgRuleFill);
        ruleFillBox.setChecked(ruleFill);
        ruleFillBox.setOnCheckedChangeListener((buttonView, checked) -> {
            ruleFill = checked;
            uiPrefs.edit().putBoolean(KEY_RULE_FILL, checked).apply();
            bodyLeft.setFillEmpty(checked);
            bodyRight.setFillEmpty(checked);
        });

        RadioGroup group = view.findViewById(R.id.dlgTheme);
        int mode = uiPrefs.getInt(KEY_THEME, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        if (mode == AppCompatDelegate.MODE_NIGHT_NO) {
            group.check(R.id.themeLight);
        } else if (mode == AppCompatDelegate.MODE_NIGHT_YES) {
            group.check(R.id.themeDark);
        } else {
            group.check(R.id.themeSystem);
        }
        group.setOnCheckedChangeListener((g, checkedId) -> {
            int target;
            if (checkedId == R.id.themeLight) {
                target = AppCompatDelegate.MODE_NIGHT_NO;
            } else if (checkedId == R.id.themeDark) {
                target = AppCompatDelegate.MODE_NIGHT_YES;
            } else {
                target = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
            }
            uiPrefs.edit().putInt(KEY_THEME, target).apply();
            AppCompatDelegate.setDefaultNightMode(target);
        });

        RadioGroup skinGroup = view.findViewById(R.id.dlgSkin);
        skinGroup.check(skin == SKIN_SOLID ? R.id.skinSolid : R.id.skinLiquid);
        skinGroup.setOnCheckedChangeListener((g, checkedId) -> {
            int next = checkedId == R.id.skinSolid ? SKIN_SOLID : SKIN_LIQUID;
            if (next == skin) {
                return;
            }
            skin = next;
            uiPrefs.edit().putInt(KEY_SKIN, next).apply();
            // 皮肤只决定背景样式，黑/白仍跟随系统深浅色
            liquid.setSkin(next);
            applySearchSkin();
            applyHeaderIconSkin();
            applySystemBarIcons();
        });
    }

    /** 弹窗跟随背景皮肤：正常黑白用中性纯色面板与输入框，液态保持玻璃紫。 */
    private void applyDialogSkin(View root, int... ids) {
        boolean solid = skin == SKIN_SOLID;
        root.setBackgroundResource(solid ? R.drawable.bg_dialog_solid : R.drawable.bg_dialog);
        int boxBg = solid ? R.drawable.bg_search_solid : R.drawable.bg_btn_soft;
        for (int id : ids) {
            View v = root.findViewById(id);
            if (v != null) {
                v.setBackgroundResource(boxBg);
            }
        }
    }

    private void updateDavStatus(TextView status) {
        if (!dav.hasConfig()) {
            status.setText("未配置。填入服务器地址与账号后点「测试连接」。支坚果云、群晖、Nextcloud 等 WebDAV。");
            return;
        }
        String sync = dav.lastSync() > 0
                ? "上次同步 " + Ui.noteTime(dav.lastSync())
                : "尚未同步";
        String extra = davResult.isEmpty() ? "" : "\n最近：" + davResult;
        status.setText(dav.url() + "\n" + sync + " · 自动同步" + (dav.autoEnabled() ? "开启" : "关闭") + extra);
    }

    /** 回收箱弹窗：恢复 / 彻底删除 / 清空，内容同时同步到云盘 trash 目录。 */
    private void showTrashDialog() {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_trash, null, false);
        Dialog dialog = new Dialog(this, R.style.DialogGlass);
        dialog.setContentView(view);
        applyDialogSkin(view, R.id.trashClear, R.id.trashClose);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.width = (int) (getResources().getDisplayMetrics().widthPixels * 0.9f);
            lp.height = (int) (getResources().getDisplayMetrics().heightPixels * 0.7f);
            window.setAttributes(lp);
        }

        final LinearLayout rows = view.findViewById(R.id.trashRows);
        final TextView count = view.findViewById(R.id.trashCount);
        final TextView empty = view.findViewById(R.id.trashEmpty);
        final TextView clear = view.findViewById(R.id.trashClear);
        view.findViewById(R.id.trashClose).setOnClickListener(v -> dialog.dismiss());

        final Runnable[] render = new Runnable[1];
        render[0] = () -> {
            rows.removeAllViews();
            List<NoteStore.Note> items = new ArrayList<>(store.trash());
            empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
            clear.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
            count.setText(items.isEmpty()
                    ? "删除的笔记会先放在这里，并同步到云盘的 trash 目录"
                    : "共 " + items.size() + " 篇 · 删除的笔记会同步到云盘的 trash 目录");
            for (NoteStore.Note n : items) {
                rows.addView(buildTrashRow(n, render[0]));
            }
        };
        render[0].run();

        clear.setOnClickListener(v -> showConfirm("清空回收箱",
                "将彻底删除回收箱里的 " + store.trash().size() + " 篇笔记，无法恢复。",
                "清空", true, () -> {
                    store.emptyTrash();
                    store.saveNow();
                    render[0].run();
                    toast("回收箱已清空");
                }));
    }

    private View buildTrashRow(NoteStore.Note n, Runnable refresh) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackgroundResource(skin == SKIN_SOLID
                ? R.drawable.bg_search_solid : R.drawable.bg_btn_soft);
        int pad = Ui.dp(this, 12);
        row.setPadding(pad, pad, pad, Ui.dp(this, 9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 8);
        row.setLayoutParams(lp);

        TextView title = new TextView(this);
        title.setText(n.displayTitle());
        title.setTextSize(14);
        title.setTextColor(getColor(R.color.text_primary));
        title.setTypeface(null, Typeface.BOLD);
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(title);

        TextView meta = new TextView(this);
        meta.setText("删除于 " + Ui.noteTime(n.updatedAt));
        meta.setTextSize(11);
        meta.setTextColor(getColor(R.color.text_secondary));
        row.addView(meta);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(this, 8);
        actions.setLayoutParams(alp);

        TextView restore = trashAction("恢复", getColor(R.color.icon_accent));
        TextView purge = trashAction("彻底删除", Color.parseColor("#E05252"));
        actions.addView(restore);
        actions.addView(purge);
        row.addView(actions);

        restore.setOnClickListener(v -> {
            store.restoreFromTrash(n.id);
            store.saveNow();
            refreshList();
            refresh.run();
            toast("已恢复「" + n.displayTitle() + "」");
        });
        purge.setOnClickListener(v -> showConfirm("彻底删除",
                "「" + n.displayTitle() + "」将永久删除，无法恢复。", "删除", true, () -> {
                    store.purgeTrash(n.id);
                    store.saveNow();
                    refresh.run();
                }));
        return row;
    }

    private TextView trashAction(String text, int color) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(12.5f);
        tv.setTextColor(color);
        tv.setGravity(Gravity.CENTER);
        tv.setBackgroundResource(skin == SKIN_SOLID
                ? R.drawable.bg_search_solid : R.drawable.bg_btn_soft);
        tv.setPadding(Ui.dp(this, 14), Ui.dp(this, 7), Ui.dp(this, 14), Ui.dp(this, 7));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(Ui.dp(this, 8));
        tv.setLayoutParams(lp);
        return tv;
    }

    private void confirmRestore() {
        showConfirm("从云端恢复", "将用云端备份覆盖本机全部笔记，确定继续？", "恢复", false,
                () -> dav.restore((ok, msg, imported) -> {
                    if (!ok) {
                        toast(msg);
                        return;
                    }
                    int count = store.importTxt(imported);
                    if (count < 0) {
                        toast("备份格式无法识别");
                        return;
                    }
                    if (inEditor) {
                        current = null;
                        switchScreen(listScreen, false);
                    }
                    refreshList();
                    toast("已恢复 " + count + " 条笔记");
                }));
    }

    // ---------- 生命周期 ----------

    private void onStoreSaved() {
        savedLabel = getString(R.string.saved_at, Ui.clock(System.currentTimeMillis()));
        if (inEditor) {
            updateMeta();
        }
        if (dav.autoEnabled() && dav.hasConfig()) {
            dav.schedule(store.snapshot(), store.trashSnapshot(), 4000);
        }
        updateCloudChip();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (current != null) {
            current.title = titleEt.getText().toString();
            if (readingMerge) {
                // 阅读模式下界面显示的是合并单列，落盘时仍按原左右两栏保存
                current.body = readingLeftText;
                current.draft = readingRightText;
            } else {
                current.body = bodyLeft.getText().toString();
                current.draft = bodyRight.getText().toString();
            }
            store.touch(current);
        }
        store.saveNow();
        if (dav.autoEnabled() && dav.hasConfig()) {
            dav.schedule(store.snapshot(), store.trashSnapshot(), 0);
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applySystemBarIcons();
    }

    // ---------- 工具 ----------

    private void showKeyboard(View view) {
        view.postDelayed(() -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT);
            }
        }, 240);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(root.getWindowToken(), 0);
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
