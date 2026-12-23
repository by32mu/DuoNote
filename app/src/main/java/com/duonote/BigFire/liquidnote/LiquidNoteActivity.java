package com.duonote.BigFire.liquidnote;

import com.duonote.BigFire.R;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;import android.graphics.drawable.Drawable;import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.Layout;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.StrikethroughSpan;
import android.text.style.UnderlineSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.StaggeredGridLayoutManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import org.json.JSONArray;


public class LiquidNoteActivity extends BaseActivity implements NoteAdapter.Listener {

    /** 偏好文件名统一加 ln_ 前缀，避免与搞机助手自身的 ui / webdav 配置混用。 */
    private static final String UI_PREFS = "ln_ui";
    private static final String KEY_FONT = "font_size";
    private static final String KEY_THEME = "theme_mode";
    private static final String KEY_RULE_FILL = "rule_fill";
    private static final String KEY_GRID = "grid_mode";
    private static final String KEY_WRITING = "ln_writing_mode";
    /** 分类列表与当前选中分类：笔记 / 写作各存一份，互不共用。 */
    private static final String KEY_CATS = "ln_categories_";
    private static final String KEY_SEL_CAT = "ln_selected_category_";
    private static final String CAT_ALL = "__all__";
    /** 创作列表排序：true=最新在前（默认），false=最旧在前。 */
    private static final String KEY_SORT_DESC = "ln_write_sort_desc";
    /** 上次修正的发布时间，改日期时默认建议沿用。 */
    private static final String KEY_LAST_PUBLISH = "ln_last_publish_ms";
    /** 识别复制的文字：复制后回到列表页，胶囊上方提示一键存为笔记 / 创作。 */
    private static final String KEY_CLIP_WATCH = "ln_clip_watch";
    /** 存为创作后是否弹出修改发布日期的框。 */
    private static final String KEY_CLIP_DATE = "ln_clip_ask_date";
    private static final String KEY_SKIN = "skin";
    private static final String KEY_DOCK_ALPHA = "dock_alpha";
    /** 重建（切换深浅色 / 系统配置变化）后要恢复的笔记 id。 */
    private static final String STATE_OPEN_ID = "ln_state_open_id";
    /** 皮肤：0 液态渐变、1 正常黑白（黑/白跟随系统深浅色）。 */
    private static final int SKIN_LIQUID = 0;
    private static final int SKIN_SOLID = 1;

    private NoteStore store;
    private WebDavBackup dav;
    /** 回到前台（含冷启动）视为一次「打开」，触发一次自动同步。 */
    private boolean resumeSync = true;
    private SharedPreferences uiPrefs;

    private View root;
    private View dockHost;
    private ImageButton btnNew, btnList, btnColumns, btnCloud, btnMore, btnRead, btnWriteSearch;
    private View dock, selectBar;
    private View formatBar;
    private ImageButton btnFmtSize, btnBold, btnItalic, btnUnderline, btnStrike, btnIndent, btnBullet;
    private RuledEditText activeEditor;
    private int activeSelStart, activeSelEnd;
    private boolean formatMode;
    private View formatSizePanel;
    private ImageButton btnFmtDone;
    private SeekBar sizeSeek;
    private TextView sizeLabel;
    private boolean sizeMode;
    private final Runnable hideFormatRunnable = this::hideFormatIfCollapsed;
    private TextView selCount, selAll, selShare, selDelete, selCancel;
    private boolean selecting;
    /** 搜索结果的「上一个 / 下一个」：结果栏、计数、按钮与当前位置。 */
    private View searchResultBar;
    private TextView searchCount, btnSearchPrev, btnSearchNext;
    private int searchIndex;
    /** 编辑页内查找：右上角搜索图标、搜索面板、关键词计数与「上一个 / 下一个」。 */
    private ImageButton btnEditorSearch;
    private View editorSearchPanel, titleBlock;
    private EditText editorSearchEt;
    private TextView editorSearchCount, btnEditorSearchPrev, btnEditorSearchNext;
    private final List<EditorMatch> editorMatches = new ArrayList<>();
    private int editorMatchIndex;
    private SearchHighlightSpan editorCurrentSpan;
    private static final int EDITOR_HL_BG = 0x554E7CF6;
    private static final int EDITOR_HL_CURRENT = 0xAAFFB74D;

    private View listScreen, editorScreen;
    private RecyclerView noteList;
    private View emptyState;
    private TextView emptyText;
    private EditText searchEt, writeSearch;
    /** 上一次输入法底部高度，用于检测键盘弹出/收起。 */
    private int lastImeBottom;
    /** 列表搜索关键词，空串表示不过滤。 */
    private String query = "";
    /** 创作模式的搜索词，与笔记的搜索互不影响。 */
    private String writeQuery = "";
    private TextView cloudChip;
    private ImageButton viewModeBtn;
    private boolean gridMode;
    private NoteAdapter adapter;
    /** 写作头像：选择照片与表情。 */
    private ActivityResultLauncher<String> avatarPicker;
    private String pendingAvatarId;
    /** 正文内嵌图片：从相册选图或拍照，插入到发起时聚焦的输入框光标处。 */
    private ActivityResultLauncher<String> imagePicker;
    private ActivityResultLauncher<Uri> cameraTaker;
    private File pendingCameraFile;
    private RuledEditText lastBody;
    private RuledEditText pendingImageBody;
    private int pendingImageAt = -1;
    /** 点击正文图片后弹出的编辑胶囊（仅涂鸦）。 */
    private View imageBar;
    private TextView btnEditPhoto, btnDoodle;
    private RuledEditText imageTapBody;
    private String imageTapName;
    /** 相册选图（自定义贴纸）：系统相册选图的请求码与回传回调。 */
    private static final int REQ_COLLAGE_PICK = 4201;
    private PhotoEditorDialog.CollageResult pendingCollageResult;
    /** 写作模式：按参考图排版展示笔记列表，数据与交互仍沿用双列笔记。 */
    private boolean writingMode;
    private boolean writeSortDesc;
    /** 写作模式下滑动列表时临时收起底部胶囊。 */
    private boolean dockHiddenByScroll;
    /** 首页（笔记 / 创作）处于搜索状态时隐藏底部胶囊。 */
    private boolean dockHiddenBySearch;
    private View titleRow, listMetaRow, writeTopBar, writeTitle;

    /** 剪贴板识别：开关、提示条、当前候选文字与已处理过的文字（避免重复弹出）。 */
    private boolean clipWatch;
    private boolean clipDateAsk;
    private View clipBar;
    private TextView clipPreview;
    private android.content.ClipboardManager clipManager;
    private String clipText = "";
    private String offeredClip = "";
    private Runnable hideClipTask;
    private final android.content.ClipboardManager.OnPrimaryClipChangedListener clipListener =
            this::onClipboardChanged;

