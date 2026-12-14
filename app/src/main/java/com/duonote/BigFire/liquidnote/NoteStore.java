package com.duonote.BigFire.liquidnote;

import com.duonote.BigFire.R;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * 笔记存储：
 * 每篇笔记保存为 notes/&lt;id&gt;.txt 一个文本文件。
 * 双列时右栏内容接在左栏下方，中间用 DUAL_MARKER 分隔，打开时据此还原成双列。
 * notes/index.json 只存标题与时间等元数据。
 */
public final class NoteStore {

    /** 双列合并标记：右栏内容从这一行之后开始。 */
    public static final String DUAL_MARKER = "\n\n〔右栏对照〕\n\n";

    public interface Listener {
        void onSaved();
    }

    public static final class Note {
        public String id;
        public String title = "";
        public String body = "";
        public String draft = "";
        /** 上次退出编辑时的栏数：true 双列、false 单列；与右栏是否有内容无关。 */
        public boolean dual;
        public long createdAt;
        public long updatedAt;
        /** 0 = 笔记，1 = 写作：两类内容独立存放、互不干扰。 */
        public int kind;
        /** 分类名；空串表示未分类。 */
        public String category = "";
        /** 写作卡片头像：空=标题首字；e:表情；f:自定义照片文件名；k:表情包序号。 */
        public String avatar = "";
        /** 自定义发布时间（毫秒），0 表示未设置，卡片显示 updatedAt。 */
        public long publishAt;

        public boolean isDual() {
            // 旧笔记没有 dual 标记时，仍按「右栏有内容即双列」兼容
            return dual || (draft != null && !draft.isEmpty());
        }

        public String displayTitle() {
            if (title != null && !title.trim().isEmpty()) {
                return title.trim();
            }
            String b = RichText.toPlain(body).trim();
            if (b.isEmpty()) {
                return "无标题笔记";
            }
            int nl = b.indexOf('\n');
            String first = nl > 0 ? b.substring(0, nl) : b;
            first = first.trim();
            if (first.length() > 22) {
                first = first.substring(0, 22) + "…";
            }
            return first;
        }

        public String preview() {
            String b = RichText.toPlain(body);
            if (b.trim().isEmpty()) {
                b = RichText.toPlain(draft);
            }
            return b.replace("\r", "").replace("\n", "  ").trim();
        }
    }

    /** 云盘备份/恢复用的单篇内容。 */
    public static final class Imported {
        public String id = "";
        public String title = "";
        public String content = "";
        public long updatedAt;
    }

    private static volatile NoteStore instance;

    private final File dir;
    private final File indexFile;
    /** 回收箱：files/trash/<id>.txt + trash/index.json，删除的笔记先挪到这里。 */
    private final File trashDir;
    private final File trashIndexFile;
    private final ArrayList<Note> notes = new ArrayList<>();
    private final ArrayList<Note> trashed = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable saveTask = this::saveNow;
    private Listener listener;

    private NoteStore(Context context) {
        File files = context.getApplicationContext().getFilesDir();
        // 统一放在 files/liquidnote 下，与搞机助手其他模块的数据分开
        File base = new File(files, "liquidnote");
        dir = new File(base, "notes");
        indexFile = new File(dir, "index.json");
        trashDir = new File(base, "trash");
        trashIndexFile = new File(trashDir, "index.json");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        if (!trashDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            trashDir.mkdirs();
        }
        File legacy = new File(base, "notes.json");
        if (!indexFile.exists() && legacy.exists()) {
            migrateLegacy(legacy);
        }
        loadIndex();
        loadContents();
        loadTrash();
    }

