package com.duonote.BigFire.liquidnote;

import com.duonote.BigFire.R;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * WebDAV 云备份：笔记与创作分开存两份（笔记在远端目录根下，创作在「创作」子目录），
 * 各自带 trash 子目录；支持手动/防抖自动同步与从云端恢复。
 */
public final class WebDavBackup {

    public interface Callback {
        void onResult(boolean ok, String message);
    }

    public interface RestoreCallback {
        void onResult(boolean ok, String message,
                      List<NoteStore.Imported> notes, List<NoteStore.Imported> creations);
    }

    public static final String DEFAULT_DIR = "搞机助手笔记";
    /** 创作模式备份到远端目录下的这个子目录，与笔记分开。 */
    public static final String CREATION_DIR = "创作";
    /** 旧版默认目录，读取配置时自动迁移到新默认名。 */
    private static final String LEGACY_DIR = "液态记事本";

    private static final String PREFS = "ln_webdav";
    private static final String KEY_URL = "url";
    private static final String KEY_USER = "user";
    private static final String KEY_PASS = "pass";
    private static final String KEY_DIR = "dir";
    private static final String KEY_AUTO = "auto";
    private static final String KEY_LAST = "last_sync";
    /** 当前使用第几套云端配置（0 / 1），配置 1 沿用旧键名，保证老用户配置不丢。 */
    private static final String KEY_SLOT = "slot";

