package cn.ztu.campus.ui;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import cn.ztu.campus.BuildConfig;
import cn.ztu.campus.MainActivity;
import cn.ztu.campus.data.Identity;
import cn.ztu.campus.data.LocalStore;
import cn.ztu.campus.data.Repository;

/**
 * 我的：身份卡片、显示偏好、数据管理与说明。
 *
 * 姓名 / 班级 / 院系 / 学号只来自登录后的学校数据（{@link Identity}），
 * 未登录时明确显示「未登录」，不会出现任何演示身份。
 */
public class ProfilePage implements Page {
    private final MainActivity activity;
    private final Repository repository;
    private final LocalStore store;
    private FrameLayout root;

    public ProfilePage(MainActivity activity, Repository repository) {
        this.activity = activity;
        this.repository = repository;
        this.store = new LocalStore(activity);
    }

    @Override
    public View view() {
        if (root == null) root = new FrameLayout(activity);
        return root;
    }

    @Override
    public void onShow() {
        root.removeAllViews();
        root.addView(build(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private View build() {
        ScrollView scroll = new ScrollView(activity);
        LinearLayout main = Ui.linear(activity, true);
        main.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 16), Ui.dp(activity, 16), Ui.dp(activity, 22));
        scroll.addView(main);
        main.addView(profileCard());

        main.addView(Ui.section(activity, "偏好设置"));
        LinearLayout preferences = Ui.card(activity);
        preferences.addView(glassSwitchRow("液态玻璃界面", "半透明玻璃卡片与蓝白渐变背景（关闭后回纯白卡片）"));
        preferences.addView(Ui.divider(activity));
        preferences.addView(switchRow("显示周末课程", "在课表中展示周六、周日", "show_weekend", true));
        preferences.addView(Ui.divider(activity));
        preferences.addView(actionRow("系统通知设置", "管理考试提醒与通知权限", this::openNotificationSettings));
        preferences.addView(Ui.divider(activity));
        preferences.addView(actionRow("数据源与同步状态", dataSourceSubtitle(), this::showDataSource));
        main.addView(preferences);

        main.addView(Ui.section(activity, "校园服务"));
        LinearLayout support = Ui.card(activity);
        support.addView(actionRow("热水", "查余额、开关热水设备（趣智校园）", this::openHotWater));
        support.addView(Ui.divider(activity));
        support.addView(actionRow("班级通讯录", "同步本班同学名单、院系与联系方式", this::openContacts));
        support.addView(actionRow("任课教师", "本学期在上的课的老师，可查手机号并拨号", this::openTeachers));
        support.addView(Ui.divider(activity));
        support.addView(Ui.divider(activity));
        // 学业概况：原生界面（解析服务端渲染的摘要）
        support.addView(actionRow("学业概况", "GPA、修读门数（原生界面）", this::openAcademic));
        support.addView(Ui.divider(activity));
        // 教务学生功能（WebView 内嵌，带 gnmkdm 菜单码，实测 200）
        for (cn.ztu.campus.data.JwxtFeatures.Feature f : cn.ztu.campus.data.JwxtFeatures.all()) {
            support.addView(actionRow(f.title, f.summary, () -> openJwxtPage(f.title, f.path)));
            support.addView(Ui.divider(activity));
        }
        support.addView(Ui.divider(activity));
        support.addView(actionRow("统一身份认证登录教务", "登录后自动同步真实课表与成绩（密码只在校方页面输入）", this::openCasLogin));
        support.addView(Ui.divider(activity));
        support.addView(actionRow("清空自定义课程", "只清空自己添加的课程", this::confirmClearCourses));
        support.addView(Ui.divider(activity));
        support.addView(actionRow("清空缓存", "删除已同步的课表、成绩、通讯录缓存，保留登录与自定义课程",
                this::confirmClearCache));
        support.addView(Ui.divider(activity));
        support.addView(actionRow("重置所有数据", "清空全部本地数据并退出登录，恢复到刚安装状态",
                this::confirmResetAll));
        // 「高级设置与诊断」只给开发者：仅 debug 变体显示，正式包不出现该入口。
        if (BuildConfig.DEBUG) {
            support.addView(Ui.divider(activity));
            support.addView(actionRow("高级设置与诊断", "仅在连接异常或需要排查时使用", this::openApiSettings));
        }
        support.addView(Ui.divider(activity));
        support.addView(actionRow("隐私与数据说明", "查看本地存储内容和权限用途", this::showPrivacy));
        support.addView(Ui.divider(activity));
        support.addView(actionRow("检查更新", "当前版本 " + BuildConfig.VERSION_NAME, this::checkUpdateManually));
        support.addView(Ui.divider(activity));
        support.addView(actionRow("关于昭院通", "版本 " + BuildConfig.VERSION_NAME + " · 独立开发", this::showAbout));
        main.addView(support);

        TextView footer = Ui.caption(activity, "昭院通 · 你的校园学习助手\n非昭通学院官方应用 · 数据来自登录后的学校接口");
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, Ui.dp(activity, 22), 0, 0);
        main.addView(footer);
        return scroll;
    }

