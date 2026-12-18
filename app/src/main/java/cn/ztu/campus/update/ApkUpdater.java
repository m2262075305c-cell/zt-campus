package cn.ztu.campus.update;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.ztu.campus.data.ShareProvider;

/**
 * 应用内下载并安装 APK（1.9.14）。
 *
 * 正常更新不离开 App：下载到私有目录，再通过 FileProvider 交给系统安装器。
 * 下载失败只由界面提供应用内重试，原始异常不直接展示，也不打开外部下载页。
 *
 * 三个必须处理好的点：
 *   1. 私有目录的文件不能直接给安装器（会抛 FileUriExposedException），
 *      必须走 content:// 并授予读权限；
 *   2. Android 8.0+ 需要「安装未知应用」权限，否则安装器直接不弹；
 *   3. 下载必须带校验；失败的 .part 只用于续传，不能交给安装器。
 */
public final class ApkUpdater {

    private static final int CONNECT_TIMEOUT = 12000;
    /** 单次读上限；太长会让「卡住」持续几分钟，25 秒没数据就判定停滞并换源。 */
    private static final int READ_TIMEOUT = 25000;
    /** 连续多久收不到任何字节就判定网络停滞。 */
    private static final long STALL_LIMIT_MS = 45000L;

    /** 可取消句柄：界面点取消后置位，下载循环尽快退出。 */
    public static final class Handle {
        private volatile boolean cancelled;

        public void cancel() {
            cancelled = true;
        }

        boolean isCancelled() {
            return cancelled;
        }
    }
    /** 下载文件放在 cache 下的独立目录，方便失败时整体清理。 */
    private static final String DIR = "update";

    private ApkUpdater() {
    }

    public interface Progress {
        void onProgress(int percent);

        void onReady(File apk);

        void onFailed(String reason);
    }

    /** 后台下载。回调都在主线程。 */
    public static void download(final Context context, final String url, final String version,
                                final long expectedSize, final String expectedSha256,
                                final Progress callback) {
        download(context, url, version, expectedSize, expectedSha256, callback, new Handle());
    }

    public static void download(final Context context, final String url, final String version,
                                final long expectedSize, final String expectedSha256,
                                final Progress callback, final Handle handle) {
        final Context app = context.getApplicationContext();
        final Handler ui = new Handler(Looper.getMainLooper());
        ExecutorService worker = Executors.newSingleThreadExecutor();
        worker.execute(() -> {
            File target = null;
            String error = null;
            try {
                target = fetch(app, url, version, expectedSize, expectedSha256, percent ->
                        ui.post(() -> callback.onProgress(percent)), handle);
            } catch (Throwable exc) {
                error = describe(exc);
            } finally {
                worker.shutdown();
            }
            final File ok = target;
            final String fail = error;
            ui.post(() -> {
                if (ok != null) callback.onReady(ok);
                else callback.onFailed(fail == null ? "未知错误" : fail);
            });
        });
    }

    private static File fetch(Context app, String url, String version,
                              long expectedSize, String expectedSha256,
                              java.util.function.IntConsumer onPercent, Handle handle) throws Exception {
        File dir = new File(app.getCacheDir(), DIR);
        if (!dir.exists() && !dir.mkdirs()) throw new java.io.IOException("无法创建下载目录");
        String safeVersion = version == null ? "latest" : version.replaceAll("[^0-9A-Za-z._-]", "_");
        File out = new File(dir, "ZTCampus-" + safeVersion + ".apk");
        if (out.exists()) out.delete();
        String sha256 = DownloadPolicy.normalizeSha256(expectedSha256);

        List<String> sources = new ArrayList<>();
        sources.add(url);
        if (DownloadPolicy.canUseMirror(url, sha256)) {
            sources.addAll(DownloadPolicy.mirrorUrls(url));
        }
        StringBuilder failures = new StringBuilder();
        for (int source = 0; source < sources.size(); source++) {
            File part = partFile(dir, safeVersion, source);
            for (int attempt = 0; attempt < 2; attempt++) {
                try {
                    if (handle.isCancelled()) throw new java.io.IOException("已取消下载");
                    transfer(sources.get(source), part, expectedSize, onPercent, handle);
                    verify(part, expectedSize, sha256);
                    if (!part.renameTo(out)) throw new java.io.IOException("无法保存更新包");
                    // 另一条线路的残片不再需要；当前版本完成后清掉，失败残片则保留续传。
                    for (int i = 0; i < sources.size(); i++) {
                        if (i == source) continue;
                        partFile(dir, safeVersion, i).delete();
                    }
                    return out;
                } catch (Exception failure) {
                    if (failures.length() > 0) failures.append("；");
                    failures.append(source == 0 ? "官方源" : "镜像" + source)
                            .append(' ').append(attempt + 1).append("：")
                            .append(describe(failure));
                }
            }
        }
        throw new java.io.IOException(failures.length() == 0
                ? "下载失败" : failures.toString());
    }

    private static File partFile(File dir, String safeVersion, int source) {
        String suffix = source == 0 ? ".direct.part"
                : source == 1 ? ".mirror.part" : ".mirror" + source + ".part";
        return new File(dir, "ZTCampus-" + safeVersion + suffix);
    }

