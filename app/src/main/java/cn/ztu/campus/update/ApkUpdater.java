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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.ztu.campus.data.ShareProvider;

/**
 * 应用内下载并安装 APK（1.9.14）。
 *
 * 为什么不用浏览器：用户要求更新过程不离开 App，界面上也不出现仓库地址。
 * 所以这里自己下载到私有目录，再通过 FileProvider 交给系统安装器。
 *
 * 三个必须处理好的点：
 *   1. 私有目录的文件不能直接给安装器（会抛 FileUriExposedException），
 *      必须走 content:// 并授予读权限；
 *   2. Android 8.0+ 需要「安装未知应用」权限，否则安装器直接不弹；
 *   3. 下载必须带校验和失败清理，不能留下半个 APK 让安装器报解析失败。
 */
public final class ApkUpdater {

    private static final int TIMEOUT = 20000;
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
    public static void download(final Context context, final String url,
                                final String version, final Progress callback) {
        final Context app = context.getApplicationContext();
        final Handler ui = new Handler(Looper.getMainLooper());
        ExecutorService worker = Executors.newSingleThreadExecutor();
        worker.execute(() -> {
            File target = null;
            String error = null;
            try {
                target = fetch(app, url, version, percent ->
                        ui.post(() -> callback.onProgress(percent)));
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

    private static File fetch(Context app, String url, String version, java.util.function.IntConsumer onPercent)
            throws Exception {
        File dir = new File(app.getCacheDir(), DIR);
        if (!dir.exists() && !dir.mkdirs()) throw new java.io.IOException("无法创建下载目录");
        // 先清掉旧包，避免磁盘上堆多个版本。
        File[] old = dir.listFiles();
        if (old != null) {
            for (File f : old) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        String safeVersion = version == null ? "latest" : version.replaceAll("[^0-9A-Za-z._-]", "_");
        File out = new File(dir, "ZTCampus-" + safeVersion + ".apk");

        HttpURLConnection conn = null;
        InputStream in = null;
        FileOutputStream fos = null;
        boolean ok = false;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(TIMEOUT);
            conn.setReadTimeout(TIMEOUT);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "ZTCampus-Updater");
            conn.setRequestProperty("Accept", "application/octet-stream");
            int code = conn.getResponseCode();
            if (code != 200) throw new java.io.IOException("服务器返回 " + code);

            long total = conn.getContentLengthLong();
            in = conn.getInputStream();
            fos = new FileOutputStream(out);
            byte[] buf = new byte[8192];
            long done = 0L;
            int n;
            int lastPercent = -1;
            while ((n = in.read(buf)) > 0) {
                fos.write(buf, 0, n);
                done += n;
                if (total > 0) {
                    int percent = (int) (done * 100L / total);
                    if (percent != lastPercent) {
                        lastPercent = percent;
                        if (onPercent != null) onPercent.accept(percent);
                    }
                }
            }
            fos.flush();
            ok = true;
        } finally {
            closeQuietly(fos);
            closeQuietly(in);
            if (conn != null) conn.disconnect();
            // 失败或文件明显不完整（小于 100KB 肯定不是 APK）就删掉，别交给安装器。
            if (!ok || out.length() < 100 * 1024) {
                //noinspection ResultOfMethodCallIgnored
                out.delete();
                if (ok) throw new java.io.IOException("下载内容不完整");
            }
        }
        return out;
    }

    private static void closeQuietly(java.io.Closeable c) {
        if (c == null) return;
        try { c.close(); } catch (Exception ignored) { }
    }

    private static String describe(Throwable exc) {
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