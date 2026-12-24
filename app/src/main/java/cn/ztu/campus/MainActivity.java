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
import cn.ztu.campus.ui.GlassNavBar;
import cn.ztu.campus.ui.GradesPage;
import cn.ztu.campus.ui.HomePage;
import cn.ztu.campus.ui.Page;
import cn.ztu.campus.ui.ProfilePage;
import cn.ztu.campus.ui.SchedulePage;
import cn.ztu.campus.ui.Ui;

public class MainActivity extends Activity {
    /** 品牌开屏的总时长；安全校验与页面准备仍在同一窗口内完成。 */
    private static final long STARTUP_MIN_MS = 2000L;
    /** 启动自动同步的最小间隔：30 分钟内反复切前后台不重复打学校接口。 */
    private static final long SYNC_TTL_MS = 30 * 60 * 1000L;
    /**
     * 同步失败（弱网/超时）时也写一个短 TTL：2 分钟内不再重试。
     * 否则失败时不写 TTL，每次启动都会全量重拉平台关键接口 + 教务 12 次请求（B-9）。
     */
    private static final long SYNC_TTL_FAILURE_MS = 2 * 60 * 1000L;
    private static final String KEY_LAST_LAUNCH_SYNC = "last_launch_sync";
    private static final String KEY_LAST_FULL_SYNC = "last_full_sync";