    public static NoteStore get(Context context) {
        if (instance == null) {
            synchronized (NoteStore.class) {
                if (instance == null) {
                    instance = new NoteStore(context);
                }
            }
        }
        return instance;
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public List<Note> notes() {
        return notes;
    }

    public Note find(String id) {
        for (Note n : notes) {
            if (n.id.equals(id)) {
                return n;
            }
        }
        return null;
    }

    public Note create() {
        return create(0, "");
    }

    /** 按类型与分类新建：写作与笔记各自独立。 */
    public Note create(int kind, String category) {
        Note n = new Note();
        n.id = UUID.randomUUID().toString();
        n.kind = kind;
        n.category = category == null ? "" : category;
        n.createdAt = System.currentTimeMillis();
        n.updatedAt = n.createdAt;
        notes.add(0, n);
        saveNow();
        return n;
    }

    /** 复制到另一类：只复制标题、正文与右栏，目标侧归入未分类。 */
    public Note copyTo(Note src, int kind) {
        Note n = new Note();
        n.id = UUID.randomUUID().toString();
        n.title = src.title == null ? "" : src.title;
        n.body = src.body == null ? "" : src.body;
        n.draft = src.draft == null ? "" : src.draft;
        n.dual = src.dual;
        n.kind = kind;
        n.category = "";
        n.createdAt = System.currentTimeMillis();
        n.updatedAt = n.createdAt;
        notes.add(0, n);
        saveNow();
        return n;
    }

    /** 删除：先把内容挪进回收箱，设置里可恢复。 */
    public void delete(String id) {
        for (int i = 0; i < notes.size(); i++) {
            Note n = notes.get(i);
            if (n.id.equals(id)) {
                notes.remove(i);
                try {
                    writeFile(trashFile(n.id), mergedText(n));
                } catch (Exception ignored) {
                }
                trashed.add(0, n);
                //noinspection ResultOfMethodCallIgnored
                contentFile(n.id).delete();
                saveTrashIndex();
                saveNow();
                return;
            }
        }
    }

    public List<Note> trash() {
        return trashed;
    }

    /** 从回收箱恢复：内容读回后放回列表最前。 */
    public void restoreFromTrash(String id) {
        for (int i = 0; i < trashed.size(); i++) {
            Note n = trashed.get(i);
            if (n.id.equals(id)) {
                trashed.remove(i);
                File f = trashFile(id);
                if (f.exists()) {
                    applyContent(n, readText(f));
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
                n.updatedAt = System.currentTimeMillis();
                notes.add(0, n);
                saveTrashIndex();
                saveNow();
                return;
            }
        }
    }

    /** 彻底删除回收箱里的某一篇。 */
    public void purgeTrash(String id) {
        for (int i = 0; i < trashed.size(); i++) {
            if (trashed.get(i).id.equals(id)) {
                trashed.remove(i);
                //noinspection ResultOfMethodCallIgnored
                trashFile(id).delete();
                saveTrashIndex();
                return;
            }
        }
    }

    public void emptyTrash() {
        for (Note n : trashed) {
            //noinspection ResultOfMethodCallIgnored
            trashFile(n.id).delete();
        }
        trashed.clear();
        saveTrashIndex();
    }

    /** 回收箱内容也一起备份到云盘（远端 trash 子目录），按类型分开。 */
    public List<Imported> trashSnapshot(int kind) {
        ArrayList<Imported> out = new ArrayList<>();
        for (Note n : trashed) {
            if (n.kind != kind) {
                continue;
            }
            Imported im = new Imported();
            im.id = n.id;
            im.title = n.title == null ? "" : n.title;
            File f = trashFile(n.id);
            im.content = f.exists() ? readText(f) : mergedText(n);
            im.updatedAt = n.updatedAt;
            out.add(im);
        }
        return out;
    }

    /** 内容变化：更新时间并安排防抖保存。 */
    public void touch(Note n) {
        n.updatedAt = System.currentTimeMillis();
        handler.removeCallbacks(saveTask);
        handler.postDelayed(saveTask, 350);
    }

    /** 把最近编辑的笔记提到列表最前。 */
    public void promote(Note n) {
        if (notes.remove(n)) {
            notes.add(0, n);
        }
    }

    public static String mergedText(Note n) {
        String body = n.body == null ? "" : n.body;
        String draft = n.draft == null ? "" : n.draft;
        // 右栏为空时保持纯单列文本，避免多出分隔行
        if (draft.isEmpty()) {
            return body;
        }
        return body + DUAL_MARKER + draft;
    }

    /** 打开时按标记还原左栏/右栏。 */
    public static void applyContent(Note n, String text) {
        String t = text == null ? "" : text;
        int idx = t.indexOf(DUAL_MARKER);
        if (idx >= 0) {
            n.body = t.substring(0, idx);
            n.draft = t.substring(idx + DUAL_MARKER.length());
        } else {
            n.body = t;
            n.draft = "";
        }
    }

    public void saveNow() {
        handler.removeCallbacks(saveTask);
        try {
            for (Note n : notes) {
                writeFile(contentFile(n.id), mergedText(n));
            }
            writeFile(indexFile, buildIndexJson());
        } catch (Exception ignored) {
        }
        if (listener != null) {
            listener.onSaved();
        }
    }

    /** 导出给云盘：内容为合并后的完整文本。空笔记跳过；按类型分开备份。 */
    public List<Imported> snapshot(int kind) {
        ArrayList<Imported> out = new ArrayList<>();
        for (Note n : notes) {
            if (n.kind != kind) {
                continue;
            }
            String content = mergedText(n);
            boolean blank = content.trim().isEmpty()
                    && (n.title == null || n.title.trim().isEmpty());
            if (blank) {
                continue;
            }
            Imported im = new Imported();
            im.id = n.id;
            im.title = n.title == null ? "" : n.title;
            im.content = content;
            im.updatedAt = n.updatedAt;
            out.add(im);
        }
        return out;
    }

    /** 从云盘 txt 覆盖恢复指定类型（笔记 / 创作互不影响）。 */
    public int importTxt(List<Imported> list, int kind) {
        if (list == null) {
            return -1;
        }
        clearKind(kind);
        for (Imported im : list) {
            Note n = new Note();
            n.id = UUID.randomUUID().toString();
            n.title = im.title == null ? "" : im.title;
            applyContent(n, im.content == null ? "" : im.content);
            n.kind = kind;
            n.createdAt = im.updatedAt > 0 ? im.updatedAt : System.currentTimeMillis();
            n.updatedAt = n.createdAt;
            notes.add(n);
        }
        sortByTime();
        saveNow();
        return list.size();
    }

    /** 兼容旧版 JSON 备份覆盖恢复。 */
    public int importJson(String json) {
        try {
            JSONObject root = new JSONObject(json);
            JSONArray arr = root.optJSONArray("notes");
            if (arr == null) {
                return -1;
            }
            clearAll();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                Note n = new Note();
                n.id = UUID.randomUUID().toString();
                n.title = o.optString("title", "");
                n.body = o.optString("body", "");
                n.draft = o.optString("draft", "");
                n.createdAt = o.optLong("createdAt", System.currentTimeMillis());
                n.updatedAt = o.optLong("updatedAt", n.createdAt);
                notes.add(n);
            }
            sortByTime();
            saveNow();
            return notes.size();
        } catch (Exception e) {
            return -1;
        }
    }

    // ---------- 内部 ----------

    private File contentFile(String id) {
        return new File(dir, id + ".txt");
    }

    private File trashFile(String id) {
        return new File(trashDir, id + ".txt");
    }

    private void saveTrashIndex() {
        JSONObject root = new JSONObject();
        try {
            JSONArray arr = new JSONArray();
            for (Note n : trashed) {
                JSONObject o = new JSONObject();
                o.put("id", n.id);
                o.put("title", n.title);
                o.put("dual", n.dual);
                o.put("kind", n.kind);
                o.put("category", n.category);
                o.put("avatar", n.avatar);
                o.put("publishAt", n.publishAt);
                o.put("createdAt", n.createdAt);
                o.put("updatedAt", n.updatedAt);
                arr.put(o);
            }
            root.put("notes", arr);
            writeFile(trashIndexFile, root.toString());
        } catch (Exception ignored) {
        }
    }

    private void loadTrash() {
        if (!trashIndexFile.exists()) {
            return;
        }
        try {
            JSONArray arr = new JSONObject(readText(trashIndexFile)).optJSONArray("notes");
            if (arr == null) {
                return;
            }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                Note n = new Note();
                n.id = o.optString("id", "");
                if (n.id.isEmpty()) {
                    continue;
                }
                n.title = o.optString("title", "");
                n.dual = o.optBoolean("dual", false);
                n.kind = o.optInt("kind", 0);
                n.category = o.optString("category", "");
                n.avatar = o.optString("avatar", "");
                n.publishAt = o.optLong("publishAt", 0L);
                n.createdAt = o.optLong("createdAt", System.currentTimeMillis());
                n.updatedAt = o.optLong("updatedAt", n.createdAt);
                trashed.add(n);
            }
            Collections.sort(trashed, (a, b) -> Long.compare(b.updatedAt, a.updatedAt));
        } catch (Exception ignored) {
        }
    }

