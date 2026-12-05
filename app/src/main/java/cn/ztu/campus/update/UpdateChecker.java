package cn.ztu.campus.update;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.ztu.campus.BuildConfig;
import cn.ztu.campus.data.LocalStore;

/**
 * 版本更新检查（1.9.14）。
 *
 * 数据源是 GitHub Releases API：`/repos/{owner}/{repo}/releases/latest`。
 * 只读公开仓库，不需要 Token，也没有任何自有服务器——这是给个人项目用的最省事方案。
 *
 * 判定规则：
 *   远端 tag_name 形如 `v1.9.14` → 解析成 versionName，与 BuildConfig.VERSION_NAME 比对。
 *   不能只比字符串：`1.9.9` 与 `1.9.10` 按字典序会得出错误结论。
 *   所以拆成数字数组逐段比较，段数不同时短的补 0。
 *
 * 自动检查时网络失败静默忽略；手动检查通过 error 给出真实原因，
 * 不能把 404、断网或更新模块未配置误报成「已是最新版本」。
 */
public final class UpdateChecker {

    /**
     * 仓库坐标来自 BuildConfig（见 app/build.gradle 的 UPDATE_OWNER / UPDATE_REPO）。
     * 仍是占位符时更新检查整体禁用——不会请求任何网络，也不会误导用户。
     */
    private static final String OWNER = BuildConfig.UPDATE_OWNER;
    private static final String REPO = BuildConfig.UPDATE_REPO;
    private static final boolean ENABLED = !"YOUR_GITHUB_NAME".equals(OWNER) && !OWNER.isEmpty();

    private static final String API = "https://api.github.com/repos/" + OWNER + "/" + REPO + "/releases/latest";
    private static final int CONNECT_TIMEOUT = 12000;
    private static final int READ_TIMEOUT = 15000;
    /** 两次检查的最小间隔：一天。避免每次冷启动都打 GitHub。 */
    private static final long CHECK_TTL_MS = 24L * 60L * 60L * 1000L;
    private static final String KEY_LAST_CHECK = "update_last_check";
    private static final String KEY_SKIP_VERSION = "update_skip_version";

    private UpdateChecker() {
    }

    /** 检查结果。remoteVersion 为空表示「没有可用的新版信息」。 */
    public static final class Info {
        public final String version;
        public final String notes;
        public final String downloadUrl;
        public final String pageUrl;
        public final long downloadSize;
        public final String downloadSha256;

        Info(String version, String notes, String downloadUrl, String pageUrl,
             long downloadSize, String downloadSha256) {
            this.version = version;
            this.notes = notes;
            this.downloadUrl = downloadUrl;
            this.pageUrl = pageUrl;
            this.downloadSize = downloadSize;
            this.downloadSha256 = downloadSha256;
        }
    }

    /** 回调在主线程执行；没有新版时 info=null 且 error 为空，失败时 error 非空。 */
    public interface Callback {
        void onResult(Info info, String error);
    }

    /**
     * 后台检查是否有新版。force=true 时忽略 24 小时节流（用户在「关于」里手动点检查）。
     */
    public static void check(final Context context, final boolean force, final Callback callback) {
        final Context app = context.getApplicationContext();
        final LocalStore store = new LocalStore(app);
        final Handler ui = new Handler(Looper.getMainLooper());

        if (!ENABLED) {
            // 未配置仓库：直接返回，不发任何请求；手动检查需要知道真实原因。
            if (callback != null) ui.post(() -> callback.onResult(null, "未配置更新仓库"));
            return;
        }

        if (!force) {
            long last = parseLong(store.getString(KEY_LAST_CHECK, "0"));
            if (System.currentTimeMillis() - last < CHECK_TTL_MS) {
                // 节流期内直接返回，避免冷启动多打一次网络。
                if (callback != null) ui.post(() -> callback.onResult(null, ""));
                return;
            }
        }

        ExecutorService worker = Executors.newSingleThreadExecutor();
        worker.execute(() -> {
            Info info = null;
            String error = "";
            try {
                info = fetchWithRetry();
                store.putString(KEY_LAST_CHECK, String.valueOf(System.currentTimeMillis()));
                // 自动检查遵守「以后再说」；用户主动点「检查更新」时必须允许重新查看。
                if (!force && info != null) {
                    String skip = store.getString(KEY_SKIP_VERSION, "");
                    if (skip.equals(info.version)) info = null;
                }
            } catch (Throwable failure) {
                error = friendlyError(failure);
            } finally {
                worker.shutdown();
            }
            final Info result = info;
            final String resultError = error;
            if (callback != null) ui.post(() -> callback.onResult(result, resultError));
        });
    }