    private EditText titleEt;
    private RuledEditText bodyLeft, bodyRight;
    private TextView editorMeta;
    private ImageButton btnShare, btnAdd, btnBack;
    private ImageButton btnDockUndo, btnDockRedo;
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
    /** 撤销栈：每项为 [标题, 左栏, 右栏]。 */
    private final java.util.ArrayDeque<String[]> undos = new java.util.ArrayDeque<>();
    private final java.util.ArrayDeque<String[]> redos = new java.util.ArrayDeque<>();
    private String[] lastState;
    private boolean restoringState;
    private final Runnable captureUndo = this::captureState;
    private static final int UNDO_LIMIT = 40;
    private View columns, leftCard, rightWrap, bodyLeftBorder, bodyRightBorder;
    private NoteStore.Note current;
    private boolean dual;
    private boolean binding;
    private boolean inEditor;
    private int fontSize = 17;
    private boolean ruleFill;
    private int skin;
    /** 底部胶囊不透明度百分比，20–100。 */
    private int dockAlpha = 93;
    private LiquidBackgroundView liquid;
    private View editorBar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // 本地夜间模式必须在 super.onCreate 之前设置，主题资源才会按目标深浅色解析
        SharedPreferences prefs = getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE);
        getDelegate().setLocalNightMode(
                prefs.getInt(KEY_THEME, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM));
        super.onCreate(savedInstanceState);
        uiPrefs = prefs;
        fontSize = uiPrefs.getInt(KEY_FONT, 17);
        ruleFill = uiPrefs.getBoolean(KEY_RULE_FILL, false);
        gridMode = uiPrefs.getBoolean(KEY_GRID, false);
        writingMode = uiPrefs.getBoolean(KEY_WRITING, false);
        writeSortDesc = uiPrefs.getBoolean(KEY_SORT_DESC, true);
        // 剪贴板识别与保存后弹日期两个功能已去掉，始终关闭
        clipWatch = false;
        clipDateAsk = false;
        skin = uiPrefs.getInt(KEY_SKIN, SKIN_LIQUID);
        if (skin != SKIN_LIQUID) {
            skin = SKIN_SOLID;
        }
        dockAlpha = uiPrefs.getInt(KEY_DOCK_ALPHA, 93);
        // 只对笔记本页面生效，不改变搞机助手主体的夜间模式（模式已在 super.onCreate 前设置）

        // 系统栏与 insets 统一交给 BaseActivity
        setContentView(R.layout.ln_activity_main);
        avatarPicker = registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
            if (uri != null) {
                savePickedAvatar(uri);
            }
        });
        imagePicker = registerForActivityResult(new ActivityResultContracts.GetMultipleContents(), uris -> {
            if (uris != null && !uris.isEmpty()) {
                insertPickedImages(uris, null);
            } else {
                pendingImageBody = null;
                pendingImageAt = -1;
            }
        });
        cameraTaker = registerForActivityResult(new ActivityResultContracts.TakePicture(), ok -> {
            final File shot = pendingCameraFile;
            pendingCameraFile = null;
            if (ok && shot != null && shot.exists() && shot.length() > 0) {
                ArrayList<Uri> one = new ArrayList<>();
                one.add(Uri.fromFile(shot));
                insertPickedImages(one, shot);
            } else {
                if (shot != null) {
                    //noinspection ResultOfMethodCallIgnored
                    shot.delete();
                }
                pendingImageBody = null;
                pendingImageAt = -1;
            }
        });
        applyEdgeToEdgeInsets();

        liquid = findViewById(R.id.liquid);
        liquid.setSkin(skin);

        store = NoteStore.get(this);
        dav = new WebDavBackup(this);

        bindShell();
        setupInsets();
        setupScreens();
        setupDock();
        setupBack();

        store.setListener(this::onStoreSaved);
        dav.setSyncListener(this::updateCloudChip);
        refreshList();
        setDockMode(false);
        startDockFloat();
        applySystemBarIcons();
        restoreOpenNote(savedInstanceState);
        handleShareIntent(getIntent());
    }

    /** 切换深浅色或系统配置变化会重建本页，重建后回到原来那篇笔记，而不是退回列表首页。 */
    private void restoreOpenNote(Bundle savedInstanceState) {
        if (savedInstanceState == null) {
            return;
        }
        String openId = savedInstanceState.getString(STATE_OPEN_ID);
        if (openId == null) {
            return;
        }
        for (NoteStore.Note n : store.notes()) {
            if (openId.equals(n.id)) {
                openEditor(n, false, false);
                return;
            }
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (inEditor && current != null) {
            outState.putString(STATE_OPEN_ID, current.id);
        }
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
        NoteStore.Note note = store.create(0, "");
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
            return;
        }
        newDualNote(content, null);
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
        btnDockUndo = findViewById(R.id.btnDockUndo);
        btnDockRedo = findViewById(R.id.btnDockRedo);
        btnDockUndo.setOnClickListener(v -> undoLast());
        btnDockRedo.setOnClickListener(v -> redoLast());
        dock = findViewById(R.id.dock);
        selectBar = findViewById(R.id.selectBar);
        selCount = findViewById(R.id.selCount);
        selAll = findViewById(R.id.selAll);
        selShare = findViewById(R.id.selShare);
        selDelete = findViewById(R.id.selDelete);
        selCancel = findViewById(R.id.selCancel);
        selAll.setOnClickListener(v -> {
            if (adapter != null) {
                adapter.toggleSelectAll();
            }
        });
        selShare.setOnClickListener(v -> shareSelected());
        selDelete.setOnClickListener(v -> confirmBatchDelete());
        selCancel.setOnClickListener(v -> exitSelection());
        imageBar = findViewById(R.id.imageBar);
        btnEditPhoto = findViewById(R.id.btnEditPhoto);
        btnDoodle = findViewById(R.id.btnDoodle);
        btnEditPhoto.setOnClickListener(v -> {
            if (imageTapName != null) {
                openPhotoEditor(imageTapName);
            }
        });
        btnDoodle.setOnClickListener(v -> {
            if (imageTapName != null) {
                openDoodleEditor(imageTapName);
            }
        });
        setupFormatBar();
    }

    /** 右上角分享/添加图标：正常黑白皮肤下改成单色，液态保留彩色渐变。 */
    private void applyHeaderIconSkin() {
        if (btnShare == null) {
            return;
        }
        android.content.res.ColorStateList solidTint =
                android.content.res.ColorStateList.valueOf(getColor(R.color.header_icon_black));
        android.content.res.ColorStateList tint = skin == SKIN_SOLID ? solidTint : null;
        btnShare.setImageTintList(tint);
        if (btnAdd != null) {
            btnAdd.setImageTintList(tint);
        }
        if (btnEditorSearch != null) {
            btnEditorSearch.setImageTintList(tint);
        }
        if (editorSearchEt != null) {
            // 搜索框左侧搜索标识：液态保留紫粉渐变，黑白皮肤统一单色
            editorSearchEt.setCompoundDrawableTintList(skin == SKIN_SOLID ? solidTint : null);
        }
        if (btnBack != null) {
            btnBack.setImageTintList(tint);
        }
        if (btnDockUndo != null) {
            btnDockUndo.setImageTintList(tint);
        }
        if (btnDockRedo != null) {
            btnDockRedo.setImageTintList(tint);
        }
        // 阅读和撤销 / 恢复保持同一种配色：液态显示渐变，正常黑白统一单色
        if (btnRead != null) {
            btnRead.setImageTintList(tint);
        }
        // 首页胶囊里的双列入口始终黑色；只有编辑页里的双列才跟随撤销 / 恢复
        if (btnColumns != null) {
            btnColumns.setImageTintList(skin == SKIN_SOLID || !inEditor ? solidTint : null);
        }
        // 首页右上角列表 / 宫格切换：正常黑白用默认黑色，液态保持蓝色
        if (viewModeBtn != null) {
            viewModeBtn.setImageTintList(android.content.res.ColorStateList.valueOf(
                    getColor(skin == SKIN_SOLID ? R.color.header_icon_black : R.color.blue)));
        }
    }

    /** 搜索框：液态浅色跟着卡片用通透玻璃底，其余皮肤用清爽白底。 */
    private void applySearchSkin() {
        if (searchEt == null) {
            return;
        }
        boolean night = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        boolean glass = skin == SKIN_LIQUID && !night;
        searchEt.setBackgroundResource(glass
                ? R.drawable.ln_bg_liquid_search : R.drawable.ln_bg_search);
        if (writeSearch != null) {
            writeSearch.setBackgroundResource(glass
                    ? R.drawable.ln_bg_liquid_search : R.drawable.ln_bg_search);
        }
        if (editorSearchEt != null) {
            editorSearchEt.setBackgroundResource(glass
                    ? R.drawable.ln_bg_liquid_search : R.drawable.ln_bg_search);
        }
    }

    /** 搜索状态变化：首页笔记 / 创作或编辑页点搜索时隐藏底部胶囊，退出搜索恢复。 */
    private void updateDockForSearch() {
        if (dockHost == null) {
            return;
        }
        boolean searching = inEditor
                ? isEditorSearchOpen()
                : (writingMode ? isWriteSearchActive() : isHomeSearchActive());
        if (searching) {
            if (!dockHiddenBySearch) {
                dockHiddenBySearch = true;
                dockHost.animate().cancel();
                dockHost.setVisibility(View.GONE);
            }
        } else if (dockHiddenBySearch) {
            dockHiddenBySearch = false;
            if (!inEditor || !reading) {
                dockHiddenByScroll = false;
                dockHost.animate().cancel();
                dockHost.setVisibility(View.VISIBLE);
                dockHost.setAlpha(Math.max(0.2f, Math.min(1f, dockAlpha / 100f)));
            }
        }
    }

    /** 首页搜索是否处于搜索状态：输入框有焦点或已有关键词。 */
    private boolean isHomeSearchActive() {
        return searchEt != null && (searchEt.hasFocus() || !query.isEmpty());
    }

    /** 搜索状态中左侧图标换成叉号（可点击取消搜索），非搜索态恢复放大镜。 */
    private void updateSearchIcon() {
        if (searchEt == null) {
            return;
        }
        int res = isHomeSearchActive() ? R.drawable.ln_ic_close_search : R.drawable.ln_ic_search;
        searchEt.setCompoundDrawablesRelativeWithIntrinsicBounds(res, 0, 0, 0);
        searchEt.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(
                getColor(R.color.ln_text_hint)));
        updateDockForSearch();
    }

    /** 点搜索框左侧叉号：清空关键词、退出搜索并收起键盘。 */
    private void exitHomeSearch() {
        if (searchEt == null) {
            return;
        }
        searchEt.setText("");
        query = "";
        searchIndex = 0;
        searchEt.clearFocus();
        hideKeyboard();
        updateSearchIcon();
        refreshList();
    }

    /**
     * 液态背景铺满状态栏：外层 content 顶部不再留白，只让内容层避开状态栏高度。
     * 覆盖 BaseActivity 默认的「整页顶部留白」，左右/底部与输入法规则保持一致。
     */
    private void applyEdgeToEdgeInsets() {
        View outer = findViewById(android.R.id.content);
        if (outer == null) {
            return;
        }
        ViewCompat.setOnApplyWindowInsetsListener(outer, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            int imeBottom = ime.bottom;
            // 键盘收起时若搜索框仍持有焦点（如按返回只收了键盘），清掉焦点让光标停止闪烁
            if (lastImeBottom > 0 && imeBottom == 0 && !inEditor) {
                if (searchEt != null && searchEt.isFocused()) {
                    searchEt.clearFocus();
                }
                if (writeSearch != null && writeSearch.isFocused()) {
                    writeSearch.clearFocus();
                }
            }
            lastImeBottom = imeBottom;
            int bottom = Math.max(bars.bottom, imeBottom);
            v.setPadding(bars.left, 0, bars.right, bottom);
            View inner = findViewById(R.id.content);
            if (inner != null) {
                inner.setPadding(0, bars.top, 0, 0);
            }
            // 输入法弹起时确保文字编辑胶囊可见并随输入法一起上移
            if (imeBottom > 0 && inEditor) {
                showDockByScroll();
            }
            return insets;
        });
    }

    private void setupInsets() {
        final int baseBottom = Ui.dp(this, 14);
        final int baseSide = Ui.dp(this, 16);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) dockHost.getLayoutParams();
        lp.bottomMargin = baseBottom;
        lp.setMarginStart(baseSide);
        lp.setMarginEnd(baseSide);
        // 状态栏/导航栏/输入法让位由 BaseActivity 在 android.R.id.content 上统一加 padding。
        // 这里不要再监听 insets 重设布局参数：listener 里 setLayoutParams 会再次触发布局和
        // insets 分发，形成循环，胶囊会在键盘弹出/收起时上下抖。
    }

    /**
     * 底部胶囊定位：列表页为悬浮小胶囊；编辑页加宽成与编辑框同宽的工具条，
     * 贴在编辑框底部，视觉上融合进输入卡片。
     */
    private void layoutDock() {
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) dockHost.getLayoutParams();
        p.width = FrameLayout.LayoutParams.WRAP_CONTENT;
        p.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        p.setMarginStart(Ui.dp(this, inEditor ? 0 : 16));
        p.setMarginEnd(Ui.dp(this, inEditor ? 0 : 16));
        // 编辑页贴底（参考小米笔记工具条几乎贴着输入法），列表页屏幕底部居中
        p.bottomMargin = Ui.dp(this, inEditor ? 10 : 14);
        dockHost.setLayoutParams(p);

        if (columns != null) {
            // 正文卡离屏幕底部留一点空间，保证卡片下沿的边框完整可见
            columns.setPadding(0, 0, 0, Ui.dp(this, inEditor ? 8 : 96));
        }
    }

    private void setupScreens() {
        ViewGroup content = findViewById(R.id.content);
        LayoutInflater inflater = LayoutInflater.from(this);
        listScreen = inflater.inflate(R.layout.ln_layout_list, content, false);
        editorScreen = inflater.inflate(R.layout.ln_layout_editor, content, false);
        editorScreen.setVisibility(View.GONE);
        content.addView(listScreen);
        content.addView(editorScreen);

        noteList = listScreen.findViewById(R.id.noteList);
        noteList.setLayoutManager(new LinearLayoutManager(this));
        adapter = new NoteAdapter(this);
        noteList.setAdapter(adapter);
        noteList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView rv, int dx, int dy) {
                if (!writingMode || selecting || inEditor) {
                    return;
                }
                if (dy > 6) {
                    hideDockByScroll();
                } else if (dy < -6 || rv.computeVerticalScrollOffset() <= 0) {
                    showDockByScroll();
                }
            }
        });
        // 列表上左右滑动切换「笔记 / 创作」：横向拖动时拦截，避免触发卡片点击
        final float swipeSlop = ViewConfiguration.get(this).getScaledTouchSlop() * 2f;
        final float[] downX = new float[1];
        final float[] downY = new float[1];
        final boolean[] swiping = new boolean[1];
        noteList.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            @Override
            public boolean onInterceptTouchEvent(RecyclerView rv, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX[0] = e.getX();
                        downY[0] = e.getY();
                        swiping[0] = false;
                        break;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getX() - downX[0];
                        float dy = e.getY() - downY[0];
                        if (!swiping[0] && Math.abs(dx) > swipeSlop
                                && Math.abs(dx) > Math.abs(dy) * 1.5f && !selecting && !inEditor) {
                            swiping[0] = true;
                            return true;
                        }
                        break;
                    }
                    default:
                        break;
                }
                return false;
            }

            @Override
            public void onTouchEvent(RecyclerView rv, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_UP: {
                        float dx = e.getX() - downX[0];
                        if (swiping[0]) {
                            if (dx <= -Ui.dp(LiquidNoteActivity.this, 60) && !writingMode) {
                                setWritingMode(true);
                            } else if (dx >= Ui.dp(LiquidNoteActivity.this, 60) && writingMode) {
                                setWritingMode(false);
                            }
                        }
                        swiping[0] = false;
                        break;
                    }
                    case MotionEvent.ACTION_CANCEL:
                        swiping[0] = false;
                        break;
                    default:
                        break;
                }
            }
        });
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
        writeSearch = listScreen.findViewById(R.id.writeSearch);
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
                searchIndex = 0;
                updateSearchIcon();
                refreshList();
            }
        });
        // 搜索状态中左侧搜索标识变叉号，点叉号取消搜索
        searchEt.setOnFocusChangeListener((v, hasFocus) -> updateSearchIcon());
        searchEt.setOnTouchListener((v, event) -> {
            if (isHomeSearchActive()) {
                android.graphics.drawable.Drawable d = searchEt.getCompoundDrawablesRelative()[0];
                int left = searchEt.getPaddingLeft();
                int right = left + (d == null ? 0 : d.getBounds().width()) + 10;
                boolean onIcon = event.getX() <= right;
                if (onIcon) {
                    if (event.getAction() == android.view.MotionEvent.ACTION_UP) {
                        exitHomeSearch();
                        v.performClick();
                    }
                    return true;
                }
            }
            return false;
        });
        writeSearch.setText(writeQuery);
        writeSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                writeQuery = s.toString().trim();
                searchIndex = 0;
                updateWriteSearchIcon();
                refreshList();
            }
        });
        searchResultBar = listScreen.findViewById(R.id.searchResultBar);
        searchCount = listScreen.findViewById(R.id.searchCount);
        btnSearchPrev = listScreen.findViewById(R.id.btnSearchPrev);
        btnSearchNext = listScreen.findViewById(R.id.btnSearchNext);
        btnSearchPrev.setOnClickListener(v -> jumpSearchResult(-1));
        btnSearchNext.setOnClickListener(v -> jumpSearchResult(1));
        // 输入法回车键：跳到下一个搜索结果
        searchEt.setOnEditorActionListener((v, actionId, event) -> {
            if (query.isEmpty()) {
                return false;
            }
            jumpSearchResult(1);
            return true;
        });
        writeSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (writeQuery.isEmpty()) {
                return false;
            }
            jumpSearchResult(1);
            return true;
        });
        cloudChip = listScreen.findViewById(R.id.cloudChip);
        cloudChip.setOnClickListener(v -> showSettings());

        // 写作模式：标题旁的切换入口 + 参考图布局的顶栏
        // listMetaRow 已并入 titleRow（云端未连接 + 宫格/列表切换移到右上角）
        titleRow = listScreen.findViewById(R.id.titleRow);
        writeTopBar = listScreen.findViewById(R.id.writeTopBar);
        writeTitle = listScreen.findViewById(R.id.writeTitle);
        btnWriteSearch = listScreen.findViewById(R.id.btnWriteSearch);
        btnWriteSearch.setOnClickListener(v -> expandWriteSearch());
        writeSearch.setOnFocusChangeListener((v, hasFocus) -> {
            updateWriteSearchIcon();
            if (!hasFocus && writeSearch.getText().toString().trim().isEmpty()) {
                collapseWriteSearch();
            }
        });
        // 创作搜索状态中左侧放大镜变叉号，点叉号取消搜索
        writeSearch.setOnTouchListener((v, event) -> {
            if (isWriteSearchActive()) {
                android.graphics.drawable.Drawable d = writeSearch.getCompoundDrawablesRelative()[0];
                int right = writeSearch.getPaddingLeft()
                        + (d == null ? 0 : d.getBounds().width()) + 10;
                if (event.getX() <= right) {
                    if (event.getAction() == android.view.MotionEvent.ACTION_UP) {
                        exitWriteSearch();
                        v.performClick();
                    }
                    return true;
                }
            }
            return false;
        });
        listScreen.findViewById(R.id.btnWriting).setOnClickListener(v -> setWritingMode(!writingMode));
        listScreen.findViewById(R.id.btnWriteBack).setOnClickListener(v -> setWritingMode(false));
        applyWritingMode();

        titleEt = editorScreen.findViewById(R.id.titleEt);
        bodyLeft = editorScreen.findViewById(R.id.bodyLeft);
        bodyRight = editorScreen.findViewById(R.id.bodyRight);
        editorMeta = editorScreen.findViewById(R.id.editorMeta);
        editorBar = editorScreen.findViewById(R.id.editorBar);
        btnBack = editorScreen.findViewById(R.id.btnBack);
        btnShare = editorScreen.findViewById(R.id.btnShare);
        btnShare.setOnClickListener(v -> {
            if (inEditor && current != null) {
                shareNote(current);
            }
        });
        btnAdd = editorScreen.findViewById(R.id.btnAdd);
        btnAdd.setOnClickListener(v -> {
            if (inEditor && current != null) {
                GlassMenu.showCompact(btnAdd, new String[]{"拍照", "图片"},
                        new int[]{R.drawable.ln_ic_camera, R.drawable.ln_ic_gallery}, index -> {
                    if (index == 0) {
                        takePhotoForEditor();
                    } else if (index == 1) {
                        pickImageForEditor();
                    }
                });
            }
        });
        btnAdd.setOnLongClickListener(v -> {
            // 右上角留给「添加」；删除改为长按加号，列表长按卡片菜单里也能删
            if (inEditor && current != null) {
                confirmDelete(current);
                return true;
            }
            return false;
        });
        // 编辑页内查找：右上角搜索图标（加号左边）展开面板
        btnEditorSearch = editorScreen.findViewById(R.id.btnEditorSearch);
        editorSearchPanel = editorScreen.findViewById(R.id.editorSearchPanel);
        titleBlock = editorScreen.findViewById(R.id.titleBlock);
        editorSearchEt = editorScreen.findViewById(R.id.editorSearchEt);
        applySearchSkin();
        editorSearchCount = editorScreen.findViewById(R.id.editorSearchCount);
        btnEditorSearchPrev = editorScreen.findViewById(R.id.btnEditorSearchPrev);
        btnEditorSearchNext = editorScreen.findViewById(R.id.btnEditorSearchNext);
        btnEditorSearch.setOnClickListener(v -> {
            if (isEditorSearchOpen()) {
                closeEditorSearch();
            } else {
                openEditorSearch();
            }
        });
        btnEditorSearchPrev.setOnClickListener(v -> jumpEditorMatch(-1));
        btnEditorSearchNext.setOnClickListener(v -> jumpEditorMatch(1));
        editorSearchEt.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                editorMatchIndex = 0;
                applyEditorSearch();
            }
        });
        editorSearchEt.setOnEditorActionListener((v, actionId, event) -> {
            if (editorMatches.isEmpty()) {
                return false;
            }
            jumpEditorMatch(1);
            return true;
        });
        lastBody = bodyLeft;
        bodyLeft.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                lastBody = bodyLeft;
            } else {
                hideImageCapsule();
            }
        });
        bodyRight.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                lastBody = bodyRight;
            } else {
                hideImageCapsule();
            }
        });
        applyHeaderIconSkin();
        titleKl = titleEt.getKeyListener();
        leftKl = bodyLeft.getKeyListener();
        rightKl = bodyRight.getKeyListener();
        leftMv = bodyLeft.getMovementMethod();
        rightMv = bodyRight.getMovementMethod();
        // 编辑页上下滑动正文时收起/恢复底部胶囊（与列表页写作模式同一套动画）。
        // 阅读态胶囊本就隐藏、选中文字时另有格式栏，这两种情况不参与。
        android.view.View.OnScrollChangeListener editorScroll = (v, sx, sy, oldSx, oldSy) -> {
            if (!inEditor || reading || selecting) {
                return;
            }
            if (formatBar != null && formatBar.getVisibility() == View.VISIBLE) {
                return;
            }
            // 图片编辑胶囊显示期间不随正文滚动隐藏；输入法弹起导致的文本滚动也不会把它收走
            if (imageBar != null && imageBar.getVisibility() == View.VISIBLE) {
                return;
            }
            // 输入法弹起时文本胶囊要一直留在输入法上方，不能被正文滚动收起
            if (lastImeBottom > 0) {
                showDockByScroll();
                return;
            }
            int dy = sy - oldSy;
            if (dy > 6) {
                hideDockByScroll();
            } else if (dy < -6 || sy <= 0) {
                showDockByScroll();
            }
        };
        bodyLeft.setOnScrollChangeListener(editorScroll);
        bodyRight.setOnScrollChangeListener(editorScroll);
        columns = editorScreen.findViewById(R.id.columns);
        leftCard = editorScreen.findViewById(R.id.leftCard);
        rightWrap = editorScreen.findViewById(R.id.rightWrap);
        bodyLeftBorder = editorScreen.findViewById(R.id.bodyLeftBorder);
        bodyRightBorder = editorScreen.findViewById(R.id.bodyRightBorder);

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
                hideImageCapsule();
                current.title = titleEt.getText().toString();
                current.body = RichText.toStored(bodyLeft.getText());
                current.draft = RichText.toStored(bodyRight.getText());
                store.touch(current);
                savedLabel = getString(R.string.ln_saving);
                updateMeta();
                if (!restoringState) {
                    // 停顿 700ms 记一次可撤销状态，避免逐字堆积
                    bodyLeft.removeCallbacks(captureUndo);
                    bodyLeft.postDelayed(captureUndo, 700);
                }
                // 正在查找时，文字一改就重新标注命中
                if (isEditorSearchOpen()) {
                    editorMatchIndex = 0;
                    applyEditorSearch();
                }
            }
        };
        titleEt.addTextChangedListener(watcher);
        bodyLeft.addTextChangedListener(watcher);
        bodyRight.addTextChangedListener(watcher);
        bodyLeft.setOnSelectionChangedListener((s, e) -> onEditorSelection(bodyLeft, s, e));
        bodyRight.setOnSelectionChangedListener((s, e) -> onEditorSelection(bodyRight, s, e));
        RuledEditText.OnImageTapListener imageTap = (body, span) -> onEditorImageTap(body, span);
        bodyLeft.setOnImageTapListener(imageTap);
        bodyRight.setOnImageTapListener(imageTap);

        titleEt.setOnEditorActionListener((v, actionId, event) -> {
            bodyLeft.requestFocus();
            return true;
        });

        editorScreen.findViewById(R.id.btnBack).setOnClickListener(v -> {
            if (reading) {
                exitReading();
            } else {
                closeEditor();
            }
        });
        applyFontSize();
    }

    private void setupDock() {
        setupClipWatch();
        btnNew.setOnClickListener(v -> {
            NoteStore.Note n = store.create(currentKind(), categoryForNew());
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
                NoteStore.Note n = store.create(currentKind(), categoryForNew());
                refreshList();
                openEditor(n, true, true);
            }
        });
        btnCloud.setOnClickListener(v -> showSettings());
        btnMore.setOnClickListener(v -> showMoreMenu());
        btnRead.setOnClickListener(v -> toggleReading());
        applySkinSurfaces();
    }

    // ---------- 剪贴板识别 ----------

    private void setupClipWatch() {
        clipBar = findViewById(R.id.clipBar);
        clipPreview = findViewById(R.id.clipPreview);
        clipManager = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        findViewById(R.id.clipToNote).setOnClickListener(v -> saveClipAs(0));
        findViewById(R.id.clipToWrite).setOnClickListener(v -> saveClipAs(1));
        findViewById(R.id.clipClose).setOnClickListener(v -> {
            offeredClip = clipText;
            hideClipBar();
        });
    }

    /** 检查当前剪贴板；只有列表页才提示，编辑中先不打扰。 */
    private void checkClipboardNow() {
        if (!clipWatch || inEditor || selecting || clipManager == null) {
            return;
        }
        if (!clipManager.hasPrimaryClip()) {
            return;
        }
        android.content.ClipData clip;
        try {
            clip = clipManager.getPrimaryClip();
        } catch (Exception e) {
            // Android 10+ 无焦点时读不到剪贴板，等回到前台再提示
            return;
        }
        if (clip == null || clip.getItemCount() == 0) {
            return;
        }
        CharSequence cs = clip.getItemAt(0).coerceToText(this);
        String text = cs == null ? "" : cs.toString().trim();
        if (text.isEmpty() || text.equals(offeredClip)) {
            return;
        }
        clipText = text;
        String preview = text.length() > 80 ? text.substring(0, 80) + "…" : text;
        clipPreview.setText("已复制：" + preview.replace("\n", " "));
        clipBar.setVisibility(View.VISIBLE);
    }

    private void onClipboardChanged() {
        offeredClip = "";
        checkClipboardNow();
    }

    private void hideClipBar() {
        if (clipBar != null) {
            clipBar.setVisibility(View.GONE);
        }
    }

    /** 保存结果提示短暂停留；期间又复制了新内容则不强行收起。 */
    private void scheduleHideClipBar() {
        if (hideClipTask != null) {
            clipBar.removeCallbacks(hideClipTask);
        }
        final String saved = clipText;
        hideClipTask = () -> {
            if (saved.equals(clipText)) {
                hideClipBar();
            }
        };
        clipBar.postDelayed(hideClipTask, 1200);
    }

    private void setClipWatch(boolean enabled) {
        clipWatch = enabled;
        uiPrefs.edit().putBoolean(KEY_CLIP_WATCH, enabled).apply();
        offeredClip = "";
        if (clipManager != null) {
            clipManager.removePrimaryClipChangedListener(clipListener);
            if (enabled) {
                clipManager.addPrimaryClipChangedListener(clipListener);
            }
        }
        if (enabled) {
            checkClipboardNow();
        } else {
            hideClipBar();
        }
    }

    /** 把复制的文字直接存进对应模式（笔记 / 创作）的当前分类。 */
    private void saveClipAs(int kind) {
        String text = clipText == null ? "" : clipText.trim();
        if (text.isEmpty()) {
            hideClipBar();
            return;
        }
        String sel = selectedCategory(kind);
        NoteStore.Note n = store.create(kind, CAT_ALL.equals(sel) ? "" : sel);
        n.body = text;
        store.saveNow();
        offeredClip = text;
        refreshList();
        if (clipDateAsk) {
            // 保存后直接进入修改日期，笔记与创作都支持
            hideClipBar();
            showPublishTimePicker(n);
            return;
        }
        // 不弹 Toast：提示条短暂显示保存结果后收起
        clipPreview.setText("已保存到" + (kind == 1 ? "创作" : "笔记"));
        clipBar.setVisibility(View.VISIBLE);
        scheduleHideClipBar();
    }

    /** 正常黑白皮肤的表面：柔和的新建按钮底色，以及能看清轮廓的胶囊底。 */
    private void applySkinSurfaces() {
        if (btnNew == null) {
            return;
        }
        boolean solid = skin == SKIN_SOLID;
        btnNew.setBackgroundResource(solid
                ? R.drawable.ln_bg_accent_circle_soft : R.drawable.ln_bg_accent_circle);
        btnNew.setImageTintList(android.content.res.ColorStateList.valueOf(
                getColor(solid ? R.color.ln_fab_icon : android.R.color.white)));
        btnNew.setElevation(solid ? 0 : Ui.dp(this, 4));
        int dockBg = solid ? R.drawable.ln_bg_dock_solid : R.drawable.ln_bg_dock;
        // 写作头像圆底跟随“+”按钮配色
        if (adapter != null) {
            adapter.setSolidSkin(solid);
        }
        // 正常黑白下不要投影，避免胶囊像一块带阴影像素板；液态保留悬浮阴影
        // 浅色下不要投影，避免胶囊像一块带阴影像素板；深色保留悬浮阴影
        boolean night = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int elevation = night ? Ui.dp(this, 14) : 0;
        if (dock != null) {
            dock.setBackgroundResource(dockBg);
            dock.setElevation(elevation);
        }
        if (selectBar != null) {
            selectBar.setBackgroundResource(dockBg);
            selectBar.setElevation(elevation);
        }
        if (formatBar != null) {
            formatBar.setBackgroundResource(dockBg);
            formatBar.setElevation(elevation);
        }
        applyDockAlpha();
        applyLiquidGlass();
    }

    /**
     * 液态皮肤·浅色：卡片改用参考版的半透明玻璃（70% → 36% 白 + 55% 白描边），
     * 让液态背景透出来；深色和正常黑白皮肤保持原有样式。
     */
    private void applyLiquidGlass() {
        boolean night = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        boolean glass = skin == SKIN_LIQUID && !night;
        int cardFill = glass ? R.drawable.ln_bg_liquid_card_fill : R.drawable.ln_bg_card_fill;
        int cardStroke = glass ? R.drawable.ln_bg_liquid_card_stroke : R.drawable.ln_bg_card_stroke;
        if (leftCard != null) {
            leftCard.setBackgroundResource(cardFill);
        }
        if (rightWrap != null) {
            rightWrap.setBackgroundResource(cardFill);
        }
        if (bodyLeftBorder != null) {
            bodyLeftBorder.setBackgroundResource(cardStroke);
        }
        if (bodyRightBorder != null) {
            bodyRightBorder.setBackgroundResource(cardStroke);
        }
        if (editorBar != null) {
            editorBar.setBackgroundResource(glass
                    ? R.drawable.ln_bg_liquid_panel : R.drawable.ln_bg_glass_panel);
        }
        if (adapter != null) {
            adapter.setLiquidGlass(glass);
        }
    }

    /** 应用用户设定的胶囊透明度。 */
    private void applyDockAlpha() {
        if (dockHost == null) {
            return;
        }
        dockHost.setAlpha(Math.max(0.2f, Math.min(1f, dockAlpha / 100f)));
    }

    private void setupBack() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (selecting) {
                    exitSelection();
                } else if (inEditor && isEditorSearchOpen()) {
                    // 编辑页查找中：先收起查找面板，再按一次才离开笔记
                    closeEditorSearch();
                } else if (inEditor) {
                    if (reading) {
                        // 阅读中先退回可编辑状态，再返回才离开笔记
                        exitReading();
                    } else {
                        closeEditor();
                    }
                } else if (writingMode) {
                    // 写作模式先退回普通笔记列表
                    setWritingMode(false);
                } else {
                    finish();
                }
            }
        });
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

    /** 写作模式下滑：底部胶囊淡出并隐藏，避免挡住正文。 */
    private void hideDockByScroll() {
        if (dockHiddenByScroll || dockHiddenBySearch || dockHost == null) {
            return;
        }
        dockHiddenByScroll = true;
        dockHost.animate().cancel();
        dockHost.animate().alpha(0f).setDuration(150).withEndAction(() -> {
            if (dockHiddenByScroll && dockHost != null) {
                dockHost.setVisibility(View.GONE);
            }
        }).start();
    }

    /** 上滑或回到顶部：底部胶囊恢复显示。 */
    private void showDockByScroll() {
        if (dockHiddenBySearch) {
            return;
        }
        if (!dockHiddenByScroll || dockHost == null) {
            return;
        }
        dockHiddenByScroll = false;
        dockHost.animate().cancel();
        dockHost.setVisibility(View.VISIBLE);
        dockHost.setAlpha(0f);
        dockHost.animate().alpha(Math.max(0.2f, Math.min(1f, dockAlpha / 100f)))
                .setDuration(150).start();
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
        int kind = currentKind();
        String sel = selectedCategory(kind);
        String active = writingMode ? writeQuery : query;
        String q = active.toLowerCase(Locale.ROOT);
        for (NoteStore.Note n : all) {
            if (n.kind != kind) {
                continue;
            }
            String cat = noteCategory(n);
            if (!CAT_ALL.equals(sel) && !sel.equals(cat)) {
                continue;
            }
            if (!active.isEmpty()) {
                String title = n.title == null ? "" : n.title;
                boolean hit = title.toLowerCase(Locale.ROOT).contains(q)
                        || RichText.toPlain(n.body).toLowerCase(Locale.ROOT).contains(q)
                        || RichText.toPlain(n.draft).toLowerCase(Locale.ROOT).contains(q);
                if (!hit) {
                    continue;
                }
            }
            shown.add(n);
        }
        if (kind == 1) {
            // 创作按时间排序：有自定义发布时间用发布时间，否则用编辑时间
            shown.sort((a, b) -> writeSortDesc
                    ? Long.compare(publishTime(b), publishTime(a))
                    : Long.compare(publishTime(a), publishTime(b)));
        }
        adapter.setQuery(active);
        adapter.submit(shown);
        boolean empty = shown.isEmpty();
        // 列表始终保留，空状态只叠在上面：否则空列表时收不到触摸，左右滑动无法切换
        noteList.setVisibility(View.VISIBLE);
        emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        if (emptyText != null) {
            emptyText.setText(active.isEmpty() ? getString(R.string.ln_empty_tip) : "没有找到匹配的笔记");
        }
        updateSearchResultBar(shown.size(), active);
        adapter.setFocusPos(!active.isEmpty() && searchIndex < shown.size() ? searchIndex : -1);
        updateCloudChip();
    }

    /** 搜索结果栏：搜索词非空时显示 “第 x / n 篇” 与上一个 / 下一个。 */
    private void updateSearchResultBar(int count, String active) {
        if (searchResultBar == null) {
            return;
        }
        boolean searching = active != null && !active.isEmpty();
        searchResultBar.setVisibility(searching ? View.VISIBLE : View.GONE);
        if (!searching) {
            searchIndex = 0;
            return;
        }
        boolean has = count > 0;
        if (!has) {
            searchIndex = 0;
            searchCount.setText("没有匹配结果");
        } else {
            if (searchIndex >= count) {
                searchIndex = 0;
            }
            if (searchIndex < 0) {
                searchIndex = count - 1;
            }
            searchCount.setText("第 " + (searchIndex + 1) + " / " + count + " 篇");
        }
        btnSearchPrev.setAlpha(has ? 1f : 0.35f);
        btnSearchNext.setAlpha(has ? 1f : 0.35f);
    }

    /** 上一个 / 下一个：在过滤后的结果间循环跳转，并滚动到对应卡片。 */
    private void jumpSearchResult(int delta) {
        int n = adapter == null ? 0 : adapter.getItemCount();
        if (n <= 0) {
            return;
        }
        String active = writingMode ? writeQuery : query;
        if (active == null || active.isEmpty()) {
            return;
        }
        int next = (searchIndex + delta) % n;
        if (next < 0) {
            next += n;
        }
        searchIndex = next;
        searchCount.setText("第 " + (searchIndex + 1) + " / " + n + " 篇");
        adapter.setFocusPos(searchIndex);
        RecyclerView.LayoutManager lm = noteList.getLayoutManager();
        if (lm instanceof LinearLayoutManager) {
            ((LinearLayoutManager) lm).scrollToPositionWithOffset(searchIndex, 0);
        } else {
            noteList.scrollToPosition(searchIndex);
        }
    }

    // ---------- 分类 ----------

    private int currentKind() {
        return writingMode ? 1 : 0;
    }

    /** 创作卡片时间：优先自定义发布时间，否则用编辑时间。 */
    private static long publishTime(NoteStore.Note n) {
        return n.publishAt > 0 ? n.publishAt : n.updatedAt;
    }

    private static boolean sameDay(long a, long b) {
        Calendar ca = Calendar.getInstance();
        ca.setTimeInMillis(a);
        Calendar cb = Calendar.getInstance();
        cb.setTimeInMillis(b);
        return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR)
                && ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR);
    }

    private List<String> categories(int kind) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(uiPrefs.getString(KEY_CATS + kind, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                String s = arr.optString(i, "").trim();
                if (!s.isEmpty() && !out.contains(s)) {
                    out.add(s);
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private void saveCategories(int kind, List<String> list) {
        JSONArray arr = new JSONArray();
        for (String s : list) {
            arr.put(s);
        }
        uiPrefs.edit().putString(KEY_CATS + kind, arr.toString()).apply();
    }

    private String selectedCategory(int kind) {
        return uiPrefs.getString(KEY_SEL_CAT + kind, CAT_ALL);
    }

    private void setSelectedCategory(int kind, String cat) {
        uiPrefs.edit().putString(KEY_SEL_CAT + kind, cat).apply();
    }

    /** 新建内容时归入当前选中的分类；选「全部」则归未分类。 */
    private String categoryForNew() {
        String sel = selectedCategory(currentKind());
        return CAT_ALL.equals(sel) ? "" : sel;
    }

    private static String noteCategory(NoteStore.Note n) {
        return n.category == null ? "" : n.category;
    }

    private void renameCategory(int kind, String from, String to) {
        List<String> cats = categories(kind);
        int idx = cats.indexOf(from);
        if (idx >= 0) {
            cats.set(idx, to);
        } else if (!cats.contains(to)) {
            cats.add(to);
        }
        saveCategories(kind, cats);
        for (NoteStore.Note n : store.notes()) {
            if (n.kind == kind && noteCategory(n).equals(from)) {
                n.category = to;
            }
        }
        if (from.equals(selectedCategory(kind))) {
            setSelectedCategory(kind, to);
        }
        store.saveNow();
        refreshList();
    }

    private void deleteCategory(int kind, String name) {
        List<String> cats = categories(kind);
        cats.remove(name);
        saveCategories(kind, cats);
        for (NoteStore.Note n : store.notes()) {
            if (n.kind == kind && noteCategory(n).equals(name)) {
                n.category = "";
            }
        }
        if (name.equals(selectedCategory(kind))) {
            setSelectedCategory(kind, CAT_ALL);
        }
        store.saveNow();
        refreshList();
    }

    /** 长按菜单：给单篇设置分类。 */
    private void showSetCategoryForNote(final NoteStore.Note note) {
        Dialog dialog = new Dialog(this, R.style.LnDialogGlass);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundResource(R.drawable.ln_bg_dialog);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 18);
        box.setPadding(pad, pad, pad, pad);
        scroll.addView(box);

        box.addView(dialogTitle("设置分类"));
        String cur = noteCategory(note);
        TextView none = categoryRow("未分类", cur.isEmpty());
        none.setOnClickListener(v -> {
            note.category = "";
            store.touch(note);
            store.saveNow();
            refreshList();
            dialog.dismiss();
        });
        box.addView(none);
        for (String c : categories(note.kind)) {
            TextView row = categoryRow(c, c.equals(cur));
            row.setOnClickListener(v -> {
                note.category = c;
                store.touch(note);
                store.saveNow();
                refreshList();
                dialog.dismiss();
            });
            box.addView(row);
        }
        TextView add = trashAction("新建分类", getColor(R.color.blue));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(this, 12);
        add.setLayoutParams(alp);
        add.setOnClickListener(v -> {
            dialog.dismiss();
            showCategoryNameDialog(note.kind, "新建分类", "", name -> {
                note.category = name;
                store.touch(note);
                store.saveNow();
                refreshList();
            });
        });
        box.addView(add);

        dialog.setContentView(scroll);
        showGlassDialog(dialog, 0.62f);
    }

    /** 设置页入口：选择当前模式的分类（列表只显示选中分类）。 */
    private void showCategoryPicker(final int kind) {
        Dialog dialog = new Dialog(this, R.style.LnDialogGlass);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundResource(R.drawable.ln_bg_dialog);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 18);
        box.setPadding(pad, pad, pad, pad);
        scroll.addView(box);

        box.addView(dialogTitle("选择分类（" + kindName(kind) + "）"));
        String sel = selectedCategory(kind);
        TextView all = categoryRow("全部", CAT_ALL.equals(sel));
        all.setOnClickListener(v -> {
            setSelectedCategory(kind, CAT_ALL);
            refreshList();
            dialog.dismiss();
        });
        box.addView(all);
        TextView none = categoryRow("未分类", "".equals(sel));
        none.setOnClickListener(v -> {
            setSelectedCategory(kind, "");
            refreshList();
            dialog.dismiss();
        });
        box.addView(none);
        for (String c : categories(kind)) {
            TextView row = categoryRow(c, c.equals(sel));
            row.setOnClickListener(v -> {
                setSelectedCategory(kind, c);
                refreshList();
                dialog.dismiss();
            });
            box.addView(row);
        }

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(this, 14);
        actions.setLayoutParams(alp);
        TextView add = trashAction("新建分类", getColor(R.color.blue));
        TextView manage = trashAction("管理分类", getColor(R.color.text_primary));
        actions.addView(add);
        actions.addView(manage);
        box.addView(actions);

        add.setOnClickListener(v -> {
            dialog.dismiss();
            showCategoryNameDialog(kind, "新建分类", "", name -> {
                setSelectedCategory(kind, name);
                refreshList();
            });
        });
        manage.setOnClickListener(v -> {
            dialog.dismiss();
            showCategoryManager(kind);
        });

        dialog.setContentView(scroll);
        showGlassDialog(dialog, 0.62f);
    }

    private void showCategoryManager(final int kind) {
        Dialog dialog = new Dialog(this, R.style.LnDialogGlass);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundResource(R.drawable.ln_bg_dialog);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 18);
        box.setPadding(pad, pad, pad, pad);
        scroll.addView(box);

        box.addView(dialogTitle("管理分类（" + kindName(kind) + "）"));
        final Runnable[] render = new Runnable[1];
        render[0] = () -> {
            while (box.getChildCount() > 1) {
                box.removeViewAt(1);
            }
            List<String> cats = categories(kind);
            if (cats.isEmpty()) {
                TextView empty = categoryRow("还没有分类", false);
                empty.setEnabled(false);
                box.addView(empty);
            }
            for (final String c : cats) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackgroundResource(skin == SKIN_SOLID
                        ? R.drawable.ln_bg_search_solid : R.drawable.ln_bg_btn_soft);
                int rp = Ui.dp(this, 12);
                row.setPadding(rp, Ui.dp(this, 8), rp, Ui.dp(this, 8));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = Ui.dp(this, 8);
                row.setLayoutParams(lp);

                TextView name = new TextView(this);
                name.setText(c);
                name.setTextSize(14);
                name.setTextColor(getColor(R.color.text_primary));
                row.addView(name, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView rename = trashAction("重命名", getColor(R.color.blue));
                TextView del = trashAction("删除", Color.parseColor("#E05252"));
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tlp.setMarginStart(Ui.dp(this, 8));
                rename.setLayoutParams(tlp);
                del.setLayoutParams(tlp);
                row.addView(rename);
                row.addView(del);
                box.addView(row);

                rename.setOnClickListener(v -> showCategoryNameDialog(kind, "重命名分类", c, to -> {
                    renameCategory(kind, c, to);
                    render[0].run();
                }));
                del.setOnClickListener(v -> showConfirm("删除分类",
                        "删除「" + c + "」后，该分类下的内容会回到未分类。", "删除", true, () -> {
                            deleteCategory(kind, c);
                            render[0].run();
                        }));
            }
            TextView add = trashAction("新建分类", getColor(R.color.blue));
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            alp.topMargin = Ui.dp(this, 12);
            add.setLayoutParams(alp);
            add.setOnClickListener(v -> showCategoryNameDialog(kind, "新建分类", "", name -> {
                refreshList();
                render[0].run();
            }));
            box.addView(add);
        };
        render[0].run();

        dialog.setContentView(scroll);
        showGlassDialog(dialog, 0.62f);
    }

    /** 新建 / 重命名分类的输入框。保存成功后回调分类名。 */
    private void showCategoryNameDialog(final int kind, String title, String initial,
                                        final Consumer<String> onDone) {
        Dialog dialog = new Dialog(this, R.style.LnDialogGlass);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.ln_bg_dialog);
        int pad = Ui.dp(this, 18);
        box.setPadding(pad, pad, pad, pad);

        box.addView(dialogTitle(title));
        final EditText input = new EditText(this);
        input.setText(initial);
        input.setSingleLine(true);
        input.setTextSize(14);
        input.setTextColor(getColor(R.color.text_primary));
        input.setHintTextColor(getColor(R.color.ln_text_hint));
        input.setHint("分类名称");
        input.setBackgroundResource(R.drawable.ln_bg_btn_soft);
        input.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = Ui.dp(this, 12);
        box.addView(input, ilp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(this, 14);
        actions.setLayoutParams(alp);
        TextView cancel = trashAction("取消", getColor(R.color.text_secondary));
        TextView save = trashAction("保存", getColor(R.color.blue));
        actions.addView(cancel);
        actions.addView(save);
        box.addView(actions);

        cancel.setOnClickListener(v -> dialog.dismiss());
        save.setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) {
                return;
            }
            if (!initial.equals(name) && categories(kind).contains(name)) {
                return;
            }
            saveCategories(kind, addCategory(kind, initial, name));
            dialog.dismiss();
            onDone.accept(name);
        });

        dialog.setContentView(box);
        showGlassDialog(dialog, 0.0f);
        input.requestFocus();
        input.postDelayed(() -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
            }
        }, 150);
    }

    /** 新建或重命名后返回最新分类列表。 */
    private List<String> addCategory(int kind, String from, String to) {
        List<String> cats = categories(kind);
        int idx = cats.indexOf(from);
        if (idx >= 0) {
            cats.set(idx, to);
        } else if (!cats.contains(to)) {
            cats.add(to);
        }
        return cats;
    }

    private String kindName(int kind) {
        return kind == 1 ? "写作" : "笔记";
    }

    private TextView dialogTitle(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(18);
        tv.setTextColor(getColor(R.color.text_primary));
        tv.setTypeface(null, Typeface.BOLD);
        return tv;
    }

    private TextView categoryRow(String text, boolean selected) {
        TextView tv = new TextView(this);
        tv.setText(selected ? text + "   ✓" : text);
        tv.setTextSize(14);
        tv.setTextColor(getColor(R.color.text_primary));
        tv.setBackgroundResource(skin == SKIN_SOLID
                ? R.drawable.ln_bg_search_solid : R.drawable.ln_bg_btn_soft);
        tv.setPadding(Ui.dp(this, 14), Ui.dp(this, 11), Ui.dp(this, 14), Ui.dp(this, 11));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 8);
        tv.setLayoutParams(lp);
        return tv;
    }

    /** 统一分类弹窗尺寸；heightRatio<=0 时按内容高度。 */
    private void showGlassDialog(Dialog dialog, float heightRatio) {
        dialog.show();
        Window window = dialog.getWindow();
        if (window == null) {
            return;
        }
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        WindowManager.LayoutParams lp = window.getAttributes();
        lp.width = Math.min((int) (getResources().getDisplayMetrics().widthPixels * 0.86f),
                Ui.dp(this, 360));
        lp.height = heightRatio > 0
                ? (int) (getResources().getDisplayMetrics().heightPixels * heightRatio)
                : WindowManager.LayoutParams.WRAP_CONTENT;
        window.setAttributes(lp);
    }

    /** 最近一次 WebDAV 操作结果，显示在设置状态行里，方便排查。 */
    private String davResult = "";

    /** 列表 / 宫格切换：宫格为两列瀑布流（卡片按各自高度自适应，短卡片自动补位）；写作模式下固定单列纵向排版。 */
    private void applyViewMode() {
        adapter.setGrid(gridMode && !writingMode);
        if (writingMode || !gridMode) {
            noteList.setLayoutManager(new LinearLayoutManager(this));
        } else {
            StaggeredGridLayoutManager sgm =
                    new StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.VERTICAL);
            sgm.setGapStrategy(StaggeredGridLayoutManager.GAP_HANDLING_NONE);
            noteList.setLayoutManager(sgm);
        }
        viewModeBtn.setImageResource(gridMode
                ? R.drawable.ln_ic_view_list : R.drawable.ln_ic_view_grid);
    }

    /** 切换写作模式：隐藏普通列表头部，换成参考图顶栏与纵向书写卡片。 */
    private void setWritingMode(boolean on) {
        if (writingMode == on) {
            return;
        }
        writingMode = on;
        uiPrefs.edit().putBoolean(KEY_WRITING, on).apply();
        searchIndex = 0;
        if (on) {
            hideKeyboard();
        }
        applyWritingMode();
        // 笔记和创作各用各的搜索词，切换后按当前模式的搜索词刷新
        refreshList();
    }

    private void applyWritingMode() {
        if (titleRow != null) {
            titleRow.setVisibility(writingMode ? View.GONE : View.VISIBLE);
        }
        if (listMetaRow != null) {
            listMetaRow.setVisibility(writingMode ? View.GONE : View.VISIBLE);
        }
        if (writeTopBar != null) {
            writeTopBar.setVisibility(writingMode ? View.VISIBLE : View.GONE);
        }
        if (searchEt != null) {
            searchEt.setVisibility(writingMode ? View.GONE : View.VISIBLE);
        }
        if (adapter != null) {
            adapter.setWriting(writingMode);
        }
        applyWriteSearchState();
        applyViewMode();
        if (!writingMode) {
            showDockByScroll();
        }
    }

    /** 创作搜索默认只显示放大镜标识，点开后才展开输入框。 */
    private void expandWriteSearch() {
        if (writeTitle != null) {
            writeTitle.setVisibility(View.GONE);
        }
        btnWriteSearch.setVisibility(View.GONE);
        writeSearch.setVisibility(View.VISIBLE);
        writeSearch.requestFocus();
        updateWriteSearchIcon();
        writeSearch.post(() -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(writeSearch, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private void collapseWriteSearch() {
        writeSearch.setVisibility(View.GONE);
        btnWriteSearch.setVisibility(View.VISIBLE);
        if (writeTitle != null) {
            writeTitle.setVisibility(View.VISIBLE);
        }
    }

    /** 按当前模式与搜索词决定创作顶栏显示标识还是输入框。 */
    private void applyWriteSearchState() {
        if (writeSearch == null || btnWriteSearch == null) {
            return;
        }
        boolean expanded = writingMode && !writeQuery.isEmpty();
        if (writeTitle != null) {
            writeTitle.setVisibility(expanded ? View.GONE : View.VISIBLE);
        }
        btnWriteSearch.setVisibility(expanded ? View.GONE : View.VISIBLE);
        writeSearch.setVisibility(expanded ? View.VISIBLE : View.GONE);
        updateWriteSearchIcon();
    }

    /** 创作搜索是否处于搜索状态：输入框有焦点或已有关键词。 */
    private boolean isWriteSearchActive() {
        return writeSearch != null && (writeSearch.hasFocus() || !writeQuery.isEmpty());
    }

    /** 创作搜索状态中左侧图标换成叉号，非搜索态恢复放大镜。 */
    private void updateWriteSearchIcon() {
        if (writeSearch == null) {
            return;
        }
        int res = isWriteSearchActive() ? R.drawable.ln_ic_close_search : R.drawable.ln_ic_search;
        writeSearch.setCompoundDrawablesRelativeWithIntrinsicBounds(res, 0, 0, 0);
        writeSearch.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(
                getColor(R.color.ln_text_hint)));
        updateDockForSearch();
    }

    /** 点创作搜索框左侧叉号：清空关键词、退出搜索、收起输入框并收起键盘。 */
    private void exitWriteSearch() {
        if (writeSearch == null) {
            return;
        }
        writeSearch.setText("");
        writeQuery = "";
        searchIndex = 0;
        writeSearch.clearFocus();
        hideKeyboard();
        collapseWriteSearch();
        updateWriteSearchIcon();
        refreshList();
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
        if (!dav.lastError().isEmpty()) {
            cloudChip.setText("同步失败，点设置查看");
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
        String copyLabel = note.kind == 1 ? "复制到笔记" : "复制到写作";
        String[] items = {"打开", "双列打开", "分享", "设置分类", copyLabel,
                "修改发布时间", "多选", "删除"};
        GlassMenu.show(anchor, items, index -> {
            if (index == 0) {
                openEditor(note, false, false);
            } else if (index == 1) {
                openEditor(note, true, false);
            } else if (index == 2) {
                shareNote(note);
            } else if (index == 3) {
                showSetCategoryForNote(note);
            } else if (index == 4) {
                copyToOtherKind(note);
            } else if (index == 5) {
                showPublishTimePicker(note);
            } else if (index == 6) {
                enterSelection(note.id);
            } else {
                confirmDelete(note);
            }
        });
    }

    /** 笔记与创作通用：自定义发布时间；改过一次后先问是否沿用上次的日期，再进年月日选择。 */
    private void showPublishTimePicker(final NoteStore.Note note) {
        final long own = note.publishAt > 0 ? note.publishAt : note.updatedAt;
        final long last = uiPrefs.getLong(KEY_LAST_PUBLISH, 0L);
        if (last <= 0 || sameDay(last, own)) {
            showDateWheels(note, own);
            return;
        }
        Dialog dialog = new Dialog(this, R.style.LnDialogGlass);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.ln_bg_dialog);
        int pad = Ui.dp(this, 18);
        box.setPadding(pad, pad, pad, pad);
        box.addView(dialogTitle("修改发布时间"));

        TextView hint = new TextView(this);
        hint.setText("使用上次修正的日期 " + Ui.dateOnly(last) + " ？");
        hint.setTextSize(13.5f);
        hint.setTextColor(getColor(R.color.text_primary));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = Ui.dp(this, 10);
        box.addView(hint, hlp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(this, 16);
        box.addView(actions, alp);

        TextView cancel = avatarAction("不用");
        cancel.setOnClickListener(v -> {
            dialog.dismiss();
            showDateWheels(note, own);
        });
        actions.addView(cancel, new LinearLayout.LayoutParams(Ui.dp(this, 84), Ui.dp(this, 42)));

        TextView ok = avatarAction("使用");
        ok.setTextColor(getColor(R.color.blue));
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(Ui.dp(this, 84), Ui.dp(this, 42));
        olp.setMarginStart(Ui.dp(this, 10));
        actions.addView(ok, olp);
        ok.setOnClickListener(v -> {
            dialog.dismiss();
            showDateWheels(note, last);
        });

        dialog.setContentView(box, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        showGlassDialog(dialog, 0f);
    }

    /** 年月日三列滚轮：只预填，点「确定」才写入发布时间。 */
    private void showDateWheels(final NoteStore.Note note, long initialMillis) {
        Dialog dialog = new Dialog(this, R.style.LnDialogGlass);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.ln_bg_dialog);
        int pad = Ui.dp(this, 18);
        box.setPadding(pad, pad, pad, pad);

        box.addView(dialogTitle("修改发布时间"));

        // 发布时间不允许晚于今天：年份上限就是今年，今天之后的日子不可选
        final Calendar today = Calendar.getInstance();
        today.set(Calendar.HOUR_OF_DAY, 0);
        today.set(Calendar.MINUTE, 0);
        today.set(Calendar.SECOND, 0);
        today.set(Calendar.MILLISECOND, 0);
        final int todayYear = today.get(Calendar.YEAR);
        final int todayMonth = today.get(Calendar.MONTH) + 1;
        final int todayDay = today.get(Calendar.DAY_OF_MONTH);

        final Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(initialMillis);
        if (cal.after(today)) {
            // 旧数据里若有未来日期，打开时先落到今天
            cal.setTimeInMillis(today.getTimeInMillis());
        }

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = Ui.dp(this, 14);
        box.addView(row, rlp);

        final NumberPicker yp = timePicker(1970, todayYear, cal.get(Calendar.YEAR));
        final NumberPicker mp = timePicker(1, 12, cal.get(Calendar.MONTH) + 1);
        final NumberPicker dp = timePicker(1, 31, cal.get(Calendar.DAY_OF_MONTH));
        addTimeColumn(row, yp, "年");
        addTimeColumn(row, mp, "月");
        addTimeColumn(row, dp, "日");

        // 日数跟着年月变化；今年只到本月、本月只到今天，避免选到未来
        final boolean[] adjusting = new boolean[1];
        NumberPicker.OnValueChangeListener clamp = (picker, oldVal, newVal) -> {
            if (adjusting[0]) {
                return;
            }
            adjusting[0] = true;
            try {
                int y = yp.getValue();
                int maxMonth = y == todayYear ? todayMonth : 12;
                if (mp.getMaxValue() != maxMonth) {
                    mp.setMaxValue(maxMonth);
                }
                if (mp.getValue() > maxMonth) {
                    mp.setValue(maxMonth);
                }
                Calendar c = Calendar.getInstance();
                c.set(y, mp.getValue() - 1, 1);
                int maxDay = c.getActualMaximum(Calendar.DAY_OF_MONTH);
                if (y == todayYear && mp.getValue() == todayMonth) {
                    maxDay = Math.min(maxDay, todayDay);
                }
                if (dp.getMaxValue() != maxDay) {
                    dp.setMaxValue(maxDay);
                }
                if (dp.getValue() > maxDay) {
                    dp.setValue(maxDay);
                }
            } finally {
                adjusting[0] = false;
            }
        };
        yp.setOnValueChangedListener(clamp);
        mp.setOnValueChangedListener(clamp);
        clamp.onValueChange(null, 0, 0);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(this, 16);
        box.addView(actions, alp);

        TextView cancel = avatarAction("取消");
        cancel.setOnClickListener(v -> dialog.dismiss());
        actions.addView(cancel, new LinearLayout.LayoutParams(Ui.dp(this, 84), Ui.dp(this, 42)));

        TextView ok = avatarAction("确定");
        ok.setTextColor(getColor(R.color.blue));
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(Ui.dp(this, 84), Ui.dp(this, 42));
        olp.setMarginStart(Ui.dp(this, 10));
        actions.addView(ok, olp);
        ok.setOnClickListener(v -> {
            Calendar c = Calendar.getInstance();
            c.set(yp.getValue(), mp.getValue() - 1, dp.getValue(), 0, 0, 0);
            c.set(Calendar.MILLISECOND, 0);
            // 兜底：即使滚轮状态异常，也绝不写入未来日期
            if (c.after(today)) {
                c.setTimeInMillis(today.getTimeInMillis());
            }
            note.publishAt = c.getTimeInMillis();
            uiPrefs.edit().putLong(KEY_LAST_PUBLISH, note.publishAt).apply();
            store.saveNow();
            refreshList();
            dialog.dismiss();
        });

        dialog.setContentView(box, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        showGlassDialog(dialog, 0f);
    }

    private NumberPicker timePicker(int min, int max, int value) {
        NumberPicker picker = new NumberPicker(this);
        picker.setMinValue(min);
        picker.setMaxValue(max);
        picker.setValue(value);
        picker.setWrapSelectorWheel(false);
        picker.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        return picker;
    }

    private void addTimeColumn(LinearLayout row, NumberPicker picker, String label) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.addView(picker, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 132)));
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(11.5f);
        tv.setTextColor(getColor(R.color.text_secondary));
        tv.setGravity(Gravity.CENTER);
        col.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (row.getChildCount() > 0) {
            lp.setMarginStart(Ui.dp(this, 4));
        }
        row.addView(col, lp);
    }

    /** 写作卡片头像：同一弹窗里选表情、从相册选图或恢复默认。 */
    @Override
    public void onAvatar(NoteStore.Note note, View anchor) {
        showAvatarPicker(note);
    }

    /** 从相册选图：缩到 256px 存进 files/liquidnote/avatars，随笔记持久化。 */
    private void savePickedAvatar(final Uri uri) {
        final String id = pendingAvatarId;
        if (id == null) {
            return;
        }
        new Thread(() -> {
            try {
                File dir = new File(getFilesDir(), "liquidnote/avatars");
                if (!dir.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    dir.mkdirs();
                }
                InputStream in = getContentResolver().openInputStream(uri);
                Bitmap src = BitmapFactory.decodeStream(in);
                if (in != null) {
                    in.close();
                }
                if (src == null) {
                    return;
                }
                int side = Math.min(src.getWidth(), src.getHeight());
                int max = Math.min(side, 256);
                Bitmap outBmp = Bitmap.createBitmap(src,
                        (src.getWidth() - side) / 2, (src.getHeight() - side) / 2, side, side);
                if (side > max) {
                    outBmp = Bitmap.createScaledBitmap(outBmp, max, max, true);
                }
                String name = id + ".jpg";
                File target = new File(dir, name);
                try (FileOutputStream out = new FileOutputStream(target)) {
                    outBmp.compress(Bitmap.CompressFormat.JPEG, 88, out);
                }
                if (outBmp != src) {
                    outBmp.recycle();
                }
                src.recycle();
                runOnUiThread(() -> {
                    NoteStore.Note n = store.find(id);
                    if (n != null) {
                        n.avatar = "f:" + name;
                        store.saveNow();
                        refreshList();
                    }
                });
            } catch (Exception ignored) {
                // 读图失败时保持原头像
            }
        }).start();
    }

    private void showAvatarPicker(final NoteStore.Note note) {
        Dialog dialog = new Dialog(this, R.style.LnDialogGlass);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundResource(R.drawable.ln_bg_dialog);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 18);
        box.setPadding(pad, pad, pad, pad);
        scroll.addView(box);
        box.addView(dialogTitle("选择头像"));

        TextView hint = new TextView(this);
        hint.setText("点选表情，或从相册选一张照片");
        hint.setTextSize(12.5f);
        hint.setTextColor(getColor(R.color.text_secondary));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = Ui.dp(this, 4);
        box.addView(hint, hlp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(this, 12);
        box.addView(actions, alp);

        TextView album = avatarAction("从相册选择");
        album.setOnClickListener(v -> {
            dialog.dismiss();
            pendingAvatarId = note.id;
            avatarPicker.launch("image/*");
        });
        actions.addView(album, new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f));

        TextView reset = avatarAction("恢复默认");
        reset.setOnClickListener(v -> {
            note.avatar = "";
            store.saveNow();
            refreshList();
            dialog.dismiss();
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f);
        rlp.setMarginStart(Ui.dp(this, 10));
        actions.addView(reset, rlp);

        // 酷安黄脸表情包：整张平铺显示，不裁剪
        LinearLayout row = null;
        for (int i = 0; i < NoteAdapter.KA_EMOJI_COUNT; i++) {
            if (i % 6 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                glp.topMargin = Ui.dp(this, 6);
                box.addView(row, glp);
            }
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setImageResource(NoteAdapter.kaEmojiRes(this, i));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1f);
            lp.setMarginStart(Ui.dp(this, 4));
            lp.setMarginEnd(Ui.dp(this, 4));
            row.addView(iv, lp);
            final int index = i;
            iv.setOnClickListener(v -> {
                note.avatar = "k:" + index;
                store.saveNow();
                refreshList();
                dialog.dismiss();
            });
        }

        dialog.setContentView(scroll);
        showGlassDialog(dialog, 0.72f);
    }

    private TextView avatarAction(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13.5f);
        tv.setGravity(Gravity.CENTER);
        tv.setTextColor(getColor(R.color.text_primary));
        tv.setBackgroundResource(skin == SKIN_SOLID
                ? R.drawable.ln_bg_search_solid : R.drawable.ln_bg_btn_soft);
        return tv;
    }

    /** 复制到另一类：只复制内容，目标侧归未分类，两边数据仍独立。 */
    private void copyToOtherKind(NoteStore.Note note) {
        int target = note.kind == 1 ? 0 : 1;
        store.copyTo(note, target);
        refreshList();
    }

    /** 单篇分享用文本：双列合并为一段（不带「〔右栏对照〕」标记）。 */
    private String shareText(NoteStore.Note note) {
        // 分享给别人时不要「〔右栏对照〕」标记；保留各自原有的换行，两栏之间只留一个换行
        String body = RichText.toPlain(note.body);
        String draft = RichText.toPlain(note.draft);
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
        return text;
    }

    /** 长按菜单里的分享：把笔记正文（双列为合并后的文本）交给系统分享。 */
    private void shareNote(NoteStore.Note note) {
        String text = shareText(note);
        if (text.trim().isEmpty()) {
            return;
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, note.displayTitle());
        send.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(send, "分享笔记"));
    }

    /** 多选分享：按列表顺序把选中的笔记拼成一条文本交给系统分享。 */
    private void shareSelected() {
        if (adapter == null) {
            return;
        }
        List<NoteStore.Note> notes = adapter.selectedNotesInOrder();
        if (notes.isEmpty()) {
            return;
        }
        List<String> parts = new ArrayList<>();
        for (NoteStore.Note n : notes) {
            String text = shareText(n).trim();
            if (text.isEmpty()) {
                continue;
            }
            // 只选了一篇时保持和单篇分享一致，不带标题；多篇时每篇前加【标题】
            parts.add(notes.size() == 1 ? text : "【" + n.displayTitle() + "】\n" + text);
        }
        if (parts.isEmpty()) {
            Toast.makeText(this, "选中的笔记没有可分享的文字", Toast.LENGTH_SHORT).show();
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                sb.append("\n\n——————————\n\n");
            }
            sb.append(parts.get(i));
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        if (notes.size() == 1) {
            send.putExtra(Intent.EXTRA_SUBJECT, notes.get(0).displayTitle());
        } else {
            send.putExtra(Intent.EXTRA_SUBJECT, "分享 " + parts.size() + " 篇笔记");
        }
        send.putExtra(Intent.EXTRA_TEXT, sb.toString());
        exitSelection();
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
        showDockByScroll();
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
            return;
        }
        showConfirm("删除笔记", "已选 " + ids.size() + " 篇笔记，将移入回收箱，可在 设置 → 回收箱 里恢复。", "删除", true, () -> {
            for (String id : ids) {
                store.delete(id);
            }
            store.saveNow();
            exitSelection();
            refreshList();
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
        View view = LayoutInflater.from(this).inflate(R.layout.ln_dialog_confirm, null, false);
        Dialog dialog = new Dialog(this, R.style.LnDialogGlass);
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
        closeEditorSearch();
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
        bodyLeft.setText(RichText.fromStored(this, note.body, imageTextWidth(dual)));
        bodyRight.setText(RichText.fromStored(this, note.draft, imageTextWidth(dual)));
        binding = false;
        applyFontSize();
        savedLabel = getString(R.string.ln_saved_at, Ui.clock(note.updatedAt));
        applyDualState();
        // 撤销/取消撤销栈按笔记重建，阅读模式复位为可编辑
        undos.clear();
        redos.clear();
        lastState = new String[]{note.title, note.body, note.draft};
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
        // 关掉编辑页查找高亮，避免高亮 span 留在正文里
        closeEditorSearch();
        // 阅读中直接离开时，先恢复胶囊与正文布局，避免列表页缺失底部栏
        if (reading) {
            setReading(false);
        }
        if (current != null) {
            restoreReadingMerge();
            current.title = titleEt.getText().toString();
            current.body = RichText.toStored(bodyLeft.getText());
            current.draft = RichText.toStored(bodyRight.getText());
            // 记住退出时的栏数，下次打开按这个状态还原
            current.dual = dual;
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

    // ---------- 正文内嵌图片（笔记 / 创作共用） ----------

    /** 内嵌图片显示宽度：按屏幕宽度与当前单 / 双列估算输入框内可用的文字宽度。 */
    private int imageTextWidth(boolean twoColumns) {
        int screen = getResources().getDisplayMetrics().widthPixels;
        // 外层左右各 14dp；双列再加右栏左侧 16dp 间距，然后两栏平分
        int avail = screen - Ui.dp(this, 14 * 2 + (twoColumns ? 16 : 0));
        int column = twoColumns ? avail / 2 : avail;
        // 输入框自身左右内边距 16dp + 8dp
        return Math.max(Ui.dp(this, 100), column - Ui.dp(this, 24));
    }

    /** 选图 / 拍照前：记住当前光标所在的输入框与位置。 */
    private boolean prepareImageTarget() {
        if (reading || current == null) {
            return false;
        }
        RuledEditText target;
        if (dual && bodyRight.hasFocus()) {
            target = bodyRight;
        } else if (bodyLeft.hasFocus()) {
            target = bodyLeft;
        } else if (dual && lastBody == bodyRight) {
            target = bodyRight;
        } else {
            target = bodyLeft;
        }
        if (!dual && target == bodyRight) {
            target = bodyLeft;
        }
        pendingImageBody = target;
        Editable ed = target.getText();
        int sel = target.getSelectionStart();
        pendingImageAt = (sel < 0 || ed == null) ? (ed == null ? 0 : ed.length()) : sel;
        exitFormatMode();
        return true;
    }

    /** 加号 →「图片」：去相册选图。 */
    private void pickImageForEditor() {
        if (!prepareImageTarget()) {
            return;
        }
        imagePicker.launch("image/*");
    }

    /** 加号 →「拍照」：调用系统相机拍一张，先写到应用缓存里的临时文件。 */
    private void takePhotoForEditor() {
        if (!prepareImageTarget()) {
            return;
        }
        try {
            File dir = new File(getCacheDir(), "camera");
            if (!dir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
            }
            File shot = new File(dir, "shot_" + System.currentTimeMillis() + ".jpg");
            Uri out = androidx.core.content.FileProvider.getUriForFile(
                    this, getPackageName() + ".fileprovider", shot);
            pendingCameraFile = shot;
            cameraTaker.launch(out);
        } catch (Throwable t) {
            pendingCameraFile = null;
            pendingImageBody = null;
            pendingImageAt = -1;
            Toast.makeText(this, "无法打开相机", Toast.LENGTH_SHORT).show();
        }
    }

    /** 相册选完 / 拍完：后台压缩存盘，回主线程把图片插到文本光标处。 */
    private void insertPickedImages(final List<Uri> uris, final File tempFile) {
        final RuledEditText body = pendingImageBody;
        final int at = pendingImageAt;
        pendingImageBody = null;
        pendingImageAt = -1;
        final Context app = getApplicationContext();
        new Thread(() -> {
            final ArrayList<String> names = new ArrayList<>();
            int failed = 0;
            for (Uri uri : uris) {
                try {
                    names.add(NoteImages.saveFromUri(app, uri));
                } catch (Throwable t) {
                    failed++;
                }
            }
            if (tempFile != null) {
                //noinspection ResultOfMethodCallIgnored
                tempFile.delete();
            }
            final int failCount = failed;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (names.isEmpty()) {
                    Toast.makeText(this, "图片读取失败", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (current == null || !inEditor) {
                    Toast.makeText(this, "笔记已关闭，图片未插入", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (reading) {
                    setReading(false);
                }
                RuledEditText target = body;
                if (target == null || (!dual && target == bodyRight)) {
                    target = bodyLeft;
                }
                insertImageTokens(target, at, names);
                Toast.makeText(this, failCount > 0
                        ? "已插入 " + names.size() + " 张图片，" + failCount + " 张读取失败"
                        : "已插入 " + names.size() + " 张图片", Toast.LENGTH_SHORT).show();
            });
        }, "image-insert").start();
    }

    /** 在文本 pos 处插入占位符并挂上图片 Span；图片自动独占一行。 */
    private void insertImageTokens(RuledEditText body, int at, List<String> names) {
        if (body == null) {
            return;
        }
        Editable ed = body.getText();
        if (ed == null) {
            return;
        }
        int width = imageTextWidth(dual && !readingMerge);
        int pos = at < 0 ? ed.length() : Math.min(at, ed.length());
        // 插入过程中屏蔽 TextWatcher，等 Span 挂好后再统一落盘，避免把占位符存成普通字符
        binding = true;
        try {
            for (String name : names) {
                Drawable d = NoteImages.loadDrawable(this, name, width);
                if (d == null) {
                    continue;
                }
                int len = ed.length();
                boolean needBefore = pos > 0 && ed.charAt(pos - 1) != '\n';
                boolean needAfter = pos < len && ed.charAt(pos) != '\n';
                if (needBefore) {
                    ed.insert(pos, "\n");
                    pos++;
                }
                ed.insert(pos, "\uFFFC");
                ed.setSpan(new NoteImageSpan(d, name), pos, pos + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                pos++;
                if (needAfter) {
                    ed.insert(pos, "\n");
                    pos++;
                }
            }
        } finally {
            binding = false;
        }
        lastBody = body;
        body.requestFocus();
        body.setSelection(pos);
        final int scrollTo = pos;
        body.post(() -> body.bringPointIntoView(scrollTo));
        if (current != null) {
            current.body = RichText.toStored(bodyLeft.getText());
            current.draft = RichText.toStored(bodyRight.getText());
            store.touch(current);
            savedLabel = getString(R.string.ln_saving);
            updateMeta();
            bodyLeft.removeCallbacks(captureUndo);
            bodyLeft.postDelayed(captureUndo, 700);
        }
    }

    /** 点击正文图片：弹出只含「涂鸦」的编辑胶囊；点空白处收起。 */
    private void onEditorImageTap(RuledEditText body, NoteImageSpan span) {
        if (reading || span == null || current == null) {
            hideImageCapsule();
            return;
        }
        imageTapBody = body;
        imageTapName = span.name();
        exitFormatMode();
        if (imageBar != null) {
            // 胶囊宽度自适应内容（标识 + 文字紧凑排布，和照片编辑工具栏一致）；高度与文字编辑胶囊一致
            if (dock != null) {
                int dockH = dock.getHeight();
                if (dockH <= 0) {
                    int spec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
                    dock.measure(spec, spec);
                    dockH = dock.getMeasuredHeight();
                }
                ViewGroup.LayoutParams ilp = imageBar.getLayoutParams();
                if (dockH > 0 && ilp != null && ilp.height != dockH) {
                    ilp.height = dockH;
                    imageBar.setLayoutParams(ilp);
                }
            }
            // 之前可能因下滑隐藏了整个胶囊底托，这里先恢复底托，图片胶囊才能跟着输入法一起顶上来
            dockHiddenByScroll = false;
            dockHost.animate().cancel();
            dockHost.setVisibility(View.VISIBLE);
            dockHost.setAlpha(Math.max(0.2f, Math.min(1f, dockAlpha / 100f)));
            if (dock != null) {
                dock.setVisibility(View.GONE);
            }
            imageBar.setVisibility(View.VISIBLE);
            imageBar.setAlpha(0f);
            imageBar.animate().alpha(1f).setDuration(140).start();
        }
    }

    /** 收起图片编辑胶囊，恢复底部胶囊。 */
    private void hideImageCapsule() {
        imageTapBody = null;
        imageTapName = null;
        if (imageBar != null && imageBar.getVisibility() == View.VISIBLE) {
            imageBar.animate().cancel();
            imageBar.setVisibility(View.GONE);
            if (!formatMode && dock != null && !reading) {
                dock.setVisibility(View.VISIBLE);
            }
        }
    }

    /** 读取正文里的内嵌图片原图；失败返回 null。 */
    private Bitmap loadInlineImage(String name) {
        File f = NoteImages.file(this, name);
        if (f == null || !f.exists()) {
            return null;
        }
        try {
            return BitmapFactory.decodeFile(f.getAbsolutePath());
        } catch (Throwable t) {
            return null;
        }
    }

    /** 编辑胶囊 →「编辑」：照片编辑（移植自搞机助手：旋转 / 翻转 / 框选裁切 / 框选移除 / 撤销）。 */
    private void openPhotoEditor(final String name) {
        final Bitmap src = loadInlineImage(name);
        if (src == null) {
            Toast.makeText(this, "图片不存在或读取失败", Toast.LENGTH_SHORT).show();
            return;
        }
        // 保留图片编辑胶囊（编辑 / 涂鸦），点「返回」退回时仍停留在该胶囊页
        PhotoEditorDialog.show(this, src, skin,
                result -> saveEditedImage(name, result, "已保存"), this::pickCollageImages);
    }

    /** 调起系统相册选图，把选中的图片 Uri 回传给照片编辑页（自定义贴纸）。 */
    private void pickCollageImages(PhotoEditorDialog.CollageResult result) {
        pendingCollageResult = result;
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("image/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(Intent.createChooser(intent, "选择图片"), REQ_COLLAGE_PICK);
        } catch (Throwable t) {
            pendingCollageResult = null;
            if (result != null) {
                result.onCancel();
            }
            Toast.makeText(this, "无法打开相册", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_COLLAGE_PICK) {
            return;
        }
        PhotoEditorDialog.CollageResult cb = pendingCollageResult;
        pendingCollageResult = null;
        if (cb == null) {
            return;
        }
        if (resultCode != RESULT_OK || data == null) {
            cb.onCancel();
            return;
        }
        ArrayList<Uri> uris = new ArrayList<>();
        android.content.ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri u = clip.getItemAt(i).getUri();
                if (u != null) {
                    uris.add(u);
                }
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        cb.onImages(uris);
    }

    /** 编辑胶囊 →「涂鸦」：全屏手绘涂鸦。 */
    private void openDoodleEditor(final String name) {
        final Bitmap src = loadInlineImage(name);
        if (src == null) {
            Toast.makeText(this, "图片不存在或读取失败", Toast.LENGTH_SHORT).show();
            return;
        }
        // 保留图片编辑胶囊（编辑 / 涂鸦），点「返回」退回时仍停留在该胶囊页
        DoodleDialog.show(this, src, skin, result -> saveEditedImage(name, result, "涂鸦已保存"));
    }

    /** 编辑 / 涂鸦结果覆盖原图文件，并刷新正文里的图片显示。 */
    private void saveEditedImage(final String name, final Bitmap result, final String doneText) {
        new Thread(() -> {
            boolean ok = true;
            try {
                NoteImages.overwrite(getApplicationContext(), name, result);
            } catch (Throwable t) {
                ok = false;
            }
            result.recycle();
            final boolean done = ok;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (done) {
                    refreshImageSpan(name);
                    Toast.makeText(this, doneText, Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, "保存失败", Toast.LENGTH_SHORT).show();
                }
            });
        }, "image-edit-save").start();
    }

    /** 涂鸦覆盖图片文件后，把正文里同名的 ImageSpan 换成新解码出来的图。 */
    private void refreshImageSpan(String name) {
        Drawable d = NoteImages.loadDrawable(this, name, imageTextWidth(dual && !readingMerge));
        if (d == null) {
            return;
        }
        for (RuledEditText body : new RuledEditText[]{bodyLeft, bodyRight}) {
            Editable ed = body.getText();
            if (ed == null) {
                continue;
            }
            NoteImageSpan[] spans = ed.getSpans(0, ed.length(), NoteImageSpan.class);
            boolean changed = false;
            for (NoteImageSpan old : spans) {
                if (name.equals(old.name())) {
                    int s = ed.getSpanStart(old);
                    int e = ed.getSpanEnd(old);
                    ed.removeSpan(old);
                    ed.setSpan(new NoteImageSpan(d, name), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    changed = true;
                }
            }
            if (changed) {
                body.invalidate();
                body.requestLayout();
            }
        }
    }

    private void setDual(boolean enabled) {
        if (!enabled && dual) {
            // 退出双列时，右栏内容接到左栏最底部，合并成单列（保留各自格式与图片）
            String rightStored = RichText.toStored(bodyRight.getText());
            if (RichText.hasContent(rightStored)) {
                String leftStored = RichText.toStored(bodyLeft.getText());
                int w = imageTextWidth(false);
                CharSequence merged = RichText.merge(
                        RichText.fromStored(this, leftStored, w),
                        RichText.fromStored(this, rightStored, w));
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
                    int w = imageTextWidth(true);
                    bodyLeft.setText(RichText.fromStored(this, snap[0], w));
                    bodyRight.setText(RichText.fromStored(this, snap[1], w));
                    bodyLeft.setSelection(bodyLeft.getText().length());
                    bodyRight.setSelection(bodyRight.getText().length());
                }
                clearMergeSnapshot(current.id);
            }
        }
        dual = enabled;
        if (current != null) {
            current.dual = enabled;
        }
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
        if (isEditorSearchOpen()) {
            editorMatchIndex = 0;
            applyEditorSearch();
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

    // ---------- 编辑页内查找 ----------

    private boolean isEditorSearchOpen() {
        return editorSearchEt != null && editorSearchEt.getVisibility() == View.VISIBLE;
    }

    private void openEditorSearch() {
        if (editorSearchEt == null || titleBlock == null) {
            return;
        }
        // 搜索框直接在标题位置展开：隐藏标题块，搜索框占标题位
        titleBlock.setVisibility(View.GONE);
        editorSearchEt.setVisibility(View.VISIBLE);
        if (editorSearchPanel != null) {
            editorSearchPanel.setVisibility(View.GONE);
        }
        // 搜索框展开时，右上角搜索标识变成叉号，再点一次取消搜索
        btnEditorSearch.setImageResource(R.drawable.ln_ic_close_liquid);
        editorSearchEt.requestFocus();
        editorSearchEt.post(() -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(editorSearchEt, InputMethodManager.SHOW_IMPLICIT);
            }
        });
        editorMatchIndex = 0;
        applyEditorSearch();
        updateDockForSearch();
    }

    private void closeEditorSearch() {
        clearEditorSearchSpans();
        if (btnEditorSearch != null) {
            btnEditorSearch.setImageResource(R.drawable.ln_ic_search_liquid);
        }
        if (editorSearchPanel != null) {
            editorSearchPanel.setVisibility(View.GONE);
        }
        if (editorSearchEt != null) {
            editorSearchEt.setVisibility(View.GONE);
            editorSearchEt.setText("");
            editorSearchEt.clearFocus();
        }
        if (titleBlock != null) {
            titleBlock.setVisibility(View.VISIBLE);
        }
        if (btnEditorSearchPrev != null) {
            btnEditorSearchPrev.setAlpha(1f);
        }
        if (btnEditorSearchNext != null) {
            btnEditorSearchNext.setAlpha(1f);
        }
        updateDockForSearch();
    }

    /** 参与查找的输入框：标题 + 左栏 +（双列可见时）右栏。 */
    private List<EditText> visibleEditorFields() {
        List<EditText> fields = new ArrayList<>();
        if (titleEt != null) {
            fields.add(titleEt);
        }
        if (bodyLeft != null) {
            fields.add(bodyLeft);
        }
        if (bodyRight != null && rightWrap != null && rightWrap.getVisibility() == View.VISIBLE) {
            fields.add(bodyRight);
        }
        return fields;
    }

    private void clearEditorSearchSpans() {
        for (EditorMatch m : editorMatches) {
            if (m.span != null) {
                Editable ed = m.field.getText();
                if (ed != null) {
                    ed.removeSpan(m.span);
                }
            }
        }
        editorMatches.clear();
        if (editorCurrentSpan != null) {
            for (EditText f : new EditText[]{titleEt, bodyLeft, bodyRight}) {
                if (f == null) {
                    continue;
                }
                Editable ed = f.getText();
                if (ed != null) {
                    ed.removeSpan(editorCurrentSpan);
                }
            }
            editorCurrentSpan = null;
        }
    }

    /** 在当前笔记里找关键词：标题、左栏、右栏中的命中全部加底色高亮。 */
    private void applyEditorSearch() {
        clearEditorSearchSpans();
        if (!isEditorSearchOpen()) {
            return;
        }
        String q = editorSearchEt == null ? "" : editorSearchEt.getText().toString().trim();
        if (q.isEmpty()) {
            editorMatchIndex = 0;
            updateEditorSearchCount(0);
            return;
        }
        String ql = q.toLowerCase(Locale.ROOT);
        for (EditText f : visibleEditorFields()) {
            Editable ed = f.getText();
            if (ed == null) {
                continue;
            }
            String text = ed.toString();
            String lower = text.toLowerCase(Locale.ROOT);
            int from = 0;
            while (true) {
                int i = lower.indexOf(ql, from);
                if (i < 0) {
                    break;
                }
                int e = i + ql.length();
                if (e > text.length()) {
                    break;
                }
                SearchHighlightSpan span = new SearchHighlightSpan(EDITOR_HL_BG);
                ed.setSpan(span, i, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                editorMatches.add(new EditorMatch(f, i, e, span));
                from = e;
            }
        }
        if (editorMatches.isEmpty()) {
            editorMatchIndex = 0;
            updateEditorSearchCount(0);
            return;
        }
        if (editorMatchIndex < 0 || editorMatchIndex >= editorMatches.size()) {
            editorMatchIndex = 0;
        }
        focusEditorMatch(false);
    }

    /** 上一个 / 下一个：在当前笔记的命中处之间循环跳转，并把当前命中滚进视野。 */
    private void jumpEditorMatch(int delta) {
        int n = editorMatches.size();
        if (n <= 0) {
            return;
        }
        int next = (editorMatchIndex + delta) % n;
        if (next < 0) {
            next += n;
        }
        editorMatchIndex = next;
        focusEditorMatch(true);
    }

    /** 给当前命中换更深的底色并更新计数。 */
    private void focusEditorMatch(boolean scroll) {
        if (editorCurrentSpan != null) {
            for (EditText f : new EditText[]{titleEt, bodyLeft, bodyRight}) {
                if (f == null) {
                    continue;
                }
                Editable ed = f.getText();
                if (ed != null) {
                    ed.removeSpan(editorCurrentSpan);
                }
            }
            editorCurrentSpan = null;
        }
        int n = editorMatches.size();
        updateEditorSearchCount(n);
        if (n == 0) {
            return;
        }
        EditorMatch m = editorMatches.get(editorMatchIndex);
        Editable ed = m.field.getText();
        editorCurrentSpan = new SearchHighlightSpan(EDITOR_HL_CURRENT);
        if (ed != null) {
            ed.setSpan(editorCurrentSpan, m.start, m.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (scroll) {
            scrollEditorMatchIntoView(m);
        }
    }

    private void updateEditorSearchCount(int count) {
        if (editorSearchCount == null) {
            return;
        }
        String q = editorSearchEt == null ? "" : editorSearchEt.getText().toString().trim();
        boolean has = count > 0;
        boolean searching = !q.isEmpty();
        // 有搜索词时才在标题栏下方显示计数胶囊与上下跳转
        if (editorSearchPanel != null) {
            editorSearchPanel.setVisibility(searching ? View.VISIBLE : View.GONE);
        }
        editorSearchCount.setVisibility(searching ? View.VISIBLE : View.GONE);
        if (!searching) {
            editorSearchCount.setText("");
            btnEditorSearchPrev.setVisibility(View.GONE);
            btnEditorSearchNext.setVisibility(View.GONE);
            return;
        }
        if (!has) {
            // 没有命中：左侧一颗胶囊提示，不显示上下按钮
            editorSearchCount.setText("没有匹配结果");
            btnEditorSearchPrev.setVisibility(View.GONE);
            btnEditorSearchNext.setVisibility(View.GONE);
            return;
        }
        editorSearchCount.setText("第 " + (editorMatchIndex + 1) + " / " + count + " 处");
        btnEditorSearchPrev.setVisibility(View.VISIBLE);
        btnEditorSearchNext.setVisibility(View.VISIBLE);
        btnEditorSearchPrev.setAlpha(1f);
        btnEditorSearchNext.setAlpha(1f);
    }

    private void scrollEditorMatchIntoView(EditorMatch m) {
        EditText f = m.field;
        Layout layout = f.getLayout();
        if (layout == null) {
            return;
        }
        int line = layout.getLineForOffset(m.start);
        int top = layout.getLineTop(line);
        int bottom = layout.getLineBottom(line);
        int viewH = f.getHeight() - f.getTotalPaddingTop() - f.getTotalPaddingBottom();
        if (viewH <= 0) {
            return;
        }
        int cur = f.getScrollY();
        if (top >= cur && bottom <= cur + viewH) {
            return;
        }
        int target = Math.max(0, top - viewH / 3);
        f.scrollTo(0, target);
    }

    private static final class EditorMatch {
        final EditText field;
        final int start;
        final int end;
        final Object span;

        EditorMatch(EditText field, int start, int end, Object span) {
            this.field = field;
            this.start = start;
            this.end = end;
            this.span = span;
        }
    }

    // ---------- 阅读模式 / 撤销 ----------

    private void toggleReading() {
        if (!inEditor) {
            return;
        }
        if (reading) {
            exitReading();
        } else {
            setReading(true);
        }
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

    /** 阅读模式：去掉输入法监听（只读但还能滚动），进入时收起键盘与底部胶囊。 */
    private void setReading(boolean on) {
        reading = on;
        if (on) {
            exitFormatMode();
            hideImageCapsule();
            // 阅读态隐藏标题栏，查找面板也一并收起
            closeEditorSearch();
            // 阅读时隐藏底部胶囊，正文铺满底部
            dockHost.setVisibility(View.GONE);
            // 阅读时整个标题栏隐藏，正文框上移到标题栏最上沿
            editorBar.setVisibility(View.GONE);
        } else {
            editorBar.setVisibility(View.VISIBLE);
        }
        titleEt.setKeyListener(on ? null : titleKl);
        bodyLeft.setKeyListener(on ? null : leftKl);
        bodyRight.setKeyListener(on ? null : rightKl);
        // 阅读时改成滚动模式：手势拖动带惯性，像浏览文档一样顺滑
        bodyLeft.setMovementMethod(on ? null : leftMv);
        bodyRight.setMovementMethod(on ? null : rightMv);
        bodyLeft.setScrollOnly(on);
        bodyRight.setScrollOnly(on);
        titleEt.setCursorVisible(!on);
        bodyLeft.setCursorVisible(!on);
        bodyRight.setCursorVisible(!on);
        if (on) {
            // 阅读时右栏内容接到左栏后面，合成单列阅读（退出阅读恢复双列）
            if (dual && !readingMerge) {
                readingLeftText = RichText.toStored(bodyLeft.getText());
                readingRightText = RichText.toStored(bodyRight.getText());
                readingMerge = true;
                binding = true;
                if (RichText.hasContent(readingRightText)) {
                    int w = imageTextWidth(false);
                    CharSequence merged = RichText.merge(
                            RichText.fromStored(this, readingLeftText, w),
                            RichText.fromStored(this, readingRightText, w));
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
            // 阅读态禁用长按选词，手势只负责滚动
            bodyLeft.setLongClickable(false);
            bodyRight.setLongClickable(false);
            joinEditorCards(true);
            hideKeyboard();
        } else {
            joinEditorCards(false);
            restoreReadingMerge();
            bodyLeft.setLongClickable(true);
            bodyRight.setLongClickable(true);
            dockHost.setVisibility(View.VISIBLE);
        }
        updateMeta();
    }

    /** 阅读态标题栏隐藏，正文框上移到标题文字原来的最上沿；编辑态恢复卡片的间距。 */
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
        int w = imageTextWidth(dual);
        bodyLeft.setText(RichText.fromStored(this, readingLeftText, w));
        bodyRight.setText(RichText.fromStored(this, readingRightText, w));
        binding = false;
        applyDualState();
    }

    /** 把当前编辑内容记一次快照，供撤销回退。 */
    private void captureState() {
        if (current == null) {
            return;
        }
        String[] now = new String[]{
                titleEt.getText().toString(),
                RichText.toStored(bodyLeft.getText()),
                RichText.toStored(bodyRight.getText())};
        if (lastState != null && !java.util.Arrays.equals(lastState, now)) {
            undos.push(lastState);
            while (undos.size() > UNDO_LIMIT) {
                undos.removeLast();
            }
            // 产生新编辑后，之前的撤销不再可「取消撤销」
            redos.clear();
        }
        lastState = now;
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
        int w = imageTextWidth(dual);
        bodyLeft.setText(RichText.fromStored(this, s[1], w));
        bodyRight.setText(RichText.fromStored(this, s[2], w));
        binding = false;
        restoringState = false;
        current.title = s[0];
        current.body = s[1];
        current.draft = s[2];
        store.touch(current);
        lastState = s;
        updateMeta();
        // 撤销 / 恢复后正文被整体替换，查找高亮要重新标注
        if (isEditorSearchOpen()) {
            editorMatchIndex = 0;
            applyEditorSearch();
        }
    }

    // ---------- 双列合并快照（持久化，跨重启有效） ----------

    private SharedPreferences mergePrefs() {
        return getSharedPreferences("ln_merge_snap", Context.MODE_PRIVATE);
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

    // ---------- 切换动画 ----------

    private void switchScreen(View target, boolean toEditor) {
        View from = toEditor ? listScreen : editorScreen;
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
        // 离开编辑器时收起文字格式栏与图片编辑胶囊
        if (!editor) {
            exitFormatMode();
            hideImageCapsule();
        }
        // 编辑页胶囊：双列 / 阅读；列表页：加号(居中) / 双列 / 设置
        dockHost.setVisibility(View.VISIBLE);
        dockHiddenByScroll = false;
        dockHiddenBySearch = false;
        dockHost.animate().cancel();
        applyDockAlpha();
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
            hideClipBar();
            updateDockForSearch();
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
        checkClipboardNow();
        updateDockForSearch();
    }

    // ---------- 选中文字格式栏 ----------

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
            // 图片编辑胶囊显示时不把底部胶囊一起放出来，避免两个胶囊叠在一起
            boolean imageEditing = imageBar != null && imageBar.getVisibility() == View.VISIBLE;
            dock.setVisibility(imageEditing ? View.GONE : View.VISIBLE);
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
        int color = getColor(active ? R.color.ln_accent_2 : R.color.header_icon_black);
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
        updateFormatToggles();
        keepEditorFocus();
        // watcher 已负责持久化与撤销调度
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

    // ---------- 设置 ----------

    /** 设置页分类入口：显示当前模式、当前选中分类。 */
    private void updateCategoryButton(TextView tv) {
        if (tv == null) {
            return;
        }
        int kind = currentKind();
        String sel = selectedCategory(kind);
        String name = CAT_ALL.equals(sel) ? "全部" : (sel.isEmpty() ? "未分类" : sel);
        tv.setText("分类（" + kindName(kind) + "）：" + name + "  ▾");
        tv.setBackgroundResource(skin == SKIN_SOLID
                ? R.drawable.ln_bg_search_solid : R.drawable.ln_bg_btn_soft);
    }

    /** 设置页排序入口：显示当前的创作排序方向。 */
    private void updateSortButton(TextView tv) {
        if (tv == null) {
            return;
        }
        tv.setText("创作排序：" + (writeSortDesc ? "最新在前" : "最旧在前") + "  ▾");
        tv.setBackgroundResource(skin == SKIN_SOLID
                ? R.drawable.ln_bg_search_solid : R.drawable.ln_bg_btn_soft);
    }

    /** 设置页：创作排序方向（按发布时间，新在前或旧在前）。 */
    private void showSortPicker() {
        Dialog dialog = new Dialog(this, R.style.LnDialogGlass);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundResource(R.drawable.ln_bg_dialog);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 18);
        box.setPadding(pad, pad, pad, pad);
        scroll.addView(box);

        box.addView(dialogTitle("创作排序"));

        TextView desc = categoryRow("最新在前", writeSortDesc);
        desc.setOnClickListener(v -> {
            writeSortDesc = true;
            uiPrefs.edit().putBoolean(KEY_SORT_DESC, true).apply();
            refreshList();
            dialog.dismiss();
        });
        box.addView(desc);

        TextView asc = categoryRow("最旧在前", !writeSortDesc);
        asc.setOnClickListener(v -> {
            writeSortDesc = false;
            uiPrefs.edit().putBoolean(KEY_SORT_DESC, false).apply();
            refreshList();
            dialog.dismiss();
        });
        box.addView(asc);

        dialog.setContentView(scroll);
        showGlassDialog(dialog, 0f);
    }

    private void showSettings() {
        View view = LayoutInflater.from(this).inflate(R.layout.ln_dialog_settings, null, false);
        Dialog dialog = new Dialog(this, R.style.LnDialogGlass);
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
                // 居中弹窗：高度上限留出底部胶囊的位置，避免设置面板盖住胶囊
                int screenH = getResources().getDisplayMetrics().heightPixels;
                int dockSpace = Ui.dp(this, 110);
                int maxH = Math.max(Ui.dp(this, 240), screenH - dockSpace * 2);
                params.height = Math.min(contentH, maxH);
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

        final TextView catBtn = view.findViewById(R.id.dlgCategoryCurrent);
        updateCategoryButton(catBtn);
        catBtn.setOnClickListener(v -> {
            saveDav.run();
            dialog.dismiss();
            showCategoryPicker(currentKind());
        });

        final TextView sortBtn = view.findViewById(R.id.dlgSortCurrent);
        updateSortButton(sortBtn);
        sortBtn.setOnClickListener(v -> {
            saveDav.run();
            dialog.dismiss();
            showSortPicker();
        });

        view.findViewById(R.id.dlgDavTest).setOnClickListener(v -> {
            saveDav.run();
            hideKeyboard();
            dav.test((ok, msg) -> {
                davResult = msg;
                updateCloudChip();
                updateDavStatus(davStatus);
            });
        });
        view.findViewById(R.id.dlgDavSync).setOnClickListener(v -> {
            saveDav.run();
            hideKeyboard();
            dav.backupNow(store.snapshot(0), store.trashSnapshot(0),
                    store.snapshot(1), store.trashSnapshot(1), (ok, msg) -> {
                davResult = msg;
                updateCloudChip();
                updateDavStatus(davStatus);
            });
        });
        view.findViewById(R.id.dlgDavRestore).setOnClickListener(v -> {
            saveDav.run();
            dialog.dismiss();
            confirmRestore();
        });
        view.findViewById(R.id.dlgLocalBackup).setOnClickListener(v -> {
            dialog.dismiss();
            backupToLocal();
        });

        CheckBox auto = view.findViewById(R.id.dlgDavAuto);
        auto.setChecked(dav.autoEnabled());
        auto.setOnCheckedChangeListener((buttonView, checked) -> {
            dav.setAutoEnabled(checked);
            updateCloudChip();
            updateDavStatus(davStatus);
        });

        // 两套云端配置：切换时先把当前表单存回原配置，再载入另一套
        final TextView slot1 = view.findViewById(R.id.dlgDavSlot1);
        final TextView slot2 = view.findViewById(R.id.dlgDavSlot2);
        final Runnable loadSlot = () -> {
            boolean second = dav.slot() == 1;
            slot1.setTextColor(getColor(second ? R.color.text_secondary : R.color.blue));
            slot2.setTextColor(getColor(second ? R.color.blue : R.color.text_secondary));
            davUrl.setText(dav.url());
            davUser.setText(dav.user());
            davPass.setText(dav.pass());
            davDir.setText(dav.remoteDir());
            auto.setChecked(dav.autoEnabled());
            davResult = "";
            updateDavStatus(davStatus);
            updateCloudChip();
        };
        slot1.setOnClickListener(v -> {
            saveDav.run();
            dav.setSlot(0);
            loadSlot.run();
        });
        slot2.setOnClickListener(v -> {
            saveDav.run();
            dav.setSlot(1);
            loadSlot.run();
        });
        loadSlot.run();
        dialog.setOnDismissListener(d -> {
            saveDav.run();
            updateCloudChip();
            checkClipboardNow();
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

        SeekBar alphaSeek = view.findViewById(R.id.dlgDockAlpha);
        TextView alphaLabel = view.findViewById(R.id.dlgDockAlphaLabel);
        alphaSeek.setProgress(Math.max(0, Math.min(80, dockAlpha - 20)));
        alphaLabel.setText(dockAlpha + "%");
        alphaSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                dockAlpha = 20 + progress;
                alphaLabel.setText(dockAlpha + "%");
                applyDockAlpha();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                uiPrefs.edit().putInt(KEY_DOCK_ALPHA, dockAlpha).apply();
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
            getDelegate().setLocalNightMode(target);
            // 只重建本页，搞机助手其他页面不受影响
            recreate();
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
            applySkinSurfaces();
            applySystemBarIcons();
        });
    }

    /** 弹窗跟随背景皮肤：正常黑白用中性纯色面板与输入框，液态保持玻璃紫。 */
    private void applyDialogSkin(View root, int... ids) {
        boolean solid = skin == SKIN_SOLID;
        root.setBackgroundResource(solid ? R.drawable.ln_bg_dialog_solid : R.drawable.ln_bg_dialog);
        int boxBg = solid ? R.drawable.ln_bg_search_solid : R.drawable.ln_bg_btn_soft;
        for (int id : ids) {
            View v = root.findViewById(id);
            if (v != null) {
                v.setBackgroundResource(boxBg);
            }
        }
    }

    private void updateDavStatus(TextView status) {
        String slotName = dav.slot() == 1 ? "云端 2" : "云端 1";
        if (!dav.hasConfig()) {
            status.setText(slotName + " 未配置。填入服务器地址与账号后点「测试连接」。支持坚果云、群晖、Nextcloud 等 WebDAV。");
            return;
        }
        String sync = dav.lastSync() > 0
                ? "上次同步 " + Ui.noteTime(dav.lastSync())
                : "尚未同步";
        String extra = davResult.isEmpty()
                ? (dav.lastError().isEmpty() ? "" : "\n最近自动同步失败：" + dav.lastError())
                : "\n最近：" + davResult;
        status.setText(slotName + " · " + dav.url() + "\n" + sync
                + " · 自动同步" + (dav.autoEnabled() ? "开启" : "关闭") + extra);
    }

    /** 回收箱弹窗：恢复 / 彻底删除 / 清空，内容同时同步到云盘 trash 目录。 */
    private void showTrashDialog() {
        View view = LayoutInflater.from(this).inflate(R.layout.ln_dialog_trash, null, false);
        Dialog dialog = new Dialog(this, R.style.LnDialogGlass);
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
                }));
    }

    private View buildTrashRow(NoteStore.Note n, Runnable refresh) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackgroundResource(skin == SKIN_SOLID
                ? R.drawable.ln_bg_search_solid : R.drawable.ln_bg_btn_soft);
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

        TextView restore = trashAction("恢复", getColor(R.color.blue));
        TextView purge = trashAction("彻底删除", Color.parseColor("#E05252"));
        actions.addView(restore);
        actions.addView(purge);
        row.addView(actions);

        restore.setOnClickListener(v -> {
            store.restoreFromTrash(n.id);
            store.saveNow();
            refreshList();
            refresh.run();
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
                ? R.drawable.ln_bg_search_solid : R.drawable.ln_bg_btn_soft);
        tv.setPadding(Ui.dp(this, 14), Ui.dp(this, 7), Ui.dp(this, 14), Ui.dp(this, 7));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(Ui.dp(this, 8));
        tv.setLayoutParams(lp);
        return tv;
    }

    private void confirmRestore() {
        showConfirm("从云端恢复", "将用云端备份分别覆盖本机的笔记与创作，确定继续？", "恢复", false,
                () -> dav.restore((ok, msg, importedNotes, importedCreations) -> {
                    if (!ok) {
                        return;
                    }
                    int noteCount = store.importTxt(importedNotes, 0);
                    int creationCount = store.importTxt(importedCreations, 1);
                    if (noteCount < 0 || creationCount < 0) {
                        return;
                    }
                    if (inEditor) {
                        current = null;
                        switchScreen(listScreen, false);
                    }
                    refreshList();
                }));
    }

    /** 备份到本地「下载/双列笔记备份」目录：笔记与创作分开写进 zip。 */
    private void backupToLocal() {
        final List<NoteStore.Imported> notes = store.snapshot(0);
        final List<NoteStore.Imported> creations = store.snapshot(1);
        final File imagesDir = NoteImages.dir(this);
        final String subDir = "双列笔记备份";
        final String name = "双列笔记备份_"
                + new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.ROOT)
                .format(new java.util.Date()) + ".zip";
        new Thread(() -> {
            String error = null;
            String where = "下载/" + subDir + "/" + name;
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.Downloads.DISPLAY_NAME, name);
                    cv.put(MediaStore.Downloads.MIME_TYPE, "application/zip");
                    cv.put(MediaStore.Downloads.RELATIVE_PATH,
                            Environment.DIRECTORY_DOWNLOADS + "/" + subDir);
                    Uri uri = getContentResolver()
                            .insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                    if (uri == null) {
                        throw new java.io.IOException("无法创建备份文件");
                    }
                    java.io.OutputStream out = getContentResolver().openOutputStream(uri);
                    if (out == null) {
                        throw new java.io.IOException("无法写入备份文件");
                    }
                    writeZip(out, notes, creations, imagesDir);
                } else {
                    File dir = new File(Environment.getExternalStoragePublicDirectory(
                            Environment.DIRECTORY_DOWNLOADS), subDir);
                    if (!dir.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        dir.mkdirs();
                    }
                    File file = new File(dir, name);
                    writeZip(new FileOutputStream(file), notes, creations, imagesDir);
                    where = file.getAbsolutePath();
                }
            } catch (Exception e) {
                error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
            final String doneWhere = where;
            final String doneError = error;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                Toast.makeText(this,
                        doneError == null ? "已备份到 " + doneWhere : "备份失败：" + doneError,
                        Toast.LENGTH_LONG).show();
            });
        }, "local-backup").start();
    }

    private static void writeZip(java.io.OutputStream raw, List<NoteStore.Imported> notes,
                                 List<NoteStore.Imported> creations, File imagesDir) throws Exception {
        java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(
                new java.io.BufferedOutputStream(raw));
        putZipDir(zip, "笔记/", notes);
        putZipDir(zip, "创作/", creations);
        putZipImages(zip, notes, creations, imagesDir);
        zip.finish();
        zip.close();
    }

    /** 把正文里引用到的内嵌图片一并放进 zip 的「图片/」目录，保证备份自包含。 */
    private static void putZipImages(java.util.zip.ZipOutputStream zip,
                                     List<NoteStore.Imported> notes,
                                     List<NoteStore.Imported> creations,
                                     File imagesDir) throws Exception {
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
        for (NoteStore.Imported n : notes) {
            names.addAll(NoteImages.namesIn(n.content));
        }
        for (NoteStore.Imported n : creations) {
            names.addAll(NoteImages.namesIn(n.content));
        }
        for (String name : names) {
            if (name == null || !name.matches("[A-Za-z0-9_.-]+") || name.startsWith(".")) {
                continue;
            }
            File f = new File(imagesDir, name);
            if (!f.isFile()) {
                continue;
            }
            zip.putNextEntry(new java.util.zip.ZipEntry("图片/" + name));
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                byte[] buf = new byte[8192];
                int len;
                while ((len = in.read(buf)) > 0) {
                    zip.write(buf, 0, len);
                }
            }
            zip.closeEntry();
        }
    }

    /** zip 内单篇文件命名与云端备份保持一致，方便对照。 */
    private static void putZipDir(java.util.zip.ZipOutputStream zip, String dir,
                                  List<NoteStore.Imported> list) throws Exception {
        for (NoteStore.Imported n : list) {
            String title = n.title == null ? "" : n.title.trim();
            if (title.isEmpty()) {
                title = "无标题";
            }
            title = title.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", "_").trim();
            if (title.length() > 20) {
                title = title.substring(0, 20);
            }
            String id = n.id == null ? "" : n.id.replace("-", "");
            if (id.length() > 8) {
                id = id.substring(0, 8);
            }
            zip.putNextEntry(new java.util.zip.ZipEntry(dir + title + "__" + id + ".txt"));
            zip.write((n.content == null ? "" : n.content)
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }

    // ---------- 生命周期 ----------

    /** 写完（落盘）/ 打开 / 退出时都触发一次同步；防抖与串行由 WebDavBackup 负责。 */
    private void triggerAutoSync(long delayMs) {
        if (!dav.autoEnabled() || !dav.hasConfig()) {
            return;
        }
        dav.schedule(store.snapshot(0), store.trashSnapshot(0),
                store.snapshot(1), store.trashSnapshot(1), delayMs);
    }

    private void onStoreSaved() {
        savedLabel = getString(R.string.ln_saved_at, Ui.clock(System.currentTimeMillis()));
        if (inEditor) {
            updateMeta();
        }
        // 写完即同步：保留 4 秒防抖，避免打字过程中反复上传
        triggerAutoSync(4000);
        updateCloudChip();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (clipWatch && clipManager != null) {
            clipManager.removePrimaryClipChangedListener(clipListener);
            clipManager.addPrimaryClipChangedListener(clipListener);
        }
        checkClipboardNow();
        // 每次打开（含冷启动、从后台回前台）都同步一次；内部弹窗不触发 onPause，不会重复
        if (resumeSync) {
            resumeSync = false;
            triggerAutoSync(1200);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (clipManager != null) {
            clipManager.removePrimaryClipChangedListener(clipListener);
        }
        if (current != null) {
            current.title = titleEt.getText().toString();
            if (readingMerge) {
                // 阅读模式下界面显示的是合并单列，落盘时仍按原左右两栏保存
                current.body = readingLeftText;
                current.draft = readingRightText;
            } else {
                current.body = RichText.toStored(bodyLeft.getText());
                current.draft = RichText.toStored(bodyRight.getText());
            }
            store.touch(current);
        }
        store.saveNow();
        // 退出前立即同步一次，保证刚编辑的内容不丢
        triggerAutoSync(0);
        resumeSync = true;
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
}