    private void clearAll() {
        notes.clear();
        File[] files = dir.listFiles((d, name) -> name.endsWith(".txt"));
        if (files != null) {
            for (File f : files) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    /** 只清空某一类（笔记 / 创作），另一类保持原样。 */
    private void clearKind(int kind) {
        for (int i = notes.size() - 1; i >= 0; i--) {
            Note n = notes.get(i);
            if (n.kind == kind) {
                notes.remove(i);
                //noinspection ResultOfMethodCallIgnored
                contentFile(n.id).delete();
            }
        }
    }

    private String buildIndexJson() {
        JSONObject root = new JSONObject();
        try {
            root.put("version", 2);
            JSONArray arr = new JSONArray();
            for (Note n : notes) {
                JSONObject o = new JSONObject();
                o.put("id", n.id);
                o.put("title", n.title);
                o.put("dual", n.dual);
                o.put("kind", n.kind);
                o.put("category", n.category);
                o.put("avatar", n.avatar);
                o.put("publishAt", n.publishAt);
                o.put("createdAt", n.createdAt);
                o.put("updatedAt", n.updatedAt);
                arr.put(o);
            }
            root.put("notes", arr);
        } catch (Exception ignored) {
        }
        return root.toString();
    }

    private void loadIndex() {
        if (!indexFile.exists()) {
            return;
        }
        try {
            JSONObject root = new JSONObject(readText(indexFile));
            JSONArray arr = root.optJSONArray("notes");
            if (arr == null) {
                return;
            }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                Note n = new Note();
                n.id = o.optString("id", UUID.randomUUID().toString());
                n.title = o.optString("title", "");
                n.dual = o.optBoolean("dual", false);
                n.kind = o.optInt("kind", 0);
                n.category = o.optString("category", "");
                n.avatar = o.optString("avatar", "");
                n.publishAt = o.optLong("publishAt", 0L);
                n.createdAt = o.optLong("createdAt", System.currentTimeMillis());
                n.updatedAt = o.optLong("updatedAt", n.createdAt);
                notes.add(n);
            }
            sortByTime();
        } catch (Exception ignored) {
        }
    }

    private void loadContents() {
        for (Note n : notes) {
            File f = contentFile(n.id);
            if (f.exists()) {
                applyContent(n, readText(f));
            }
        }
    }

    private void migrateLegacy(File legacy) {
        try {
            JSONObject root = new JSONObject(readText(legacy));
            JSONArray arr = root.optJSONArray("notes");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) {
                        continue;
                    }
                    Note n = new Note();
                    n.id = o.optString("id", UUID.randomUUID().toString());
                    n.title = o.optString("title", "");
                    n.body = o.optString("body", "");
                    n.draft = o.optString("draft", "");
                    n.createdAt = o.optLong("createdAt", System.currentTimeMillis());
                    n.updatedAt = o.optLong("updatedAt", n.createdAt);
                    notes.add(n);
                }
            }
            sortByTime();
            saveNow();
        } catch (Exception ignored) {
        }
        // 迁移完把旧文件改名留底，避免重复迁移
        File bak = new File(legacy.getParentFile(), "notes.json.migrated");
        if (!legacy.renameTo(bak)) {
            //noinspection ResultOfMethodCallIgnored
            legacy.delete();
        }
    }

    private void sortByTime() {
        Collections.sort(notes, (a, b) -> Long.compare(b.updatedAt, a.updatedAt));
    }

    private static String readText(File f) {
        // 不用 java.nio.file.Files：搞机助手 minSdk 24，Files 需要 API 26
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int len;
            while ((len = in.read(buffer)) > 0) {
                out.write(buffer, 0, len);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static void writeFile(File target, String text) throws Exception {
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.flush();
            out.getFD().sync();
        }
        if (target.exists() && !target.delete()) {
            // 继续尝试 rename 覆盖
        }
        if (!tmp.renameTo(target)) {
            try (FileOutputStream out = new FileOutputStream(target)) {
                out.write(text.getBytes(StandardCharsets.UTF_8));
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }
}