    /** 单个来源的断点续传；网络中断保留 .part，下一次从已下载字节继续。 */
    private static void transfer(String url, File part, long expectedSize,
                                 java.util.function.IntConsumer onPercent, Handle handle) throws Exception {
        long existing = part.exists() ? part.length() : 0L;
        if (expectedSize > 0 && existing > expectedSize) {
            part.delete();
            existing = 0L;
        }
        if (expectedSize > 0 && existing == expectedSize) return;

        HttpURLConnection conn = null;
        InputStream in = null;
        FileOutputStream fos = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(CONNECT_TIMEOUT);
            conn.setReadTimeout(READ_TIMEOUT);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "ZTCampus-Updater");
            conn.setRequestProperty("Accept", "application/octet-stream");
            conn.setRequestProperty("Accept-Encoding", "identity");
            if (existing > 0) conn.setRequestProperty("Range", "bytes=" + existing + "-");
            int code = conn.getResponseCode();
            if (code == 416 && expectedSize > 0 && existing == expectedSize) return;
            if (code != 200 && code != 206) throw new java.io.IOException("服务器返回 " + code);
            if (!"https".equalsIgnoreCase(conn.getURL().getProtocol())) {
                throw new java.io.IOException("下载跳转到了非加密连接");
            }

            // 服务端忽略 Range 并返回 200 时从头写；只有 206 才能追加。
            boolean append = existing > 0 && code == 206;
            if (append) {
                String contentRange = conn.getHeaderField("Content-Range");
                if (contentRange == null
                        || !contentRange.startsWith("bytes " + existing + "-")) {
                    throw new java.io.IOException("服务器返回了不匹配的断点位置");
                }
            }
            long offset = append ? existing : 0L;
            long total = expectedSize > 0 ? expectedSize
                    : conn.getContentLengthLong() > 0 ? conn.getContentLengthLong() + offset : 0L;
            in = conn.getInputStream();
            fos = new FileOutputStream(part, append);
            byte[] buf = new byte[8192];
            long done = offset;
            int n;
            int lastPercent = -1;
            long lastDataAt = System.currentTimeMillis();
            while ((n = in.read(buf)) > 0) {
                if (handle.isCancelled()) throw new java.io.IOException("已取消下载");
                lastDataAt = System.currentTimeMillis();
                fos.write(buf, 0, n);
                done += n;
                if (total > 0) {
                    int percent = (int) Math.min(100, done * 100L / total);
                    if (percent != lastPercent) {
                        lastPercent = percent;
                        if (onPercent != null) onPercent.accept(percent);
                    }
                }
                if (System.currentTimeMillis() - lastDataAt > STALL_LIMIT_MS) {
                    throw new java.io.IOException("网络停滞超过 45 秒");
                }
            }
            fos.flush();
            if (expectedSize > 0 && part.length() != expectedSize) {
                throw new java.io.IOException("下载内容不完整，已保留 " + part.length()
                        + "/" + expectedSize + " 字节");
            }
        } finally {
            closeQuietly(fos);
            closeQuietly(in);
            if (conn != null) conn.disconnect();
        }
    }

    /** 镜像和官方源使用同一份发布摘要；哈希不符的文件绝不能进入安装器。 */
    private static void verify(File apk, long expectedSize, String expectedSha256) throws Exception {
        if (apk.length() < 100 * 1024) {
            apk.delete();
            throw new java.io.IOException("下载内容不是有效的 APK");
        }
        if (expectedSize > 0 && apk.length() != expectedSize) {
            if (apk.length() > expectedSize) apk.delete();
            throw new java.io.IOException("APK 大小校验失败");
        }
        if (!expectedSha256.isEmpty()) {
            String actual = sha256(apk);
            if (!expectedSha256.equals(actual)) {
                apk.delete();
                throw new java.io.IOException("APK 的 SHA-256 校验失败");
            }
        }
    }

    private static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        InputStream in = new java.io.FileInputStream(file);
        try {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) digest.update(buf, 0, n);
        } finally {
            in.close();
        }
        StringBuilder hex = new StringBuilder(64);
        for (byte b : digest.digest()) hex.append(String.format("%02x", b & 0xFF));
        return hex.toString();
    }

    private static void closeQuietly(java.io.Closeable c) {
        if (c == null) return;
        try { c.close(); } catch (Exception ignored) { }
    }

    private static String describe(Throwable exc) {
        if (exc instanceof java.net.SocketTimeoutException) {
            return "网络读取超时，已保留下载进度";
        }
        if (exc instanceof java.net.UnknownHostException) {
            return "域名解析失败，请检查网络";
        }
        String msg = exc.getMessage();
        if (msg == null || msg.isEmpty()) return exc.getClass().getSimpleName();
        return msg;
    }

    // ───────────────────────── 安装 ─────────────────────────

    /**
     * 调起系统安装器。没有「安装未知应用」权限时，先跳系统设置页让用户开启。
     */
    public static void install(Activity activity, File apk) {
        if (apk == null || !apk.exists()) {
            android.widget.Toast.makeText(activity, "更新包不存在，请重新下载",
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        // Android 8.0+：没有这个权限时安装器根本不会弹，必须先引导。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !activity.getPackageManager().canRequestPackageInstalls()) {
            new android.app.AlertDialog.Builder(activity)
                    .setTitle("需要允许安装应用")
                    .setMessage("安装更新需要开启「安装未知应用」权限。\n\n"
                            + "点击「去设置」后找到「昭院通」，打开开关，返回即可继续安装。")
                    .setPositiveButton("去设置", (d, w) -> {
                        try {
                            Intent intent = new Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + activity.getPackageName()));
                            activity.startActivity(intent);
                        } catch (Exception exc) {
                            // 少数 ROM 没有这个页面，退到应用详情页。
                            try {
                                activity.startActivity(new Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:" + activity.getPackageName())));
                            } catch (Exception ignored) { }
                        }
                    })
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }

        try {
            // 私有目录必须走 FileProvider，否则 7.0+ 抛 FileUriExposedException。
            Uri uri = ShareProvider.uriFor(activity, apk);
            if (uri == null) {
                android.widget.Toast.makeText(activity, "无法准备安装文件",
                        android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
        } catch (Exception exc) {
            android.widget.Toast.makeText(activity,
                    "无法启动安装程序：" + describe(exc),
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }
}