    private String dataSourceSubtitle() {
        Identity.Profile profile = Identity.of(activity);
        String source = repository.coursesSource();
        if (!profile.hasName()) return "未登录 · 课表：" + source;
        return "已登录（" + profile.source + "）· 课表：" + source;
    }

    private View profileCard() {
        LinearLayout card = Ui.linear(activity, true);
        card.setPadding(Ui.dp(activity, 20), Ui.dp(activity, 20), Ui.dp(activity, 20), Ui.dp(activity, 18));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Ui.PRIMARY_DARK, Ui.PRIMARY, Ui.GRADIENT_END});
        bg.setCornerRadius(Ui.dp(activity, 20));
        card.setBackground(bg);
        LinearLayout row = Ui.linear(activity, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        Identity.Profile profile = Identity.of(activity);
        TextView avatar = Ui.bold(activity, Identity.initial(activity), 25, Ui.PRIMARY);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(Ui.round(activity, Ui.WHITE, 40));
        row.addView(avatar, new LinearLayout.LayoutParams(Ui.dp(activity, 68), Ui.dp(activity, 68)));
        LinearLayout info = Ui.linear(activity, true);
        info.setPadding(Ui.dp(activity, 14), 0, 0, 0);
        info.addView(Ui.bold(activity, Identity.name(activity), 21, Ui.WHITE));
        info.addView(Ui.text(activity, profile.hasName() && !profile.className.isEmpty()
                ? profile.className : "班级：登录后自动获取", 12, Ui.withAlpha(Ui.WHITE, 205)));
        info.addView(Ui.text(activity, Identity.sourceLabel(activity), 11, Ui.withAlpha(Ui.WHITE, 175)));
        row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.addView(row);
        TextView edit = Ui.pill(activity, profile.hasName() ? "查看身份信息" : "登录并同步",
                Ui.withAlpha(Ui.WHITE, 35), Ui.WHITE);
        edit.setOnClickListener(v -> {
            if (profile.hasName()) showIdentity();
            else openLogin();
        });
        LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        editLp.setMargins(0, Ui.dp(activity, 16), 0, 0);
        card.addView(edit, editLp);
        return card;
    }

    /** 展示真实身份字段（学号脱敏），并说明来源。 */
    private void showIdentity() {
        Identity.Profile profile = Identity.of(activity);
        StringBuilder sb = new StringBuilder();
        sb.append("姓名：").append(profile.name).append("\n");
        sb.append("班级：").append(emptyOr(profile.className)).append("\n");
        sb.append("专业：").append(emptyOr(profile.major.isEmpty() ? profile.department : profile.major)).append("\n");
        if (!profile.gradeYear.isEmpty()) sb.append("年级：").append(profile.gradeYear).append(" 级\n");
        sb.append("学号：").append(emptyOr(profile.maskedStudentId())).append("\n");
        sb.append("来源：").append(profile.source).append("\n\n");
        sb.append("以上信息由学校接口返回，登录后自动获取并保存在本机。");
        new AlertDialog.Builder(activity).setTitle("身份信息").setMessage(sb.toString())
                .setNegativeButton("退出登录", (dialog, which) -> confirmLogout())
                .setPositiveButton("关闭", null).show();
    }

    private static String emptyOr(String value) {
        return value == null || value.isEmpty() ? "未提供" : value;
    }

    private void confirmLogout() {
        new AlertDialog.Builder(activity).setTitle("退出登录")
                .setMessage("退出后不再显示姓名、班级与学号，已同步的课表与成绩仍保留在本机。")
                .setNegativeButton("取消", null)
                .setPositiveButton("退出", (dialog, which) -> {
                    new cn.ztu.campus.net.ApiConfig(activity).clearSession();
                    cn.ztu.campus.net.JwxtClient.logout();
                    Identity.clear(activity);
                    onShow();
                    Toast.makeText(activity, "已退出登录", Toast.LENGTH_SHORT).show();
                    // 1.9.11：退出登录后立即启用门禁，不留「还能继续浏览」的窗口。
                    activity.runLoginGate();
                }).show();
    }

    /** 玻璃开关专用行：读写走 Ui 的全局偏好（不按账号分区），切换后重建界面。 */
    private View glassSwitchRow(String title, String subtitle) {
        LinearLayout row = Ui.linear(activity, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 10));
        LinearLayout text = Ui.linear(activity, true);
        text.addView(Ui.bold(activity, title, 14, Ui.TEXT));
        text.addView(Ui.caption(activity, subtitle));
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Switch toggle = new Switch(activity);
        toggle.setChecked(Ui.glassEnabled);
        toggle.setOnCheckedChangeListener((button, checked) -> {
            Ui.setGlassEnabled(activity, checked);
            Toast.makeText(activity, checked ? "已切换为液态玻璃" : "已切换为纯白卡片", Toast.LENGTH_SHORT).show();
            activity.switchTab(4);
        });
        row.addView(toggle);
        return row;
    }

    private View switchRow(String title, String subtitle, String key, boolean fallback) {
        LinearLayout row = Ui.linear(activity, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 10));
        LinearLayout text = Ui.linear(activity, true);
        text.addView(Ui.bold(activity, title, 14, Ui.TEXT));
        text.addView(Ui.caption(activity, subtitle));
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Switch toggle = new Switch(activity);
        toggle.setChecked(store.getBool(key, fallback));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            store.putBool(key, checked);
            Toast.makeText(activity, checked ? "已开启" : "已关闭", Toast.LENGTH_SHORT).show();
        });
        row.addView(toggle);
        return row;
    }

    private View actionRow(String title, String subtitle, Runnable action) {
        LinearLayout row = Ui.linear(activity, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(activity, 12), 0, Ui.dp(activity, 12));
        LinearLayout text = Ui.linear(activity, true);
        text.addView(Ui.bold(activity, title, 14, Ui.TEXT));
        text.addView(Ui.caption(activity, subtitle));
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(Ui.text(activity, "›", 23, Ui.MUTED));
        row.setOnClickListener(v -> action.run());
        Ui.selectable(row);
        return row;
    }

    private void openNotificationSettings() {
        Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
        intent.putExtra(Settings.EXTRA_APP_PACKAGE, activity.getPackageName());
        activity.startActivity(intent);
    }

    private void showDataSource() {
        Identity.Profile profile = Identity.of(activity);
        StringBuilder sb = new StringBuilder();
        sb.append("身份：").append(profile.hasName() ? profile.source : "未登录（无姓名、班级、学号）").append("\n");
        sb.append("课表：").append(repository.coursesSource());
        String semester = repository.currentSemesterKey();
        if (semester != null && !semester.isEmpty()) {
            sb.append(" · ").append(repository.semesterLabel(semester));
        }
        String coursesMeta = repository.coursesMeta();
        if (!coursesMeta.isEmpty()) sb.append("\n").append(coursesMeta);
        sb.append("\n成绩：").append(repository.hasRemoteGrades() ? "已从教务同步" : "尚未同步");
        String syncSummary = repository.lastSyncSummary();
        sb.append("\n\n最近同步：").append(syncSummary.isEmpty() ? "尚未同步" : syncSummary);
        sb.append("\n\n• 课程、考试成绩、校园快讯只来自学校接口，本应用不含任何示例数据。")
          .append("\n• 自定义课程与设置只写入应用私有目录（/data/data/cn.ztu.campus）。")
          .append("\n• 教务密码只在学校的统一身份认证页面输入，本应用不读取、不保存。");
        dialog("数据源与同步", sb.toString());
    }

    private void openApiSettings() {
        activity.startActivity(new Intent(activity, ApiSettingsActivity.class));
    }

    private void openHotWater() {
        activity.startActivity(new Intent(activity, HotWaterActivity.class));
    }

    private void openContacts() {
        activity.startActivity(new Intent(activity, ContactsActivity.class));
    }

    private void openAcademic() {
        activity.startActivity(new android.content.Intent(activity, JwxtAcademicActivity.class));
    }

    private void openTeachers() {
        activity.startActivity(new Intent(activity, CourseTeachersActivity.class));
    }

    private void openJwxtPage(String title, String path) {
        android.content.Intent it = new android.content.Intent(activity, JwxtPageActivity.class);
        it.putExtra(JwxtPageActivity.EXTRA_TITLE, title);
        it.putExtra(JwxtPageActivity.EXTRA_PATH, path);
        activity.startActivity(it);
    }

    /** 清空缓存：只删远端缓存，登录会话与自定义课程保留，下次进前台重新同步。 */
    private void confirmClearCache() {
        new AlertDialog.Builder(activity).setTitle("清空缓存")
                .setMessage("会删除已同步的课表、成绩、考试、通讯录与快讯缓存，"
                        + "登录状态和自己添加的课程都保留，下次进入会自动重新同步。")
                .setNegativeButton("取消", null)
                .setPositiveButton("清空", (dialog, which) -> {
                    repository.clearRemoteCache();
                    onShow();
                    Toast.makeText(activity, "缓存已清空，下次进入会自动重新同步", Toast.LENGTH_SHORT).show();
                }).show();
    }

    /** 重置所有数据：清空本地与缓存，并退出登录。 */
    private void confirmResetAll() {
        new AlertDialog.Builder(activity).setTitle("重置所有数据")
                .setMessage("会删除全部本地数据（自定义课程、偏好、提醒、已同步缓存）并退出登录。"
                        + "此操作不可撤销。")
                .setNegativeButton("取消", null)
                .setPositiveButton("重置", (dialog, which) -> {
                    cn.ztu.campus.net.ApiConfig cfg = new cn.ztu.campus.net.ApiConfig(activity);
                    cfg.clearSession();
                    cn.ztu.campus.net.JwxtClient.logout();
                    Identity.clear(activity);
                    store.wipeAll();
                    repository.clearRemoteCache();
                    onShow();
                    Toast.makeText(activity, "已重置为初始状态", Toast.LENGTH_SHORT).show();
                    // 1.9.11：重置等于退出登录，同样立即门禁。
                    activity.runLoginGate();
                }).show();
    }

    /** 普通登录只走移动平台账号；教务密码在另一个学校页面单独输入。 */
    private void openLogin() {
        activity.startActivity(new Intent(activity, LoginActivity.class));
    }

    private void openCasLogin() {
        activity.startActivity(new Intent(activity, CasLoginActivity.class));
    }

    private void confirmClearCourses() {
        new AlertDialog.Builder(activity).setTitle("清空自定义课程")
                .setMessage("这会删除你手动添加的全部课程；教务同步的课表不受影响。")
                .setNegativeButton("取消", null).setPositiveButton("清空", (dialog, which) -> {
                    store.clearCustomCourses();
                    Toast.makeText(activity, "自定义课程已清空", Toast.LENGTH_SHORT).show();
                }).show();
    }

    private void showPrivacy() {
        dialog("隐私与数据说明", "本地保存内容\n• 自定义课程\n• 从学校接口同步的课表、成绩、身份缓存\n"
                + "• 周末显示偏好\n• 考试提醒 ID\n\n权限用途\n• 通知：显示考试提醒。\n"
                + "• 网络：访问学校教务系统与移动平台接口。\n\n"
                + "本应用不申请通讯录、定位、相机、麦克风或外部存储权限，也不保存教务密码。");
    }

    // ───────────────────────── 更新检查（1.9.14） ─────────────────────────

    /**
     * 手动检查更新：用户点「检查更新」时忽略 24 小时节流，并给出明确反馈
     * （有新版 → 弹窗；已是最新 → Toast；检查失败 → 也明确说是网络问题）。
     */
    private void checkUpdateManually() {
        Toast.makeText(activity, "正在检查更新…", Toast.LENGTH_SHORT).show();
        cn.ztu.campus.update.UpdateChecker.check(activity, true, info -> {
            if (info == null) {
                // 手动检查时不能静默：用户点了没反应会以为坏了。
                Toast.makeText(activity, "已是最新版本（" + BuildConfig.VERSION_NAME + "）",
                        Toast.LENGTH_LONG).show();
                return;
            }
            showUpdateDialog(info, true);
        });
    }

    /**
     * 更新提示弹窗。manual=false（启动时自动检查）时多一个「以后再说」，
     * 并且记住用户的选择，同一版本不再骚扰。
     */
    private void showUpdateDialog(cn.ztu.campus.update.UpdateChecker.Info info, boolean manual) {
        String notes = info.notes == null ? "" : info.notes.trim();
        if (notes.length() > 600) notes = notes.substring(0, 600) + "…";
        StringBuilder body = new StringBuilder();
        body.append("新版本 ").append(info.version).append(" 已发布").append("\n");
        body.append("当前版本 ").append(BuildConfig.VERSION_NAME).append("\n\n");
        if (!notes.isEmpty()) body.append(notes).append("\n\n");
        body.append("下载完成后会直接调起安装，本地数据不会丢。");

        android.app.AlertDialog.Builder builder = new android.app.AlertDialog.Builder(activity)
                .setTitle("发现新版本")
                .setMessage(body.toString())
                .setPositiveButton("立即更新", (d, w) -> downloadAndInstall(info));
        if (manual) {
            builder.setNegativeButton("关闭", null);
        } else {
            builder.setNegativeButton("以后再说", (d, w) ->
                    cn.ztu.campus.update.UpdateChecker.skipVersion(activity, info.version));
        }
        builder.show();
    }

    /** App 内下载并安装：不打开浏览器，界面上不出现任何仓库地址。 */
    private void downloadAndInstall(cn.ztu.campus.update.UpdateChecker.Info info) {
        if (info.downloadUrl == null || info.downloadUrl.isEmpty()) {
            Toast.makeText(activity, "暂时拿不到更新包，请稍后再试", Toast.LENGTH_SHORT).show();
            return;
        }
        final android.app.ProgressDialog progress = new android.app.ProgressDialog(activity);
        progress.setTitle("正在下载更新");
        progress.setMessage("版本 " + info.version);
        progress.setProgressStyle(android.app.ProgressDialog.STYLE_HORIZONTAL);
        progress.setIndeterminate(false);
        progress.setMax(100);
        progress.setCancelable(false);
        progress.show();
        cn.ztu.campus.update.ApkUpdater.download(activity, info.downloadUrl, info.version,
                new cn.ztu.campus.update.ApkUpdater.Progress() {
                    @Override
                    public void onProgress(int percent) {
                        activity.runOnUiThread(() -> {
                            if (progress.isShowing()) progress.setProgress(percent);
                        });
                    }

                    @Override
                    public void onReady(java.io.File apk) {
                        activity.runOnUiThread(() -> {
                            if (progress.isShowing()) progress.dismiss();
                            cn.ztu.campus.update.ApkUpdater.install(activity, apk);
                        });
                    }

                    @Override
                    public void onFailed(String reason) {
                        activity.runOnUiThread(() -> {
                            if (progress.isShowing()) progress.dismiss();
                            Toast.makeText(activity, "下载失败：" + reason, Toast.LENGTH_LONG).show();
                        });
                    }
                });
    }

    private void showAbout() {
        dialog("关于昭院通", "昭院通 " + BuildConfig.VERSION_NAME + "\n\n一款面向昭通学院学习生活场景的独立校园助手，提供课表、考试、成绩与校园资讯。\n\n技术：Java · Android SDK · 本地 JSON 持久化\n\n本应用非学校官方产品。所有数据来自登录后的学校接口；未登录时不展示任何示例内容。");
    }

    private void dialog(String title, String message) {
        new AlertDialog.Builder(activity).setTitle(title).setMessage(message).setPositiveButton("知道了", null).show();
    }
}