    private FrameLayout content;
    private GlassNavBar navigation;
    private LinearLayout root;
    private Page[] pages;
    private LinearLayout[] navItems;
    private int current = 0;
    private final cn.ztu.campus.net.JwxtSyncManager.Listener jwxtSyncListener = result -> {
        if (isFinishing() || isDestroyed()) return;
        if (pages != null && pages[current] != null) pages[current].onShow();
        if (result != null && !result.ok) {
            android.widget.Toast.makeText(this, "教务后台同步未完成，已保留上次缓存；请重新认证后再试",
                    android.widget.Toast.LENGTH_LONG).show();
        }
    };
    /** 启动动画期间暂缓生命周期里的登录门禁，避免一闪而过地连开两个页面。 */
    private boolean initializing;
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
        // 构建视图前统一恢复主题；五套主题共用同一套语义色和原生控件。
        Ui.init(this);
        applySystemBars();
        initializing = true;
        final long startedAt = android.os.SystemClock.uptimeMillis();
        setContentView(new cn.ztu.campus.ui.StartupSplashView(this));
        // 动画展示的同时完成正式版校验，仍是在接触账号、缓存与网络之前。
        cn.ztu.campus.security.ProtectionPolicy.Result protection =
                cn.ztu.campus.security.RuntimeProtection.inspect(this);
        long remaining = Math.max(0L, STARTUP_MIN_MS
                - (android.os.SystemClock.uptimeMillis() - startedAt));
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                () -> continueStartup(protection), remaining);
    }

    private void continueStartup(cn.ztu.campus.security.ProtectionPolicy.Result protection) {
        if (isFinishing() || isDestroyed()) return;
        initializing = false;
        if (!protection.allowed) {
            gated = true;
            showSecurityBlocked(protection.message);
            return;
        }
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
        cn.ztu.campus.net.JwxtSyncManager.addListener(jwxtSyncListener);
        if (cn.ztu.campus.net.JwxtClient.hasSession()) {
            // 已有教务会话：立刻确保保活任务在跑，减少会话过期导致的重新登录。
            cn.ztu.campus.net.JwxtKeepAliveService.ensureScheduled(this);
        }
        applyWindowInsets(root);
        int initialTab = getIntent().getIntExtra("open_tab", 0);
        switchTab(initialTab);
        navigation.select(initialTab, false);
        if (loggedIn()) refreshOnLaunch();
        // 1.9.14：静默检查更新（24 小时节流，失败不打扰）。
        // 不阻塞首屏：放在布局完成之后异步跑，网络慢也不影响使用。
        checkUpdateOnLaunch();
    }

    /**
     * App 内更新：后台下载 APK 到私有目录，完成后直接调起系统安装器。
     * 正常下载和失败重试都不离开 App，原始网络异常不直接展示给用户。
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
        progress.setCancelable(true);
        progress.setCanceledOnTouchOutside(false);
        progress.setMessage("版本 " + info.version + "\n网络慢可以点取消，改用浏览器下载");
        final cn.ztu.campus.update.ApkUpdater.Handle handle =
                new cn.ztu.campus.update.ApkUpdater.Handle();
        progress.setOnCancelListener(d -> {
            handle.cancel();
            showUpdateCancelled(info);
        });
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
                            showUpdateDownloadFailed(info);
                        });
                    }
                }, handle);
    }

    private void showUpdateCancelled(cn.ztu.campus.update.UpdateChecker.Info info) {
        new android.app.AlertDialog.Builder(this)
                .setTitle("已取消下载")
                .setMessage("可以重试，或到发布页用浏览器下载。")
                .setPositiveButton("重试", (d, w) -> startInAppUpdate(info))
                .setNeutralButton("浏览器下载", (d, w) -> openUpdatePage(info))
                .setNegativeButton("关闭", null)
                .show();
    }

    private void openUpdatePage(cn.ztu.campus.update.UpdateChecker.Info info) {
        try {
            String url = info.pageUrl == null || info.pageUrl.isEmpty()
                    ? info.downloadUrl : info.pageUrl;
            startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(url)));
        } catch (Exception exc) {
            android.widget.Toast.makeText(this, "没有可用的浏览器", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private void showUpdateDownloadFailed(cn.ztu.campus.update.UpdateChecker.Info info) {
        new android.app.AlertDialog.Builder(this)
                .setTitle("更新包下载失败")
                .setMessage(cn.ztu.campus.update.UpdateDisplayPolicy.downloadFailureMessage())
                .setPositiveButton("重试", (d, w) -> startInAppUpdate(info))
                .setNeutralButton("浏览器下载", (d, w) -> openUpdatePage(info))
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

    /** 安全校验失败时只提供退出，不再允许用户绕过提示继续使用敏感功能。 */
    private void showSecurityBlocked(String reason) {
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout layout = Ui.linear(this, true);
        layout.setGravity(Gravity.CENTER);
        int padding = Ui.dp(this, 30);
        layout.setPadding(padding, padding, padding, padding);
        layout.setBackground(Ui.pageBackground());
        layout.addView(Ui.bold(this, "安全校验未通过", 23, Ui.RED));
        TextView message = Ui.text(this,
                (reason == null ? "安装包或运行环境未通过校验" : reason)
                        + "\n\n请关闭调试工具，并从正式渠道重新安装最新版本。",
                15, Ui.TEXT);
        message.setGravity(Gravity.CENTER);
        message.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 24));
        layout.addView(message);
        TextView exit = Ui.button(this, "退出应用");
        exit.setOnClickListener(v -> finishAffinity());
        layout.addView(exit);
        setContentView(layout);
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
        // 仅 debug：允许跳过登录门禁，用于本地预览桌面小组件等 UI。
        if (cn.ztu.campus.BuildConfig.DEBUG
                && getIntent().getBooleanExtra("skip_gate", false)) return true;
        if (loggedIn()) return true;
        gated = true;
        startActivity(new android.content.Intent(this, cn.ztu.campus.ui.LoginActivity.class)
                .putExtra(cn.ztu.campus.ui.LoginActivity.EXTRA_GATE, true));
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
            navigation.refreshLens();
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) navigation.getLayoutParams();
            int horizontal = Ui.glassEnabled ? Ui.dp(this, 12) : 0;
            lp.setMargins(horizontal, 0, horizontal, Ui.glassEnabled ? Ui.dp(this, 8) : 0);
            navigation.setLayoutParams(lp);
        }
        if (pages != null) switchTab(current);
        cn.ztu.campus.widget.ScheduleWidgetProvider.updateAll(this);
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
     * 打开 App 自动同步：教务已登录时只做轻量同步（当前学期课表+考试），
     * 成绩与历史学期留给 24 小时一次或手动同步；避免每次启动都打 12 次课表请求。
     */
    private void refreshOnLaunch() {
        final Repository repository = new Repository(this);
        long last = 0;
        try {
            last = Long.parseLong(repository.store().getString(KEY_LAST_LAUNCH_SYNC, "0"));
        } catch (Exception ignored) { }
        if (!cn.ztu.campus.net.JwxtSyncPolicy.shouldLight(last, System.currentTimeMillis(), false)) return;
        if (cn.ztu.campus.net.JwxtSyncManager.isRunning()) return;
        if (cn.ztu.campus.net.JwxtClient.hasSession()) {
            long lastFull = 0;
            try {
                lastFull = Long.parseLong(repository.store().getString(KEY_LAST_FULL_SYNC, "0"));
            } catch (Exception ignored) { }
            if (cn.ztu.campus.net.JwxtSyncPolicy.shouldFull(lastFull, System.currentTimeMillis())) {
                repository.store().putString(KEY_LAST_FULL_SYNC, String.valueOf(System.currentTimeMillis()));
                cn.ztu.campus.net.JwxtSyncManager.requestAll(this, jwxtSyncListener);
            } else {
                cn.ztu.campus.net.JwxtSyncManager.requestLight(this, jwxtSyncListener);
            }
            markSynced(repository);
            return;
        }

        worker().execute(() -> {
            String summary = null;
            try {
                String jwxtMessage = null;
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
                // 课前提醒同样按最新课表重排今明两天（课表可能刚被同步改写）。
                try {
                    cn.ztu.campus.reminder.CourseReminderHelper.rescheduleUpcoming(getApplicationContext());
                } catch (Exception ignored) { }
                try {
                    cn.ztu.campus.reminder.ClassProgressHelper.rescheduleToday(getApplicationContext());
                } catch (Exception ignored) { }
            } catch (Exception ignored) {
                // 后台刷新失败不影响使用，界面上仍是上次缓存。
                // B-9：失败也写 2 分钟短 TTL，弱网下不再每次启动都全量重拉。
                markSynced(repository, SYNC_TTL_FAILURE_MS);
            }
            cn.ztu.campus.widget.ScheduleWidgetProvider.updateAll(this);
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

    /** 下拉刷新与「立即同步」共用入口：手动触发完整同步（历史学期+成绩+考试）。 */
    public void forceSync(final Runnable done) {
        if (cn.ztu.campus.net.JwxtClient.hasSession()) {
            if (cn.ztu.campus.net.JwxtSyncManager.isRunning()) {
                android.widget.Toast.makeText(this, "教务正在后台同步，完成后会自动刷新", android.widget.Toast.LENGTH_SHORT).show();
                if (done != null) done.run();
                return;
            }
            new Repository(this).store().putString(KEY_LAST_FULL_SYNC, String.valueOf(System.currentTimeMillis()));
            cn.ztu.campus.net.JwxtSyncManager.requestAll(this, jwxtSyncListener);
            android.widget.Toast.makeText(this, "已开始完整同步（历史学期+成绩+考试）", android.widget.Toast.LENGTH_SHORT).show();
            if (done != null) done.run();
            return;
        }
        if (cn.ztu.campus.net.JwxtSyncManager.isRunning()) {
            android.widget.Toast.makeText(this, "教务正在后台同步，完成后会自动刷新", android.widget.Toast.LENGTH_SHORT).show();
            if (done != null) done.run();
            return;
        }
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
            try {
                cn.ztu.campus.reminder.CourseReminderHelper.rescheduleUpcoming(getApplicationContext());
            } catch (Exception ignored) { }
            try {
                cn.ztu.campus.reminder.ClassProgressHelper.rescheduleToday(getApplicationContext());
            } catch (Exception ignored) { }
            final String text = summary;
            cn.ztu.campus.widget.ScheduleWidgetProvider.updateAll(this);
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

    private GlassNavBar buildNavigation() {
        GlassNavBar bar = new GlassNavBar(this);
        bar.setBackground(Ui.navigationBackground(this));
        bar.setElevation(Ui.dp(this, Ui.glassEnabled ? 0 : 12));
        bar.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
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
            bar.addTab(item);
        }
        return bar;
    }

    public void switchTab(int index) {
        if (index < 0 || index >= pages.length) index = 0;
        final int target = index;
        current = target;
        if (root != null) root.setBackground(Ui.pageBackground());
        content.removeAllViews();
        content.addView(pages[target].view(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pages[target].onShow();
        // 透镜滑动
        navigation.select(target, true);
        for (int i = 0; i < navItems.length; i++) {
            LinearLayout item = navItems[i];
            ImageView icon = (ImageView) item.getChildAt(0);
            TextView label = (TextView) item.getChildAt(1);
            int color = i == target ? Ui.PRIMARY : Ui.MUTED;
            item.setSelected(i == target);
            item.setContentDescription(getString(descRes[i]) + (i == target ? "，已选中" : ""));
            icon.setImageTintList(Ui.tint(color));
            label.setTextColor(color);
            label.setTypeface(null, i == target ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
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
        if (initializing) return;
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
        cn.ztu.campus.net.JwxtSyncManager.removeListener(jwxtSyncListener);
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