    private static final String PROPFIND_BODY =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                    + "<d:propfind xmlns:d=\"DAV:\"><d:prop><d:resourcetype/></d:prop></d:propfind>";

    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable pendingTask = this::runPending;
    /** 全进程共用单条网络线程：所有请求串行，避免「打开同步」与「写完同步」并发互相删云端文件。 */
    private static final java.util.concurrent.ExecutorService WORKER =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "webdav-worker");
                t.setDaemon(true);
                return t;
            });
    /** 最近一次同步失败原因，供界面状态行显示（双列笔记本内不弹 Toast）。 */
    private volatile String lastError = "";
    private List<NoteStore.Imported> pending;
    private List<NoteStore.Imported> pendingTrash;
    private List<NoteStore.Imported> pendingCreations;
    private List<NoteStore.Imported> pendingCreationTrash;
    private Runnable syncListener;
    /** 0 = 云端 1（旧配置），1 = 云端 2。 */
    private int slot;

    public WebDavBackup(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        slot = Math.max(0, Math.min(1, prefs.getInt(KEY_SLOT, 0)));
    }

    /** 配置文件键：云端 1 沿用原键名，云端 2 加 _2 后缀。 */
    private String key(String base) {
        return slot == 0 ? base : base + "_2";
    }

    public int slot() {
        return slot;
    }

    public void setSlot(int next) {
        int clean = next == 1 ? 1 : 0;
        if (clean != slot) {
            slot = clean;
            prefs.edit().putInt(KEY_SLOT, clean).apply();
        }
    }

    /** 同步成功后回调（主线程），用于刷新界面状态。 */
    public void setSyncListener(Runnable listener) {
        syncListener = listener;
    }

    public String url() {
        return prefs.getString(key(KEY_URL), "");
    }

    public String user() {
        return prefs.getString(key(KEY_USER), "");
    }

    public String pass() {
        return prefs.getString(key(KEY_PASS), "");
    }

    public String remoteDir() {
        String d = prefs.getString(key(KEY_DIR), DEFAULT_DIR);
        if (d == null || d.trim().isEmpty()) {
            return DEFAULT_DIR;
        }
        String clean = d.trim();
        if (LEGACY_DIR.equals(clean)) {
            // 旧版留存的默认目录名，自动换成新的默认名
            prefs.edit().putString(key(KEY_DIR), DEFAULT_DIR).apply();
            return DEFAULT_DIR;
        }
        return clean;
    }

    public void saveConfig(String url, String user, String pass, String dir) {
        String cleanUrl = url == null ? "" : url.trim();
        while (cleanUrl.endsWith("/")) {
            cleanUrl = cleanUrl.substring(0, cleanUrl.length() - 1);
        }
        String cleanDir = dir == null ? "" : dir.trim();
        if (cleanDir.isEmpty()) {
            cleanDir = DEFAULT_DIR;
        }
        prefs.edit()
                .putString(key(KEY_URL), cleanUrl)
                .putString(key(KEY_USER), user == null ? "" : user.trim())
                .putString(key(KEY_PASS), pass == null ? "" : pass)
                .putString(key(KEY_DIR), cleanDir)
                .apply();
    }

    public boolean hasConfig() {
        return !url().isEmpty();
    }

    public boolean autoEnabled() {
        return prefs.getBoolean(key(KEY_AUTO), true);
    }

    public void setAutoEnabled(boolean enabled) {
        prefs.edit().putBoolean(key(KEY_AUTO), enabled).apply();
    }

    public long lastSync() {
        return prefs.getLong(key(KEY_LAST), 0L);
    }

    /** 最近一次自动/手动同步的失败原因，成功时为空串。 */
    public String lastError() {
        return lastError;
    }

    /** 编辑落盘后调用：防抖上传（笔记与创作分开）。 */
    public void schedule(List<NoteStore.Imported> notes, List<NoteStore.Imported> trash,
                         List<NoteStore.Imported> creations, List<NoteStore.Imported> creationTrash,
                         long delayMs) {
        if (!hasConfig() || !autoEnabled() || notes == null) {
            return;
        }
        pending = notes;
        pendingTrash = trash;
        pendingCreations = creations;
        pendingCreationTrash = creationTrash;
        main.removeCallbacks(pendingTask);
        main.postDelayed(pendingTask, delayMs);
    }

    private void runPending() {
        List<NoteStore.Imported> notes = pending;
        List<NoteStore.Imported> trash = pendingTrash;
        List<NoteStore.Imported> creations = pendingCreations;
        List<NoteStore.Imported> creationTrash = pendingCreationTrash;
        pending = null;
        pendingTrash = null;
        pendingCreations = null;
        pendingCreationTrash = null;
        if (notes == null) {
            return;
        }
        backupNow(notes, trash, creations, creationTrash, null);
    }

    /** 测试连接：能进目录（必要时创建）就算通。 */
    public void test(Callback cb) {
        if (!hasConfig()) {
            cb.onResult(false, "请先填写服务器地址");
            return;
        }
        WORKER.execute(() -> {
            String error = null;
            try {
                ensureDir();
            } catch (Exception e) {
                error = message(e);
            }
            final String err = error;
            main.post(() -> cb.onResult(err == null,
                    err == null ? "连接成功，目录已就绪" : "连接失败：" + err));
        });
    }

    /** 同步笔记/创作 + 各自的回收箱（回收箱传到对应目录下的 trash 子目录）。 */
    public void backupNow(List<NoteStore.Imported> notes, List<NoteStore.Imported> trash,
                          List<NoteStore.Imported> creations, List<NoteStore.Imported> creationTrash,
                          Callback cb) {
        if (!hasConfig()) {
            if (cb != null) {
                cb.onResult(false, "请先在设置里填好 WebDAV 服务器");
            }
            return;
        }
        List<NoteStore.Imported> copy = notes == null ? new ArrayList<>() : new ArrayList<>(notes);
        List<NoteStore.Imported> trashCopy = trash == null ? new ArrayList<>() : new ArrayList<>(trash);
        List<NoteStore.Imported> creationCopy = creations == null
                ? new ArrayList<>() : new ArrayList<>(creations);
        List<NoteStore.Imported> creationTrashCopy = creationTrash == null
                ? new ArrayList<>() : new ArrayList<>(creationTrash);
        WORKER.execute(() -> {
            String error = null;
            try {
                ensureDir();
                String notesBase = dirUrl();
                uploadAll(copy, notesBase);
                uploadTrash(trashCopy, notesBase);
                String creationBase = creationUrl();
                ensureRemoteDir(creationBase);
                uploadAll(creationCopy, creationBase);
                uploadTrash(creationTrashCopy, creationBase);
            } catch (Exception e) {
                error = message(e);
            }
            if (error == null) {
                prefs.edit().putLong(key(KEY_LAST), System.currentTimeMillis()).apply();
                lastError = "";
            } else {
                lastError = error;
            }
            final String err = error;
            final int trashCount = trashCopy.size();
            final int creationTrashCount = creationTrashCopy.size();
            main.post(() -> {
                // 成功与失败都刷新界面状态，失败原因不再被静默吞掉
                if (syncListener != null) {
                    syncListener.run();
                }
                if (cb != null) {
                    String okMsg = "已同步 " + copy.size() + " 篇笔记、" + creationCopy.size() + " 篇创作"
                            + (trashCount > 0 ? "，笔记回收箱 " + trashCount + " 篇" : "")
                            + (creationTrashCount > 0 ? "，创作回收箱 " + creationTrashCount + " 篇" : "");
                    cb.onResult(err == null, err == null ? okMsg : "同步失败：" + err);
                }
            });
        });
    }

    public void restore(RestoreCallback cb) {
        if (!hasConfig()) {
            cb.onResult(false, "请先在设置里填好 WebDAV 服务器", null, null);
            return;
        }
        WORKER.execute(() -> {
            String error = null;
            List<NoteStore.Imported> notes = new ArrayList<>();
            List<NoteStore.Imported> creations = new ArrayList<>();
            try {
                notes = readTxt(listTxt(dirUrl()));
                try {
                    // 旧备份里可能还没有「创作」目录，读不到就当空
                    creations = readTxt(listTxt(creationUrl()));
                } catch (Exception ignored) {
                }
                if (notes.isEmpty() && creations.isEmpty()) {
                    error = "云端目录里没有 txt 备份";
                }
            } catch (Exception e) {
                error = message(e);
            }
            final String err = error;
            final List<NoteStore.Imported> resultNotes = notes;
            final List<NoteStore.Imported> resultCreations = creations;
            main.post(() -> {
                if (err != null) {
                    cb.onResult(false, err, null, null);
                } else {
                    cb.onResult(true, "读取成功", resultNotes, resultCreations);
                }
            });
        });
    }

    private List<NoteStore.Imported> readTxt(Map<String, String> files) throws Exception {
        List<NoteStore.Imported> out = new ArrayList<>();
        for (Map.Entry<String, String> e : files.entrySet()) {
            NoteStore.Imported im = new NoteStore.Imported();
            im.title = titleFromName(e.getKey());
            im.content = get(e.getValue());
            im.updatedAt = System.currentTimeMillis();
            out.add(im);
        }
        return out;
    }

    // ---------- 上传 ----------

    private void uploadAll(List<NoteStore.Imported> notes, String base) throws Exception {
        Set<String> expected = new HashSet<>();
        for (NoteStore.Imported n : notes) {
            String name = fileName(n);
            expected.add(name);
            put(base + "/" + encodeSegment(name),
                    (n.content == null ? "" : n.content).getBytes(StandardCharsets.UTF_8));
        }
        // 清掉改名后残留的旧 txt；列目录失败只跳过清理，不让一次 PROPFIND 拖垮整次同步
        try {
            for (Map.Entry<String, String> e : listTxt(base).entrySet()) {
                if (!expected.contains(e.getKey())) {
                    delete(e.getValue());
                }
            }
        } catch (Exception ignored) {
        }
    }

    /** 回收箱上传到 baseDir/trash 子目录，文件名与笔记一致；已彻底删除的同步清理云端。 */
    private void uploadTrash(List<NoteStore.Imported> trash, String baseDir) throws Exception {
        if (trash == null) {
            return;
        }
        String base = baseDir + "/trash";
        ensureRemoteDir(base);
        Set<String> expected = new HashSet<>();
        for (NoteStore.Imported n : trash) {
            String name = fileName(n);
            expected.add(name);
            put(base + "/" + encodeSegment(name),
                    (n.content == null ? "" : n.content).getBytes(StandardCharsets.UTF_8));
        }
        // 本机彻底删除/清空的，云端也删掉；个别服务器不支持列目录时忽略即可
        try {
            for (Map.Entry<String, String> e : listTxt(base).entrySet()) {
                if (!expected.contains(e.getKey())) {
                    delete(e.getValue());
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void ensureRemoteDir(String fullUrl) throws Exception {
        int[] code = new int[1];
        http("MKCOL", fullUrl, null, null, null, code);
        if (code[0] / 100 != 2 && code[0] != 405 && code[0] != 301) {
            throw new IOException("无法创建目录（HTTP " + code[0] + "）");
        }
    }

    private void ensureDir() throws Exception {
        String root = url();
        String[] segs = remoteDir().split("/");
        StringBuilder path = new StringBuilder(root);
        for (String seg : segs) {
            String s = seg.trim();
            if (s.isEmpty()) {
                continue;
            }
            path.append('/').append(encodeSegment(s));
            int[] code = new int[1];
            http("MKCOL", path.toString(), null, null, null, code);
            if (code[0] / 100 != 2 && code[0] != 405 && code[0] != 301) {
                throw new IOException("无法创建目录（HTTP " + code[0] + "），请检查地址与账号");
            }
        }
    }

    /** 列出远端目录下的 txt：文件名 -> 完整下载地址。 */
    private Map<String, String> listTxt(String base) throws Exception {
        byte[] body = PROPFIND_BODY.getBytes(StandardCharsets.UTF_8);
        int[] code = new int[1];
        String xml = http("PROPFIND", base, body, "application/xml; charset=utf-8", "1", code);
        if (code[0] / 100 != 2) {
            throw new IOException("读取目录失败（HTTP " + code[0] + "）");
        }
        Map<String, String> out = new LinkedHashMap<>();
        Matcher m = Pattern.compile("(?i)<[a-z0-9]*:?href[^>]*>([^<]+)</").matcher(xml);
        while (m.find()) {
            String href = m.group(1).trim();
            String name = URLDecoder.decode(href, StandardCharsets.UTF_8.name());
            int slash = name.lastIndexOf('/');
            if (slash >= 0) {
                name = name.substring(slash + 1);
            }
            if (name.toLowerCase(Locale.ROOT).endsWith(".txt")) {
                out.put(name, absolute(href));
            }
        }
        return out;
    }

    private void put(String url, byte[] data) throws Exception {
        int[] code = new int[1];
        http("PUT", url, data, "text/plain; charset=utf-8", null, code);
        if (code[0] / 100 != 2) {
            throw new IOException("上传失败（HTTP " + code[0] + "）");
        }
    }

    private void delete(String url) {
        try {
            http("DELETE", url, null, null, null, new int[1]);
        } catch (Exception ignored) {
        }
    }

    private String get(String url) throws Exception {
        int[] code = new int[1];
        String text = http("GET", url, null, null, null, code);
        if (code[0] / 100 != 2) {
            throw new IOException("下载失败（HTTP " + code[0] + "）");
        }
        return text;
    }

    private String dirUrl() {
        String dir = remoteDir();
        StringBuilder sb = new StringBuilder(url());
        for (String seg : dir.split("/")) {
            String s = seg.trim();
            if (!s.isEmpty()) {
                sb.append('/').append(encodeSegment(s));
            }
        }
        return sb.toString();
    }

    /** 创作的远端目录：配置目录下的「创作」子目录。 */
    private String creationUrl() {
        return dirUrl() + "/" + encodeSegment(CREATION_DIR);
    }

    // ---------- HTTP（裸 Socket 实现，绕过 HttpURLConnection 对 MKCOL/PROPFIND 的方法白名单） ----------

    /** 包装层：3xx 跟随重定向，瞬时网络错误 / 5xx 自动重试一次。 */
    private String http(String method, String url, byte[] body, String contentType,
                        String depth, int[] codeOut) throws Exception {
        Exception last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                return httpWithRedirect(method, url, body, contentType, depth, codeOut);
            } catch (java.io.IOException e) {
                last = e;
                if (attempt == 0) {
                    try {
                        Thread.sleep(500);
                    } catch (InterruptedException ignored) {
                    }
                }
            }
        }
        throw last == null ? new java.io.IOException("网络请求失败") : last;
    }

    /** 坚果云等服务器会把不带斜杠的目录 URL 重定向到带斜杠地址，必须跟随后再判断结果。 */
    private String httpWithRedirect(String method, String url, byte[] body, String contentType,
                                    String depth, int[] codeOut) throws Exception {
        String current = url;
        for (int hop = 0; hop < 4; hop++) {
            String[] location = new String[1];
            String res = httpOnce(method, current, body, contentType, depth, codeOut, location);
            int code = codeOut[0];
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                if (location[0] == null || location[0].trim().isEmpty()) {
                    return res;
                }
                current = resolveLocation(current, location[0].trim());
                continue;
            }
            if (code >= 500 || code == 0) {
                throw new java.io.IOException("服务器响应异常（HTTP " + code + "）");
            }
            return res;
        }
        throw new java.io.IOException("重定向次数过多");
    }

    /** 把 Location 补成完整 URL：绝对地址直接用，相对地址拼到当前地址所在目录。 */
    private static String resolveLocation(String base, String loc) throws Exception {
        if (loc.toLowerCase(Locale.ROOT).startsWith("http")) {
            return loc;
        }
        URL b = new URL(base);
        String authority = b.getProtocol() + "://" + b.getHost()
                + (b.getPort() < 0 ? "" : ":" + b.getPort());
        if (loc.startsWith("/")) {
            return authority + loc;
        }
        String path = b.getPath();
        int slash = path.lastIndexOf('/');
        String parent = slash >= 0 ? path.substring(0, slash + 1) : "/";
        return new URL(authority + parent + loc).toString();
    }

    private String httpOnce(String method, String url, byte[] body, String contentType,
                            String depth, int[] codeOut, String[] locationOut) throws Exception {
        URL u = new URL(url);
        boolean tls = "https".equalsIgnoreCase(u.getProtocol());
        int port = u.getPort() > 0 ? u.getPort() : (tls ? 443 : 80);
        Socket raw = new Socket();
        raw.connect(new InetSocketAddress(u.getHost(), port), 15000);
        raw.setSoTimeout(30000);
        Socket socket = raw;
        if (tls) {
            SSLSocket ssl = (SSLSocket) sslFactory().createSocket(raw, u.getHost(), port, true);
            ssl.startHandshake();
            socket = ssl;
        }
        try {
            StringBuilder head = new StringBuilder();
            head.append(method).append(' ').append(u.getFile()).append(" HTTP/1.1\r\n");
            head.append("Host: ").append(u.getHost()).append("\r\n");
            head.append("Connection: close\r\n");
            head.append("Accept: */*\r\n");
            head.append("User-Agent: LiquidNote/1.0\r\n");
            if (!user().isEmpty()) {
                String token = user() + ":" + pass();
                head.append("Authorization: Basic ")
                        .append(Base64.encodeToString(token.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP))
                        .append("\r\n");
            }
            if (depth != null) {
                head.append("Depth: ").append(depth).append("\r\n");
            }
            int len = body == null ? 0 : body.length;
            if (body != null && contentType != null) {
                head.append("Content-Type: ").append(contentType).append("\r\n");
            }
            if ("PUT".equals(method) || "PROPFIND".equals(method) || "MKCOL".equals(method)) {
                head.append("Content-Length: ").append(len).append("\r\n");
            }
            head.append("\r\n");

            OutputStream out = socket.getOutputStream();
            out.write(head.toString().getBytes(StandardCharsets.UTF_8));
            if (body != null) {
                out.write(body);
            }
            out.flush();

            InputStream in = socket.getInputStream();
            // 读状态行 + 响应头（直到空行）
            ByteArrayOutputStream hb = new ByteArrayOutputStream();
            int p3 = 0, p2 = 0, p1 = 0, cur;
            while ((cur = in.read()) != -1) {
                hb.write(cur);
                if (p3 == '\r' && p2 == '\n' && p1 == '\r' && cur == '\n') {
                    break;
                }
                p3 = p2;
                p2 = p1;
                p1 = cur;
            }
            String[] lines = new String(hb.toByteArray(), StandardCharsets.UTF_8).split("\r\n");
            int code = 0;
            if (lines.length > 0) {
                String[] parts = lines[0].split(" ");
                if (parts.length > 1) {
                    try {
                        code = Integer.parseInt(parts[1].trim());
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            codeOut[0] = code;

            boolean chunked = false;
            long contentLength = -1;
            for (int i = 1; i < lines.length; i++) {
                int colon = lines[i].indexOf(':');
                if (colon <= 0) {
                    continue;
                }
                String name = lines[i].substring(0, colon).trim().toLowerCase(Locale.ROOT);
                String value = lines[i].substring(colon + 1).trim();
                if ("transfer-encoding".equals(name) && value.toLowerCase(Locale.ROOT).contains("chunked")) {
                    chunked = true;
                } else if ("content-length".equals(name)) {
                    try {
                        contentLength = Long.parseLong(value);
                    } catch (NumberFormatException ignored) {
                    }
                } else if ("location".equals(name) && locationOut != null) {
                    locationOut[0] = value;
                }
            }

            ByteArrayOutputStream bb = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            if (chunked) {
                while (true) {
                    String sizeLine = readLine(in);
                    if (sizeLine == null) {
                        break;
                    }
                    int semi = sizeLine.indexOf(';');
                    String hex = (semi >= 0 ? sizeLine.substring(0, semi) : sizeLine).trim();
                    int size;
                    try {
                        size = Integer.parseInt(hex, 16);
                    } catch (NumberFormatException e) {
                        break;
                    }
                    if (size <= 0) {
                        break;
                    }
                    int remaining = size;
                    while (remaining > 0) {
                        int n = in.read(buf, 0, Math.min(buf.length, remaining));
                        if (n < 0) {
                            break;
                        }
                        bb.write(buf, 0, n);
                        remaining -= n;
                    }
                    readLine(in);
                }
            } else if (contentLength >= 0) {
                long remaining = contentLength;
                while (remaining > 0) {
                    int n = in.read(buf, 0, (int) Math.min(buf.length, remaining));
                    if (n < 0) {
                        break;
                    }
                    bb.write(buf, 0, n);
                    remaining -= n;
                }
            } else {
                int n;
                while ((n = in.read(buf)) > 0) {
                    bb.write(buf, 0, n);
                }
            }
            return new String(bb.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            try {
                socket.close();
            } catch (Exception ignored) {
            }
            if (raw != socket) {
                try {
                    raw.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') {
                break;
            }
            if (c != '\r') {
                bos.write(c);
            }
        }
        if (c == -1 && bos.size() == 0) {
            return null;
        }
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    /** 把 PROPFIND 返回的相对 href 补成完整地址。 */
    private String absolute(String href) throws Exception {
        if (href.toLowerCase(Locale.ROOT).startsWith("http")) {
            return href;
        }
        URL base = new URL(url());
        String port = base.getPort() < 0 ? "" : ":" + base.getPort();
        String path = href.startsWith("/") ? href : "/" + href;
        return base.getProtocol() + "://" + base.getHost() + port + path;
    }

    private static String encodeSegment(String s) {
        try {
            return URLEncoder.encode(s, StandardCharsets.UTF_8.name()).replace("+", "%20");
        } catch (Exception e) {
            return s;
        }
    }

    private static String fileName(NoteStore.Imported n) {
        String raw = n.title == null ? "" : n.title.trim();
        if (raw.isEmpty()) {
            raw = "无标题";
        }
        raw = raw.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", "_").trim();
        if (raw.length() > 20) {
            raw = raw.substring(0, 20);
        }
        String idPart = n.id == null ? "" : n.id.replace("-", "");
        if (idPart.length() > 8) {
            idPart = idPart.substring(0, 8);
        }
        if (idPart.isEmpty()) {
            idPart = "note";
        }
        return raw + "__" + idPart + ".txt";
    }

    private static String titleFromName(String name) {
        String base = name;
        int dot = base.lastIndexOf('.');
        if (dot > 0) {
            base = base.substring(0, dot);
        }
        int sep = base.lastIndexOf("__");
        if (sep > 0) {
            base = base.substring(0, sep);
        }
        return base.trim();
    }

    private static String message(Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    /** 个人 NAS/自建服务常用自签证书，这里放行，避免连不上。 */
    private static SSLSocketFactory sslFactory() throws Exception {
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, new TrustManager[]{new X509TrustManager() {
            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType) {
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType) {
            }

            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }
        }}, new java.security.SecureRandom());
        return ctx.getSocketFactory();
    }
}
