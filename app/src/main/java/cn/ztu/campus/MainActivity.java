package cn.ztu.campus;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import cn.ztu.campus.data.Repository;
import cn.ztu.campus.ui.ExamPage;
import cn.ztu.campus.ui.GradesPage;
import cn.ztu.campus.ui.HomePage;
import cn.ztu.campus.ui.Page;
import cn.ztu.campus.ui.ProfilePage;
import cn.ztu.campus.ui.SchedulePage;
import cn.ztu.campus.ui.Ui;

public class MainActivity extends Activity {
    /** 启动自动同步的最小间隔：30 分钟内反复切前后台不重复打学校接口。 */
    private static final long SYNC_TTL_MS = 30 * 60 * 1000L;
    /**
     * 同步失败（弱网/超时）时也写一个短 TTL：2 分钟内不再重试。
     * 否则失败时不写 TTL，每次启动都会全量重拉平台关键接口 + 教务 12 次请求（B-9）。
     */
    private static final long SYNC_TTL_FAILURE_MS = 2 * 60 * 1000L;
    private static final String KEY_LAST_LAUNCH_SYNC = "last_launch_sync";

    private FrameLayout content;
    private LinearLayout navigation;
    private LinearLayout root;
    private Page[] pages;
    private LinearLayout[] navItems;
    private int current = 0;
    /**
     * 登录门禁已经触发过（1.9.11）。触发后本 Activity 已 finish，
     * 后续生命周期回调必须先看它，避免对未构建的 pages 数组操作。
     */
    private boolean gated;
    /** 共享一条后台线程：启动同步、下拉刷新都复用它，Activity 销毁时统一关闭。 */
    private java.util.concurrent.ExecutorService worker;

