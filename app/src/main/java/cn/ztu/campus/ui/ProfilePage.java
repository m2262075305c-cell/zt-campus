package cn.ztu.campus.ui;

import android.app.AlertDialog;
import android.content.Intent;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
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
    private ScrollView contentScroll;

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
        final int scrollY = contentScroll == null ? 0 : contentScroll.getScrollY();
        root.removeAllViews();
        root.addView(build(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        if (contentScroll != null) contentScroll.post(() -> contentScroll.scrollTo(0, scrollY));
    }

    private View build() {
        ScrollView scroll = new ScrollView(activity);
        contentScroll = scroll;
        LinearLayout main = Ui.linear(activity, true);
        main.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 16), Ui.dp(activity, 16), Ui.dp(activity, 22));
        scroll.addView(main);
        main.addView(profileCard());

        main.addView(Ui.section(activity, "偏好设置"));
        LinearLayout preferences = Ui.card(activity);
        preferences.addView(actionRow("界面主题", Ui.themeName(Ui.theme())
                + " · 点击预览并切换", this::showThemePicker));
        preferences.addView(Ui.divider(activity));
        preferences.addView(islandSwitchRow());
        preferences.addView(Ui.divider(activity));
        preferences.addView(switchRow("显示周末课程", "在课表中展示周六、周日", "show_weekend", true));
        preferences.addView(Ui.divider(activity));
        preferences.addView(courseReminderRow());
        preferences.addView(Ui.divider(activity));
        preferences.addView(classProgressRow());
        preferences.addView(Ui.divider(activity));
        preferences.addView(actionRow("系统通知设置", "管理考试提醒与通知权限", this::openNotificationSettings));
        main.addView(preferences);

        main.addView(Ui.section(activity, "校园服务"));
        LinearLayout campusServices = Ui.card(activity);
        addAction(campusServices, actionRow("全部校园服务", "按分类浏览，或搜索空教室、选课、热水等服务",
                this::openServices));
        addAction(campusServices, actionRow("热水", "查余额、开关热水设备（趣智校园）", this::openHotWater));
        addAction(campusServices, actionRow("班级通讯录", "同步本班同学名单、院系与联系方式", this::openContacts));
        addAction(campusServices, actionRow("任课教师", "本学期任课教师与联系方式", this::openTeachers));
        addAction(campusServices, actionRow("学业概况", "GPA、修读门数与学分统计", this::openAcademic));
        main.addView(campusServices);

        main.addView(Ui.section(activity, "账号与数据"));
        LinearLayout account = Ui.card(activity);
        addAction(account, actionRow("统一身份认证登录教务",
                "同步真实课表、成绩与考试；密码只在校方页面输入", this::openCasLogin));
        addAction(account, actionRow("数据源与同步状态", dataSourceSubtitle(), this::showDataSource));
        addAction(account, actionRow("清空自定义课程", "只清空自己添加的课程", this::confirmClearCourses));
        addAction(account, actionRow("清空缓存",
                "清除已同步内容，保留登录和自定义课程", this::confirmClearCache));
        addAction(account, actionRow("重置所有数据", "清空全部本地数据并退出登录，不可撤销",
                this::confirmResetAll, true));
        main.addView(account);

        main.addView(Ui.section(activity, "支持与关于"));
        LinearLayout support = Ui.card(activity);
        // 「高级设置与诊断」只给开发者：仅 debug 变体显示，正式包不出现该入口。
        if (BuildConfig.DEBUG) {
            addAction(support, actionRow("高级设置与诊断", "仅在连接异常或需要排查时使用",
                    this::openApiSettings));
        }
        addAction(support, actionRow("隐私政策", "信息处理、设备权限与第三方 SDK", this::showPrivacy));
        addAction(support, actionRow("用户使用协议", "服务规则、热水设备与充值说明", this::showUserAgreement));
        addAction(support, actionRow("检查更新", "当前版本 " + BuildConfig.VERSION_NAME,
                this::checkUpdateManually));
        addAction(support, actionRow("关于昭院通", "版本 " + BuildConfig.VERSION_NAME + " · 独立开发",
                this::showAbout));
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
        card.setPadding(Ui.dp(activity, 20), Ui.dp(activity, 18),
                Ui.dp(activity, 20), Ui.dp(activity, 16));
        card.setBackground(Ui.brandBackground(activity, 20));
        card.setElevation(Ui.dp(activity, 3));
        Identity.Profile profile = Identity.of(activity);

        LinearLayout heading = Ui.linear(activity, false);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.addView(Ui.bold(activity, "我的校园身份", 12, Ui.withAlpha(Ui.WHITE, 195)),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView status = Ui.pill(activity, profile.hasName() ? "身份已同步" : "未登录",
                Ui.withAlpha(Ui.WHITE, 32), Ui.WHITE);
        heading.addView(status);
        card.addView(heading);

        LinearLayout row = Ui.linear(activity, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(activity, 14), 0, 0);
        TextView avatar = Ui.bold(activity, Identity.initial(activity), 24, Ui.accentOnLight());
        avatar.setGravity(Gravity.CENTER);
        android.graphics.drawable.LayerDrawable avatarRing = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{
                        Ui.round(activity, Ui.withAlpha(Ui.WHITE, 62), 40),
                        Ui.round(activity, Ui.WHITE, 40)});
        int ringInset = Ui.dp(activity, 3);
        avatarRing.setLayerInset(1, ringInset, ringInset, ringInset, ringInset);
        avatar.setBackground(avatarRing);
        row.addView(avatar, new LinearLayout.LayoutParams(Ui.dp(activity, 64), Ui.dp(activity, 64)));
        LinearLayout info = Ui.linear(activity, true);
        info.setPadding(Ui.dp(activity, 14), 0, 0, 0);
        TextView name = Ui.bold(activity, profile.hasName() ? profile.name : "未登录", 22, Ui.WHITE);
        name.setMaxLines(1);
        name.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(name);
        TextView className = Ui.text(activity, profile.hasName() && !profile.className.isEmpty()
                ? profile.className : "登录后自动获取班级与专业", 13, Ui.withAlpha(Ui.WHITE, 220));
        className.setMaxLines(2);
        className.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(className);
        info.addView(Ui.text(activity, Identity.sourceLabel(activity), 11, Ui.withAlpha(Ui.WHITE, 175)));
        row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.addView(row);

        LinearLayout action = Ui.linear(activity, false);
        action.setGravity(Gravity.CENTER_VERTICAL);
        action.setPadding(Ui.dp(activity, 14), 0, Ui.dp(activity, 12), 0);
        action.setBackground(Ui.round(activity, Ui.withAlpha(Ui.WHITE, 30), 14,
                Ui.withAlpha(Ui.WHITE, 48), 1));
        action.setContentDescription(profile.hasName() ? "查看身份信息" : "登录并同步校园数据");
        action.setOnClickListener(v -> {
            if (profile.hasName()) showIdentity();
            else openLogin();
        });
        action.addView(Ui.bold(activity, profile.hasName() ? "查看身份信息" : "登录并同步校园数据",
                13, Ui.WHITE), new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        action.addView(Ui.text(activity, "›", 25, Ui.withAlpha(Ui.WHITE, 225)));
        Ui.selectable(action);
        LinearLayout.LayoutParams actionLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 48));
        actionLp.topMargin = Ui.dp(activity, 16);
        card.addView(action, actionLp);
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
        GlassDialog dialog = new GlassDialog(activity)
                .title("退出登录")
                .bodyText("退出后不再显示姓名、班级与学号，已同步的课表与成绩仍保留在本机。");
        GlassSlideToConfirm slider = new GlassSlideToConfirm(activity);
        slider.setLabel("滑动确认退出");
        slider.setOnConfirmListener(() -> {
            dialog.dismiss();
            new cn.ztu.campus.net.ApiConfig(activity).clearSession();
            cn.ztu.campus.net.SessionRenewer.reset();
            cn.ztu.campus.net.JwxtClient.logout();
            Identity.clear(activity);
            onShow();
            GlassToast.show(activity, "已退出登录");
            activity.runLoginGate();
        });
        dialog.body(slider);
        TextView cancel = Ui.text(activity, "取消", 14, Ui.MUTED);
        cancel.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 8),
                Ui.dp(activity, 12), Ui.dp(activity, 8));
        cancel.setOnClickListener(v -> dialog.dismiss());
        Ui.selectable(cancel);
        dialog.actions(cancel);
        dialog.show();
    }

    /** 首页灵动状态条只显示真实连接与同步信息，可由用户完全关闭。 */
    private View islandSwitchRow() {
        LinearLayout row = Ui.linear(activity, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 10));
        LinearLayout text = Ui.linear(activity, true);
        text.addView(Ui.bold(activity, "首页灵动状态条", 14, Ui.TEXT));
        text.addView(Ui.caption(activity, "点按查看教务连接与同步状态"));
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        GlassSwitch toggle = new GlassSwitch(activity);
        toggle.setContentDescription("首页灵动状态条");
        toggle.setChecked(Ui.dynamicIslandEnabled);
        toggle.setOnCheckedChangeListener((button, checked) -> {
            Ui.setDynamicIslandEnabled(activity, checked);
            GlassToast.show(activity, checked ? "已开启首页灵动状态条" : "已关闭首页灵动状态条");
        });
        row.addView(toggle);
        return row;
    }

    /**
     * 课前提醒开关（1.9.64）：开课前 15 分钟弹系统通知，只排今明两天的课。
     * 关闭时把已排的闹钟一并撤掉；开启时立刻按当前课表重排。
     */
    private View courseReminderRow() {
        LinearLayout row = Ui.linear(activity, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 10));
        LinearLayout text = Ui.linear(activity, true);
        text.addView(Ui.bold(activity, "课前提醒", 14, Ui.TEXT));
        text.addView(Ui.caption(activity, "开课前 15 分钟弹通知，按当天课表自动更新"));
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        GlassSwitch toggle = new GlassSwitch(activity);
        toggle.setContentDescription("课前提醒");
        toggle.setChecked(cn.ztu.campus.reminder.CourseReminderHelper.isEnabled(activity));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            cn.ztu.campus.reminder.CourseReminderHelper.setEnabled(activity, checked);
            if (checked) {
                int armed = cn.ztu.campus.reminder.CourseReminderHelper.rescheduleUpcoming(activity);
                GlassToast.show(activity, armed > 0
                        ? "已开启课前提醒，今明两天共排了 " + armed + " 节"
                        : "已开启课前提醒（今明没有待上课的课程）");
            } else {
                // 关闭要把已排的闹钟一并撤掉，只存状态不撤闹钟就是「关了还响」。
                cn.ztu.campus.reminder.CourseReminderHelper.cancelAll(activity);
                GlassToast.show(activity, "已关闭课前提醒");
            }
        });
        row.addView(toggle);
        return row;
    }

    /**
     * 上课进行态开关（1.9.64）：上课期间通知栏常驻「还剩 N 分钟」进度卡，
     * 倒数由系统 Chronometer 刷新，App 不常驻、不耗电。默认关闭。
     */
    private View classProgressRow() {
        LinearLayout row = Ui.linear(activity, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 10));
        LinearLayout text = Ui.linear(activity, true);
        text.addView(Ui.bold(activity, "上课进行态", 14, Ui.TEXT));
        text.addView(Ui.caption(activity, "上课期间通知栏常驻剩余时间，默认关闭"));
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        GlassSwitch toggle = new GlassSwitch(activity);
        toggle.setContentDescription("上课进行态");
        toggle.setChecked(cn.ztu.campus.reminder.ClassProgressHelper.isEnabled(activity));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            cn.ztu.campus.reminder.ClassProgressHelper.setEnabled(activity, checked);
            if (checked) {
                int armed = cn.ztu.campus.reminder.ClassProgressHelper.rescheduleToday(activity);
                GlassToast.show(activity, armed > 0
                        ? "已开启上课进行态，今天共排了 " + armed + " 个边界"
                        : "已开启上课进行态（今天没有进行中的课程）");
            } else {
                // 关闭同时撤掉边界闹钟与常驻卡。
                cn.ztu.campus.reminder.ClassProgressHelper.cancelAll(activity);
                GlassToast.show(activity, "已关闭上课进行态");
            }
        });
        row.addView(toggle);
        return row;
    }

    /** 带色板预览的主题选择器；选择保存在全局 UI 偏好，不按账号清除。 */
    private void showThemePicker() {
        LinearLayout body = Ui.linear(activity, true);
        body.setPadding(Ui.dp(activity, 8), Ui.dp(activity, 4),
                Ui.dp(activity, 8), Ui.dp(activity, 4));
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(body);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("选择喜欢的界面")
                .setView(scroll)
                .setNegativeButton("取消", null)
                .create();
        for (String id : Ui.themeIds()) body.addView(themeOption(id, dialog));
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(Ui.round(activity, Ui.SURFACE, 24));
        }
    }

    private View themeOption(String id, AlertDialog dialog) {
        boolean selected = Ui.theme().equals(id);
        LinearLayout card = Ui.card(activity);
        card.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 12),
                Ui.dp(activity, 12), Ui.dp(activity, 12));
        if (selected) card.setBackground(Ui.round(activity, Ui.SURFACE, 16, Ui.PRIMARY, 2));
        LinearLayout row = Ui.linear(activity, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        View swatch = new View(activity);
        swatch.setBackground(Ui.previewBackground(activity, id));
        row.addView(swatch, new LinearLayout.LayoutParams(Ui.dp(activity, 72), Ui.dp(activity, 52)));
        LinearLayout labels = Ui.linear(activity, true);
        labels.setPadding(Ui.dp(activity, 14), 0, 0, 0);
        labels.addView(Ui.bold(activity, Ui.themeName(id), 15, Ui.TEXT));
        labels.addView(Ui.caption(activity, Ui.themeDescription(id)));
        row.addView(labels, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(Ui.text(activity, selected ? "✓" : "›", 22,
                selected ? Ui.PRIMARY : Ui.MUTED));
        card.addView(row);
        card.setOnClickListener(v -> {
            Ui.setTheme(activity, id);
            dialog.dismiss();
            activity.applyTheme();
            Toast.makeText(activity, "已切换为「" + Ui.themeName(id) + "」", Toast.LENGTH_SHORT).show();
        });
        Ui.selectable(card);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(activity, 6), 0, Ui.dp(activity, 6));
        card.setLayoutParams(lp);
        return card;
    }

    private View switchRow(String title, String subtitle, String key, boolean fallback) {
        LinearLayout row = Ui.linear(activity, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 10));
        LinearLayout text = Ui.linear(activity, true);
        text.addView(Ui.bold(activity, title, 14, Ui.TEXT));
        text.addView(Ui.caption(activity, subtitle));
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        GlassSwitch toggle = new GlassSwitch(activity);
        toggle.setContentDescription(title);
        toggle.setChecked(store.getBool(key, fallback));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            store.putBool(key, checked);
            GlassToast.show(activity, checked ? "已开启" : "已关闭");
        });
        row.addView(toggle);
        return row;
    }

    private View actionRow(String title, String subtitle, Runnable action) {
        return actionRow(title, subtitle, action, false);
    }

    private View actionRow(String title, String subtitle, Runnable action, boolean danger) {
        LinearLayout row = Ui.linear(activity, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(activity, 12), 0, Ui.dp(activity, 12));
        LinearLayout text = Ui.linear(activity, true);
        text.addView(Ui.bold(activity, title, 14, danger ? Ui.RED : Ui.TEXT));
        text.addView(Ui.caption(activity, subtitle));
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(Ui.text(activity, "›", 23, danger ? Ui.RED : Ui.MUTED));
        row.setContentDescription(title + "，" + subtitle);
        row.setOnClickListener(v -> action.run());
        Ui.selectable(row);
        return row;
    }

    private void addAction(LinearLayout card, View row) {
        if (card.getChildCount() > 0) card.addView(Ui.divider(activity));
        card.addView(row);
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

    private void openServices() {
        activity.startActivity(new Intent(activity, CampusServicesActivity.class));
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
        AlertDialog resetDialog = new AlertDialog.Builder(activity).setTitle("重置所有数据")
                .setMessage("会删除全部本地数据（自定义课程、偏好、提醒、已同步缓存、"
                        + "热水账号、设备绑定和本地订单状态）并退出登录。\n\n"
                        + "重置不会关闭真实水阀或撤销订单；如有正在使用的热水，请先完成关水。"
                        + "此操作不可撤销。")
                .setNegativeButton("取消", null)
                .setPositiveButton("重置", (dialog, which) -> {
                    cn.ztu.campus.net.ApiConfig cfg = new cn.ztu.campus.net.ApiConfig(activity);
                    cfg.clearSession();
                    cn.ztu.campus.net.SessionRenewer.reset();
                    cn.ztu.campus.net.JwxtClient.logout();
                    new cn.ztu.campus.data.HotWaterStore(activity).clear();
                    cn.ztu.campus.data.HotWaterSessionStore.clearAll(activity);
                    Identity.clear(activity);
                    store.wipeAll();
                    repository.clearRemoteCache();
                    onShow();
                    Toast.makeText(activity, "已重置为初始状态", Toast.LENGTH_SHORT).show();
                    // 1.9.11：重置等于退出登录，同样立即门禁。
                    activity.runLoginGate();
                }).show();
        resetDialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(Ui.RED);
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
        AgreementDialog.showPrivacy(activity);
    }

    private void showUserAgreement() {
        AgreementDialog.showUserAgreement(activity);
    }

    // ───────────────────────── 更新检查（1.9.14） ─────────────────────────

    /**
     * 手动检查更新：用户点「检查更新」时忽略 24 小时节流，并给出明确反馈
     * （有新版 → 弹窗；已是最新 → Toast；检查失败 → 也明确说是网络问题）。
     */
    private void checkUpdateManually() {
        Toast.makeText(activity, "正在检查更新…", Toast.LENGTH_SHORT).show();
        cn.ztu.campus.update.UpdateChecker.check(activity, true, (info, error) -> {
            if (info == null) {
                // 无新版与检查失败必须区分，不能把所有异常都误报成「已是最新」。
                String message = error == null || error.isEmpty()
                        ? "已是最新版本（" + BuildConfig.VERSION_NAME + "）"
                        : cn.ztu.campus.update.UpdateDisplayPolicy.checkFailureMessage();
                Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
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
        String notes = cn.ztu.campus.update.UpdateDisplayPolicy.releaseNotes(info.notes);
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

    /** App 内下载并安装；失败时只提供应用内重试。 */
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
                info.downloadSize, info.downloadSha256,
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
                            showUpdateDownloadFailed(info);
                        });
                    }
                });
    }

    private void showUpdateDownloadFailed(cn.ztu.campus.update.UpdateChecker.Info info) {
        new AlertDialog.Builder(activity)
                .setTitle("更新包下载失败")
                .setMessage(cn.ztu.campus.update.UpdateDisplayPolicy.downloadFailureMessage())
                .setPositiveButton("重试", (d, w) -> downloadAndInstall(info))
                .setNegativeButton("取消", null)
                .show();
    }

    private void showAbout() {
        dialog("关于昭院通", "昭院通 " + BuildConfig.VERSION_NAME + "\n\n一款面向昭通学院学习生活场景的独立校园助手，提供课表、考试、成绩与校园资讯。\n\n技术：Java · Android SDK · 本地 JSON 持久化\n\n本应用非学校官方产品。所有数据来自登录后的学校接口；未登录时不展示任何示例内容。");
    }

    private void dialog(String title, String message) {
        new AlertDialog.Builder(activity).setTitle(title).setMessage(message).setPositiveButton("知道了", null).show();
    }
}