    private static String friendlyError(Throwable failure) {
        if (failure instanceof FetchException) return failure.getMessage();
        return "无法连接更新服务，请检查网络后重试";
    }

    /** 已转成可展示、不包含仓库地址和敏感信息的发布服务错误。 */
    private static final class FetchException extends Exception {
        FetchException(String message) {
            super(message);
        }
    }

    /** 记住「这个版本用户不想更新」，下次不再提示同一版。 */
    public static void skipVersion(Context context, String version) {
        if (version == null || version.isEmpty()) return;
        new LocalStore(context.getApplicationContext()).putString(KEY_SKIP_VERSION, version);
    }

    /** 打开下载页（优先直链 APK，没有就跳 Release 页面）。 */
    public static void openDownload(Context context, Info info) {
        if (info == null) return;
        String url = info.downloadUrl != null && !info.downloadUrl.isEmpty()
                ? info.downloadUrl : info.pageUrl;
        if (url == null || url.isEmpty()) return;
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Exception ignored) {
            // 没有浏览器时什么都不做，不要崩。
        }
    }

    // ───────────────────────── 网络 ─────────────────────────

    /** 国内网络偶发超时，网络异常重试一次；404 等业务结果由 fetch 直接抛出，不重复请求。 */
    private static Info fetchWithRetry() throws Exception {
        try {
            return fetch();
        } catch (java.io.IOException first) {
            try {
                return fetch();
            } catch (Exception second) {
                second.addSuppressed(first);
                throw second;
            }
        }
    }

    private static Info fetch() throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(API).openConnection();
            conn.setConnectTimeout(CONNECT_TIMEOUT);
            conn.setReadTimeout(READ_TIMEOUT);
            conn.setRequestMethod("GET");
            // GitHub API 要求带 UA，否则返回 403。
            conn.setRequestProperty("User-Agent", "ZTCampus/" + BuildConfig.VERSION_NAME);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            int status = conn.getResponseCode();
            // /releases/latest 在只有 Tag、Release 为草稿或尚未创建时返回 404。
            if (status == 404) throw new FetchException("还没有已发布的版本");
            if (status != 200) throw new FetchException("更新服务暂时不可用（HTTP " + status + "）");

            String body = readAll(conn.getInputStream());
            JSONObject json = new JSONObject(body);
            String tag = json.optString("tag_name", "");
            String remoteVersion = normalizeVersion(tag);
            if (remoteVersion.isEmpty()) throw new FetchException("发布版本号无法识别");
            if (!isNewer(remoteVersion, BuildConfig.VERSION_NAME)) return null;

            String notes = json.optString("body", "");
            String pageUrl = json.optString("html_url", "");
            JSONObject apk = pickApk(json.optJSONArray("assets"));
            String apkUrl = apk == null ? "" : apk.optString("browser_download_url", "");
            long size = apk == null ? 0L : apk.optLong("size", 0L);
            String sha256 = apk == null ? "" : DownloadPolicy.normalizeSha256(apk.optString("digest", ""));
            return new Info(remoteVersion, notes, apkUrl, pageUrl, size, sha256);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** 从 assets 里找 .apk，保留下载地址、大小和 GitHub 提供的 SHA-256。 */
    private static JSONObject pickApk(JSONArray assets) {
        if (assets == null) return null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.optJSONObject(i);
            if (asset == null) continue;
            String name = asset.optString("name", "");
            if (!name.toLowerCase(java.util.Locale.ROOT).endsWith(".apk")) continue;
            String url = asset.optString("browser_download_url", "");
            if (!url.isEmpty()) return asset;
        }
        return null;
    }

    private static String readAll(InputStream in) throws Exception {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } finally {
            try { in.close(); } catch (Exception ignored) { }
        }
    }

    // ───────────────────────── 版本比较 ─────────────────────────

    // 版本比较已抽到 VersionCompare（零 Android 依赖，可被 selftest 单测覆盖）。
    static boolean isNewer(String a, String b) {
        return VersionCompare.isNewer(a, b);
    }

    static String normalizeVersion(String tag) {
        return VersionCompare.normalize(tag);
    }

    private static long parseLong(String s) {
        try {
            return Long.parseLong(s.trim());
        } catch (Exception ignored) {
            return 0L;
        }
    }
}