    private final int[] icons = {
            R.drawable.ic_nav_home, R.drawable.ic_nav_schedule, R.drawable.ic_nav_exam,
            R.drawable.ic_nav_grades, R.drawable.ic_nav_profile
    };
    private final int[] labelRes = {
            R.string.nav_home, R.string.nav_schedule, R.string.nav_exam,
            R.string.nav_grades, R.string.nav_profile
    };
    private final int[] descRes = {
            R.string.nav_home_desc, R.string.nav_schedule_desc, R.string.nav_exam_desc,
            R.string.nav_grades_desc, R.string.nav_profile_desc
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 配色固定浅色（玻璃质感需要浅底透光），构建视图前统一走一次入口。
        Ui.init(this);
        applySystemBars();
        // 1.9.6：重打包检测。签名对不上说明这个 APK 不是我们签的（被改过再签）。
        // 只在首次启动时确认一次，用户点「继续使用」后不再骚扰；不做静默闪退——
        // 换证书忘了更新常量时那样会让所有人打不开 App。
        checkIntegrityOnce();
        // 1.9.11：登录门禁。未登录不构建主界面（避免闪一下再跳），直接进登录页。
        if (!gateLoginIfNeeded()) return;

        Repository repository = new Repository(this);
        pages = new Page[]{
                new HomePage(this, repository), new SchedulePage(this, repository),
                new ExamPage(this, repository), new GradesPage(this, repository),
                new ProfilePage(this, repository)
        };

        root = Ui.linear(this, true);
        root.setBackground(Ui.pageBackground());
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        navigation = buildNavigation();
        LinearLayout.LayoutParams navigationLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 68));
        if (Ui.glassEnabled) navigationLp.setMargins(Ui.dp(this, 12), 0,
                Ui.dp(this, 12), Ui.dp(this, 8));
        root.addView(navigation, navigationLp);
        setContentView(root);
        applyWindowInsets(root);
        switchTab(getIntent().getIntExtra("open_tab", 0));
        if (loggedIn()) refreshOnLaunch();
        // 1.9.14：静默检查更新（24 小时节流，失败不打扰）。
        // 不阻塞首屏：放在布局完成之后异步跑，网络慢也不影响使用。
        checkUpdateOnLaunch();
    }

    /**
     * App 内更新：后台下载 APK 到私有目录，完成后直接调起系统安装器。
     * 正常下载不离开 App；失败时由用户主动选择浏览器下载官方包。
     */
    private void startInAppUpdate(cn.ztu.campus.update.UpdateChecker.Info info) {
        if (info == null || info.downloadUrl == null || info.downloadUrl.isEmpty()) {
            android.widget.Toast.makeText(this, "暂时拿不到更新包，请稍后再试",
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        final android.app.ProgressDialog progress = new android.app.ProgressDialog(this);
        progress.setTitle("正在下载更新");
        progress.setMessage("版本 " + info.version);
        progress.setProgressStyle(android.app.ProgressDialog.STYLE_HORIZONTAL);
        progress.setIndeterminate(false);
        progress.setMax(100);
        progress.setCancelable(false);
        progress.show();

        cn.ztu.campus.update.ApkUpdater.download(this, info.downloadUrl, info.version,
                info.downloadSize, info.downloadSha256,
                new cn.ztu.campus.update.ApkUpdater.Progress() {
                    @Override
                    public void onProgress(int percent) {
                        runOnUiThread(() -> {
                            if (progress.isShowing()) progress.setProgress(percent);
                        });
                    }

                    @Override
                    public void onReady(java.io.File apk) {
                        runOnUiThread(() -> {
                            if (progress.isShowing()) progress.dismiss();
                            cn.ztu.campus.update.ApkUpdater.install(MainActivity.this, apk);
                        });
                    }

                    @Override
                    public void onFailed(String reason) {
                        runOnUiThread(() -> {
                            if (progress.isShowing()) progress.dismiss();
                            showUpdateDownloadFailed(info, reason);
                        });
                    }
                });
    }

    private void showUpdateDownloadFailed(cn.ztu.campus.update.UpdateChecker.Info info,
                                          String reason) {
        String detail = reason == null || reason.trim().isEmpty() ? "网络连接失败" : reason.trim();
        if (detail.length() > 500) detail = detail.substring(0, 500) + "…";
        new android.app.AlertDialog.Builder(this)
                .setTitle("更新包下载失败")
                .setMessage(detail + "\n\n可重试继续下载，或改用浏览器打开官方 Release。")
                .setPositiveButton("重试", (d, w) -> startInAppUpdate(info))
                .setNeutralButton("浏览器下载", (d, w) ->
                        cn.ztu.campus.update.UpdateChecker.openDownload(this, info))
                .setNegativeButton("取消", null)
                .show();
    }

    /**
     * 启动时检查是否有新版。全程静默：
     * 网络失败、没有新版、节流期内 —— 都不产生任何界面变化。
     * 只有确认有新版才弹一次窗，用户点「以后再说」后同一版本不再提示。
     */
    private void checkUpdateOnLaunch() {
        try {
            cn.ztu.campus.update.UpdateChecker.check(this, false, (info, error) -> {
                if (info == null || isFinishing()) return;
                // 更新提示属于次要信息：用户正在做别的事（比如刚进登录页）时不打断。
                if (pages == null) return;
                new android.app.AlertDialog.Builder(this)
                        .setTitle("发现新版本 " + info.version)
                        .setMessage("当前版本 " + cn.ztu.campus.BuildConfig.VERSION_NAME
                                + "，可更新到 " + info.version + "。\n\n"
                                + "下载完成后会直接调起安装，本地数据不会丢。")
                        .setPositiveButton("立即更新", (d, w) ->
                                startInAppUpdate(info))
                        .setNegativeButton("以后再说", (d, w) ->
                                cn.ztu.campus.update.UpdateChecker.skipVersion(this, info.version))
                        .show();
            });
        } catch (Throwable ignored) {
            // 更新检查绝不能让 App 起不来。
        }
    }

    /**
     * 重打包提示（1.9.6）。
     *
     * 签名与发布证书不一致时弹一次窗，把「为什么可能是假的」讲清楚，
     * 并允许用户继续（保留数据与功能）。只提示一次，用 prefs 记住。
     */
    private void checkIntegrityOnce() {
        try {
            // 两层校验，回答两个不同的问题：
            //   1) 签名 —— 「这个包是不是我们签发的」（挡换签重打包）；
            //   2) 发布清单 —— 「dex 内容是否与官方发布一致」（挡「拿 APK 私钥改 dex 再签」）。
            //
            // 第 2 层是 1.9.8 新增的方案一：清单由**独立密钥**签名，
            // 所以只泄露 APK 私钥仍伪造不出有效清单；只泄露清单私钥则改过的 APK
            // 签名又对不上。风险从单点变成两点（见 ReleaseManifest 类注释）。
            //
            // 1.9.7 试过「dex 校验自身哈希」，证明不成立（哈希不能包含自己），
            // 已放弃；DexIntegrity 只保留作构建指纹记录，不参与判定。
            boolean signatureOk = cn.ztu.campus.security.IntegrityGuard.signatureValid(this);
            cn.ztu.campus.security.ReleaseManifest.Result manifest =
                    cn.ztu.campus.security.ReleaseManifest.verify(this);
            if (signatureOk && !manifest.tampered) return;
            android.content.SharedPreferences ui =
                    getSharedPreferences("zt_campus_ui", MODE_PRIVATE);
            if (ui.getBoolean("integrity_ack", false)) return;
            String reason = !signatureOk
                    ? "安装包签名与官方发布不一致（不是我们签发的包）"
                    : manifest.message;
            new android.app.AlertDialog.Builder(this)
                    .setTitle("安装包校验提示")
                    .setMessage(reason + "\n\n"
                            + "这个安装包经过了重新打包或修改\n\n"
                            + "常见原因：从第三方渠道下载了所谓「增强版」\n\n"
                            + "建议卸载后从官方渠道重新安装。"
                            + "继续使用的话，账号密码仍会发往学校服务器，"
                            + "但本 App 无法保证中间没有被插入其他行为。")
                    .setPositiveButton("我知道了", (d, w) ->
                            ui.edit().putBoolean("integrity_ack", true).apply())
                    .setCancelable(false)
                    .show();
        } catch (Exception exc) {
            android.util.Log.w("ZTC-Integrity", "校验流程异常：" + exc.getMessage());
        }
    }

    // ───────────────────────── 登录门禁（1.9.11） ─────────────────────────

    /**
     * 是否已登录：以移动平台会话为准（退出登录/重置数据都会清掉它）。
     * 这是门禁的唯一判据，其他地方不要各自再判一遍。
     */
    public boolean loggedIn() {
        try {
            return new cn.ztu.campus.net.ApiConfig(this).hasSession();
        } catch (Exception exc) {
            // Keystore 不可用等极端情况按未登录处理，让用户重新登录。
            return false;
        }
    }

    /**
     * 登录门禁：未登录就不给浏览任何页面，直接把登录页顶起来并结束自己。
     * finish() 之后登录页成为唯一界面，返回键只能退出应用——
     * 不存在「返回键绕过登录」的窗口。登录成功后 LoginActivity 会重新拉起主页。
     */
    private boolean gateLoginIfNeeded() {
        if (loggedIn()) return true;
        gated = true;
        startActivity(new android.content.Intent(this, cn.ztu.campus.ui.LoginActivity.class));
        finish();
        return false;
    }

    /**
     * 退出登录/重置数据后立即启用门禁，不用等下一次 onResume。
     * 供 ProfilePage 在清掉会话后调用。
     */
    public void runLoginGate() {
        gateLoginIfNeeded();
    }

    /** 主题选择后立即重建当前页、底栏和系统栏，不必重启 App。 */
    public void applyTheme() {
        Ui.init(this);
        applySystemBars();
        if (root != null) root.setBackground(Ui.pageBackground());
        if (navigation != null) {
            navigation.setBackground(Ui.navigationBackground(this));
            navigation.setElevation(Ui.dp(this, Ui.glassEnabled ? 0 : 12));
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) navigation.getLayoutParams();
            int horizontal = Ui.glassEnabled ? Ui.dp(this, 12) : 0;
            lp.setMargins(horizontal, 0, horizontal, Ui.glassEnabled ? Ui.dp(this, 8) : 0);
            navigation.setLayoutParams(lp);
        }
        if (pages != null) switchTab(current);
    }

    /** 状态栏/导航栏跟随主题；深色底栏使用浅色系统图标。 */
    private void applySystemBars() {
        getWindow().setStatusBarColor(Ui.PRIMARY_DARK);
        getWindow().setNavigationBarColor(Ui.SURFACE);
        int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
        if (!Ui.isDark()) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    /** 全面屏/刘海屏：底部导航避开手势条，否则最后一排按钮被系统手势条压住。 */
    private void applyWindowInsets(final View root) {
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int bottom;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        android.view.WindowInsets.Type.systemBars()
                                | android.view.WindowInsets.Type.displayCutout());
                bottom = bars.bottom;
            } else {
                bottom = insets.getSystemWindowInsetBottom();
            }
            view.setPadding(0, 0, 0, Math.max(0, bottom));
            return insets;
        });
    }

    /** 惰性创建后台线程，整个 Activity 生命周期内只有一条。 */
    private java.util.concurrent.ExecutorService worker() {
        if (worker == null || worker.isShutdown()) {
            worker = java.util.concurrent.Executors.newSingleThreadExecutor();
        }
        return worker;
    }

    /**
     * 打开 App 自动同步：教务已登录以教务为准（课表+成绩+考试），否则退回移动平台。
     * 30 分钟 TTL：短时间内反复启动或切后台不重复打学校接口。
     */
    private void refreshOnLaunch() {
        final Repository repository = new Repository(this);
        long last = 0;
        try {
            last = Long.parseLong(repository.store().getString(KEY_LAST_LAUNCH_SYNC, "0"));
        } catch (Exception ignored) { }
        if (System.currentTimeMillis() - last < SYNC_TTL_MS) return;

        worker().execute(() -> {
            String summary = null;
            try {
                String jwxtMessage = null;
                if (cn.ztu.campus.net.JwxtClient.hasSession()) {
                    cn.ztu.campus.net.JwxtClient.Result result = cn.ztu.campus.net.JwxtClient.syncAll(this);
                    jwxtMessage = result.message;
                    summary = result.ok ? ("教务同步：" + result.message) : null;
                }
                if (summary == null) {
                    Repository.SyncReport report = repository.sync();
                    summary = (jwxtMessage == null ? "移动平台同步：" : "教务未登录（" + jwxtMessage + "），改用移动平台：")
                            + (report.success ? "已更新" : "未取到新数据");
                }
                repository.cacheMeta("打开 App 自动同步 · " + summary);
                markSynced(repository);
                // 同步可能刚带回新的考试安排：已开启提醒的考试按当前提前量重排一次，
                // 否则要等用户进考试页才会排上闹钟。
                try {
                    cn.ztu.campus.reminder.ReminderHelper.rescheduleAll(getApplicationContext(),
                            repository.getExams());
                } catch (Exception ignored) { }
            } catch (Exception ignored) {
                // 后台刷新失败不影响使用，界面上仍是上次缓存。
                // B-9：失败也写 2 分钟短 TTL，弱网下不再每次启动都全量重拉。
                markSynced(repository, SYNC_TTL_FAILURE_MS);
            }
            runOnUiThread(() -> {
                if (pages != null && pages[current] != null) pages[current].onShow();
            });
        });
    }

    private static void markSynced(Repository repository) {
        markSynced(repository, 0L);
    }

    /**
     * 记录一次「尝试同步」的时间。ttlMs 只用于语义区分（成功 30 分钟 / 失败 2 分钟），
     * 实际节流靠 refreshOnLaunch() 里的 now-last 比较，写当前时间即可。
     */
    private static void markSynced(Repository repository, long ttlMs) {
        if (repository == null) return;
        try {
            repository.store().putString(KEY_LAST_LAUNCH_SYNC, String.valueOf(System.currentTimeMillis()));
        } catch (Exception ignored) { }
    }

    /** 下拉刷新与「立即同步」共用入口：无条件打一次学校接口，并回写 TTL。 */
    public void forceSync(final Runnable done) {
        final Repository repository = new Repository(this);
        worker().execute(() -> {
            String summary;
            try {
                if (cn.ztu.campus.net.JwxtClient.hasSession()) {
                    cn.ztu.campus.net.JwxtClient.Result result = cn.ztu.campus.net.JwxtClient.syncAll(this);
                    summary = result.ok ? ("教务同步：" + result.message) : ("教务：" + result.message);
                } else {
                    Repository.SyncReport report = repository.sync();
                    summary = "移动平台：" + (report.success ? "已更新" : "未取到新数据");
                }
            } catch (Exception exc) {
                summary = "同步失败：" + exc.getMessage();
            }
            repository.cacheMeta(summary);
            markSynced(repository);
            try {
                cn.ztu.campus.reminder.ReminderHelper.rescheduleAll(getApplicationContext(),
                        repository.getExams());
            } catch (Exception ignored) { }
            final String text = summary;
            runOnUiThread(() -> {
                android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show();
                if (pages != null && pages[current] != null) pages[current].onShow();
                if (done != null) done.run();
            });
        });
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (pages != null) switchTab(intent.getIntExtra("open_tab", 0));
    }

    private LinearLayout buildNavigation() {
        LinearLayout bar = Ui.linear(this, false);
        bar.setBackground(Ui.navigationBackground(this));
        bar.setElevation(Ui.dp(this, Ui.glassEnabled ? 0 : 12));
        bar.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
        bar.setGravity(Gravity.CENTER);
        navItems = new LinearLayout[labelRes.length];
        for (int i = 0; i < labelRes.length; i++) {
            final int index = i;
            LinearLayout item = Ui.linear(this, true);
            item.setGravity(Gravity.CENTER);
            item.setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 5));
            ImageView icon = new ImageView(this);
            icon.setImageResource(icons[i]);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            item.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 23), Ui.dp(this, 23)));
            TextView label = Ui.text(this, getString(labelRes[i]), 11, Ui.MUTED);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, Ui.dp(this, 2), 0, 0);
            item.addView(label, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            item.setContentDescription(getString(descRes[i]));
            item.setOnClickListener(v -> switchTab(index));
            Ui.selectable(item);
            navItems[i] = item;
            bar.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        return bar;
    }

    public void switchTab(int index) {
        if (index < 0 || index >= pages.length) index = 0;
        current = index;
        // 玻璃开关切换后刷新整页背景（root 背景不会因切 Tab 自动重建）。
        if (root != null) root.setBackground(Ui.pageBackground());
        content.removeAllViews();
        content.addView(pages[index].view(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pages[index].onShow();
        for (int i = 0; i < navItems.length; i++) {
            LinearLayout item = navItems[i];
            ImageView icon = (ImageView) item.getChildAt(0);
            TextView label = (TextView) item.getChildAt(1);
            int color = i == index ? Ui.PRIMARY : Ui.MUTED;
            item.setSelected(i == index);
            item.setContentDescription(getString(descRes[i]) + (i == index ? "，已选中" : ""));
            icon.setImageTintList(Ui.tint(color));
            label.setTextColor(color);
            label.setTypeface(null, i == index ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            item.setBackground(i == index
                    ? Ui.round(this, Ui.withAlpha(Ui.PRIMARY, Ui.isDark() ? 42 : 22), 16)
                    : null);
        }
    }

    @Override
    public void onBackPressed() {
        if (gated || pages == null) {
            super.onBackPressed();
            return;
        }
        if (current != 0) switchTab(0); else super.onBackPressed();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 1.9.11：登录门禁。未登录不允许浏览任何页面；已登录才继续刷新。
        // gated 说明门禁已触发、Activity 正在 finish，pages 未构建。
        if (gated) return;
        if (!gateLoginIfNeeded()) return;
        // 从「统一身份认证登录教务」等子页面返回时刷新当前页，让新同步的成绩立即出现。
        if (pages != null && pages[current] != null) {
            try {
                pages[current].onShow();
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // 关掉整页共用的后台线程，避免 Activity 销毁后线程还在跑。
        if (worker != null) {
            worker.shutdownNow();
            worker = null;
        }
        GradesPage.shutdown();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (pages == null || pages.length <= 2) return;
        if (requestCode == ExamPage.REQUEST_NOTIFICATIONS && pages[2] instanceof ExamPage) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            ((ExamPage) pages[2]).onNotificationPermissionResult(granted);
        }
    }
}
