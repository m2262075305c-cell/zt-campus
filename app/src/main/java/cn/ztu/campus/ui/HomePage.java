package cn.ztu.campus.ui;

import android.app.AlertDialog;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.AdapterView;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import cn.ztu.campus.MainActivity;
import cn.ztu.campus.data.Identity;
import cn.ztu.campus.data.LocalStore;
import cn.ztu.campus.data.Models;
import cn.ztu.campus.data.NewsSource;
import cn.ztu.campus.data.Repository;

/**
 * 首页：今日课程、服务入口与校园快讯。
 *
 * 全部内容来自真实登录后的学校数据：姓名、班级、学号由 {@link Identity} 提供，
 * 课表来自教务/移动平台缓存，快讯来自学校资讯接口。未登录时只显示登录引导，
 * 不出现任何虚构的课程、通知或统计。
 */
public class HomePage implements Page {
    private final MainActivity activity;
    private final Repository repository;
    private final LocalStore store;
    private final NewsSource newsSource;
    private FrameLayout root;
    private RefreshLayout refresh;
    private ScrollView contentScroll;

    public HomePage(MainActivity activity, Repository repository) {
        this.activity = activity;
        this.repository = repository;
        this.store = new LocalStore(activity);
        this.newsSource = new NewsSource(activity);
    }

    @Override
    public View view() {
        if (root == null) root = new FrameLayout(activity);
        return root;
    }

    @Override
    public void onShow() {
        // 1.8.6 及以前的全局 news 桶只在这里迁移一次到默认 tab，之后展示一律按 tab 取。
        newsSource.migrateLegacyOnce();
        final int scrollY = contentScroll == null ? 0 : contentScroll.getScrollY();
        root.removeAllViews();
        refresh = new RefreshLayout(activity);
        refresh.setContent(build());
        refresh.setOnRefresh(() -> activity.forceSync(this::finishRefresh));
        root.addView(refresh, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        if (contentScroll != null) contentScroll.post(() -> contentScroll.scrollTo(0, scrollY));
    }

    /** 同步结束收起提示条（页面重建后新布局本来就是收起状态，这里只做兜底）。 */
    private void finishRefresh() {
        if (refresh != null) refresh.finishRefresh();
    }

    private View build() {
        ScrollView scroll = new ScrollView(activity);
        contentScroll = scroll;
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        LinearLayout main = Ui.linear(activity, true);
        main.setPadding(0, 0, 0, Ui.dp(activity, 22));
        scroll.addView(main);

        main.addView(buildHeader());

        Identity.Profile profile = Identity.of(activity);
        boolean loggedIn = profile.hasName();
        // 周次没拿到（教务未下发校历）时不猜今日课程，避免把第 1 周的课当成今天。
        boolean weekKnown = repository.weekKnown();

        List<Models.Course> today = weekKnown ? repository.todayCourses(activity) : new java.util.ArrayList<>();
        LinearLayout summary = Ui.card(activity);
        LinearLayout top = Ui.linear(activity, false);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.bold(activity, "今日课程", 17, Ui.TEXT), new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        String courseCount = !loggedIn ? "未登录" : !weekKnown ? "周次未同步"
                : today.isEmpty() ? "今日无课" : today.size() + " 门课";
        top.addView(Ui.pill(activity, courseCount,
                Ui.withAlpha(Ui.PRIMARY, 22), Ui.PRIMARY));
        if (loggedIn && weekKnown) {
            TextView weekSchedule = Ui.bold(activity, "周课表 ›", 12, Ui.PRIMARY);
            weekSchedule.setGravity(Gravity.CENTER);
            weekSchedule.setContentDescription("查看完整周课表");
            weekSchedule.setOnClickListener(v -> activity.switchTab(1));
            Ui.selectable(weekSchedule);
            LinearLayout.LayoutParams weekLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(activity, 48));
            weekLp.leftMargin = Ui.dp(activity, 6);
            top.addView(weekSchedule, weekLp);
        }
        summary.addView(top);
        summary.addView(Ui.caption(activity, semesterLine()));
        summary.addView(Ui.space(activity, 6));
        if (!loggedIn) {
            summary.addView(hint("登录后自动获取姓名、班级、学号与课表", "登录并同步", this::openLogin));
        } else if (!weekKnown) {
            summary.addView(hint("教务还没返回校历（学期开始日期），无法确定今天属于第几周，"
                    + "因此不猜今日课程。你可以到课表里选定真实教学周。",
                    "去「课表」选择教学周", () -> activity.switchTab(1)));
        } else if (today.isEmpty()) {
            TextView empty = Ui.text(activity, "今天没有课，可查看本周其他安排。", 14, Ui.MUTED);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, Ui.dp(activity, 14), 0, Ui.dp(activity, 12));
            summary.addView(empty);
        } else {
            // 今天有几节就列几节：截断会让人以为课少了，漏课比列表长更糟。
            for (int i = 0; i < today.size(); i++) summary.addView(courseLine(today.get(i)));
        }
        LinearLayout.LayoutParams summaryLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        summaryLp.setMargins(Ui.dp(activity, 16), Ui.dp(activity, -24), Ui.dp(activity, 16), 0);
        main.addView(summary, summaryLp);

        LinearLayout serviceTitle = Ui.linear(activity, false);
        serviceTitle.setGravity(Gravity.CENTER_VERTICAL);
        serviceTitle.addView(Ui.section(activity, "常用服务"), new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView allServices = Ui.bold(activity, "全部服务 ›", 12, Ui.PRIMARY);
        allServices.setGravity(Gravity.CENTER);
        allServices.setContentDescription("查看全部校园服务");
        allServices.setOnClickListener(v -> openServices());
        Ui.selectable(allServices);
        serviceTitle.addView(allServices);
        serviceTitle.setPadding(Ui.dp(activity, 18), Ui.dp(activity, 4), Ui.dp(activity, 12), 0);
        main.addView(serviceTitle);

        LinearLayout serviceGrid = Ui.card(activity);
        serviceGrid.setPadding(Ui.dp(activity, 6), Ui.dp(activity, 6),
                Ui.dp(activity, 6), Ui.dp(activity, 6));

        // 常用服务按真实使用频率排序：经常点的自动排到前面；从没点过时保持默认顺序。
        final String[] allKeys = {"schedule", "exams", "grades", "hotwater",
                "classroom", "evaluate", "academic", "contacts"};
        final String[] allNames = {"周课表", "考试安排", "成绩查询", "洗澡热水",
                "空闲教室", "学生评价", "学业概况", "班级通讯录"};
        final int[] allIcons = {cn.ztu.campus.R.drawable.ic_nav_schedule,
                cn.ztu.campus.R.drawable.ic_nav_exam,
                cn.ztu.campus.R.drawable.ic_nav_grades,
                cn.ztu.campus.R.drawable.ic_hotwater_water,
                cn.ztu.campus.R.drawable.ic_home_classroom,
                cn.ztu.campus.R.drawable.ic_home_evaluation,
                cn.ztu.campus.R.drawable.ic_nav_grades,
                cn.ztu.campus.R.drawable.ic_home_contacts};
        final int[] allColors = {0, 1, 2, 4, 1, 3, 5, 2};
        final Runnable[] allActions = {
                () -> activity.switchTab(1), () -> activity.switchTab(2),
                () -> activity.switchTab(3), this::openHotWater,
                () -> openJwxtNative("N2155"), () -> openJwxtNative("N401605"),
                this::openAcademic, this::openContacts};

        java.util.List<String> order = cn.ztu.campus.data.HomeServiceUsage.ranked(
                activity, java.util.Arrays.asList(allKeys));
        for (int rowStart = 0; rowStart < order.size(); rowStart += 4) {
            int size = Math.min(4, order.size() - rowStart);
            String[] names = new String[size];
            int[] icons = new int[size];
            int[] colors = new int[size];
            Runnable[] actions = new Runnable[size];
            for (int i = 0; i < size; i++) {
                String key = order.get(rowStart + i);
                int index = java.util.Arrays.asList(allKeys).indexOf(key);
                if (index < 0) index = 0;
                names[i] = allNames[index];
                icons[i] = allIcons[index];
                colors[i] = allColors[index];
                final Runnable action = allActions[index];
                final String usageKey = key;
                actions[i] = () -> {
                    cn.ztu.campus.data.HomeServiceUsage.record(activity, usageKey);
                    action.run();
                };
            }
            serviceGrid.addView(serviceRow(names, icons, colors, actions));
        }
        LinearLayout.LayoutParams serviceLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        serviceLp.setMargins(Ui.dp(activity, 16), 0, Ui.dp(activity, 16), Ui.dp(activity, 4));
        main.addView(serviceGrid, serviceLp);

        LinearLayout newsTitle = Ui.linear(activity, false);
        newsTitle.setGravity(Gravity.CENTER_VERTICAL);
        newsTitle.addView(Ui.section(activity, "教务通知"), new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView meta = Ui.text(activity, "教务处", 12, Ui.MUTED);
        newsTitle.addView(meta);
        newsTitle.setPadding(Ui.dp(activity, 18), Ui.dp(activity, 10), Ui.dp(activity, 18), 0);
        main.addView(newsTitle);

        // 当前 tab 要在选择器之前就定下来（局部变量不能先用后声明）。
        String newsTabId = newsSource.currentTabId();
        // 平台给了多个资讯 tab 才显示选择器（本校当前只有 1 个 tab：rss新闻）。
        List<String[]> newsTabs = newsSource.tabs();
        if (newsTabs.size() > 1) {
            String[] tabLabels = new String[newsTabs.size()];
            int selectedTab = 0;
            for (int i = 0; i < newsTabs.size(); i++) {
                tabLabels[i] = newsTabs.get(i)[1];
                if (newsTabs.get(i)[0].equals(newsTabId)) selectedTab = i;
            }
            final List<String[]> tabList = newsTabs;
            Spinner tabSpinner = Ui.spinner(activity, tabLabels);
            tabSpinner.setSelection(selectedTab, false);
            tabSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                    String next = tabList.get(position)[0];
                    if (!next.equals(newsSource.currentTabId())) {
                        newsSource.selectTab(next);
                        syncNews();
                    }
                }
                @Override public void onNothingSelected(AdapterView<?> parent) { }
            });
            LinearLayout tabRow = Ui.linear(activity, false);
            tabRow.setPadding(Ui.dp(activity, 18), 0, Ui.dp(activity, 18), Ui.dp(activity, 4));
            tabRow.addView(tabSpinner, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            main.addView(tabRow);
        }

        main.addView(eduNoticeSection());

        TextView footer = Ui.caption(activity, "昭院通 · 数据保存在本机 · 版本 "
                + cn.ztu.campus.BuildConfig.VERSION_NAME);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, Ui.dp(activity, 18), 0, 0);
        main.addView(footer);
        return scroll;
    }

    /**
     * 教务通知：数据来自教务处公开 RSS，取真实标题、日期与链接，不臆造内容。
     * 取不到时显示真实空态。
     */
    private View eduNoticeSection() {
        LinearLayout box = Ui.linear(activity, true);
        TextView state = Ui.caption(activity, "正在加载教务通知…");
        state.setPadding(Ui.dp(activity, 18), Ui.dp(activity, 6), Ui.dp(activity, 18), 0);
        box.addView(state);
        LinearLayout list = Ui.linear(activity, true);
        box.addView(list);
        new Thread(() -> {
            java.util.List<cn.ztu.campus.data.EduNotice.Item> items = new java.util.ArrayList<>();
            String error = null;
            java.net.HttpURLConnection conn = null;
            try {
                java.net.URL url = new java.net.URL(cn.ztu.campus.data.EduNotice.RSS_URL);
                conn = (java.net.HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(15000);
                conn.setRequestProperty("User-Agent", "ZTCampus");
                java.io.InputStream in = conn.getInputStream();
                java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
                byte[] chunk = new byte[4096];
                int n;
                while ((n = in.read(chunk)) > 0) buf.write(chunk, 0, n);
                in.close();
                items = cn.ztu.campus.data.EduNotice.parse(
                        new String(buf.toByteArray(), java.nio.charset.StandardCharsets.UTF_8));
            } catch (Exception e) {
                error = "教务通知加载失败，可下拉重试";
            } finally {
                if (conn != null) conn.disconnect();
            }
            final java.util.List<cn.ztu.campus.data.EduNotice.Item> result = items;
            final String failed = error;
            activity.runOnUiThread(() -> {
                list.removeAllViews();
                if (failed != null || result.isEmpty()) {
                    state.setText(failed != null ? failed : "暂无教务通知");
                    return;
                }
                state.setVisibility(View.GONE);
                int shown = 0;
                for (cn.ztu.campus.data.EduNotice.Item item : result) {
                    if (shown++ >= 6) break;
                    list.addView(eduNoticeCard(item));
                }
            });
        }).start();
        return box;
    }

    private View eduNoticeCard(cn.ztu.campus.data.EduNotice.Item item) {
        LinearLayout card = Ui.card(activity);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.dp(activity, 16), 0, Ui.dp(activity, 16), Ui.dp(activity, 8));
        card.setLayoutParams(lp);
        TextView title = Ui.bold(activity, item.title, 14, Ui.TEXT);
        title.setMaxLines(2);
        card.addView(title);
        if (!item.date.isEmpty()) {
            TextView date = Ui.caption(activity, item.date);
            date.setPadding(0, Ui.dp(activity, 4), 0, 0);
            card.addView(date);
        }
        if (!item.link.isEmpty()) {
            card.setOnClickListener(v -> activity.startActivity(
                    new android.content.Intent(activity, H5Activity.class)
                            .putExtra(H5Activity.EXTRA_TITLE, "教务通知")
                            .putExtra(H5Activity.EXTRA_URL,
                                    cn.ztu.campus.data.EduNotice.secureLink(item.link))));
            Ui.selectable(card);
        }
        card.setContentDescription(item.title);
        return card;
    }

    /** 顶部的学期 / 周次说明；没有真实学期数据时说明未同步。 */
    private String semesterLine() {
        String key = repository.currentSemesterKey();
        if (key == null || key.isEmpty()) return "尚未同步学期信息";
        String label = repository.semesterLabel(key);
        if (!repository.hasSemester(key) && repository.getCourses(activity).isEmpty()) {
            return label + " · 尚未同步课表";
        }
        if (!repository.weekKnown()) return label + " · 周次未同步（校历未下发）";
        return label + " · " + repository.weekLabel();
    }

    private String newsMetaLine() {
        String meta = newsSource.meta();
        String tabName = newsSource.currentTabName();
        if (meta.isEmpty()) return tabName;
        return tabName.isEmpty() ? meta : tabName + " · " + meta;
    }

    private View hint(String message, String action, Runnable run) {
        LinearLayout box = Ui.linear(activity, true);
        box.addView(Ui.text(activity, message, 14, Ui.TEXT));
        TextView button = Ui.button(activity, action);
        button.setOnClickListener(v -> run.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(activity, 12), 0, 0);
        box.addView(button, lp);
        return box;
    }

    private View buildHeader() {
        LinearLayout header = Ui.linear(activity, true);
        header.setPadding(Ui.dp(activity, 18), Ui.dp(activity, 8), Ui.dp(activity, 18), Ui.dp(activity, 36));
        header.setBackground(Ui.brandBackground(activity,
                new float[]{0, 0, 0, 0, 26, 26, 26, 26}));

        if (Ui.dynamicIslandEnabled) {
            boolean online = cn.ztu.campus.net.JwxtClient.hasSession();
            String status = online ? "教务在线" : "教务未连接";
            if (online) status += repository.weekKnown() ? " · " + repository.weekLabel() : " · 周次未同步";
            String sync = repository.lastSyncSummary();
            if (sync.isEmpty()) sync = "课表来源：" + repository.coursesSource();
            DynamicIslandView island = new DynamicIslandView(activity, status,
                    sync + "\n点按展开或收起", online);
            LinearLayout.LayoutParams islandLp = new LinearLayout.LayoutParams(
                    Ui.dp(activity, 218), Ui.dp(activity, 34));
            islandLp.gravity = Gravity.CENTER_HORIZONTAL;
            islandLp.setMargins(0, 0, 0, Ui.dp(activity, 10));
            header.addView(island, islandLp);
        }

        LinearLayout brand = Ui.linear(activity, false);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        TextView logo = Ui.bold(activity, "昭", 18, Ui.accentOnLight());
        logo.setGravity(Gravity.CENTER);
        logo.setContentDescription("昭院通");
        logo.setBackground(Ui.round(activity, Ui.WHITE, 12));
        installHiddenYuketang(logo);
        brand.addView(logo, new LinearLayout.LayoutParams(Ui.dp(activity, 38), Ui.dp(activity, 38)));
        Identity.Profile profile = Identity.of(activity);
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String greeting = hour < 11 ? "早上好" : hour < 14 ? "中午好" : hour < 18 ? "下午好" : "晚上好";
        String name = Identity.name(activity);
        LinearLayout names = Ui.linear(activity, true);
        names.setPadding(Ui.dp(activity, 10), 0, 0, 0);
        names.addView(Ui.bold(activity, greeting + "，" + (name.isEmpty() ? "同学" : name),
                20, Ui.WHITE));
        String date = new SimpleDateFormat("M月d日 EEEE", Locale.CHINA).format(new Date());
        String unit = profile.major.isEmpty() ? profile.department : profile.major;
        String subText = date + (profile.hasName()
                ? (unit.isEmpty() ? "" : " · " + unit)
                : " · 登录后同步个人课表");
        TextView sub = Ui.text(activity, subText, 10, Ui.withAlpha(Ui.WHITE, 205));
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        names.addView(sub);
        brand.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView notice = Ui.pill(activity, profile.hasName() ? "同步" : "登录",
                Ui.withAlpha(Ui.WHITE, 36), Ui.WHITE);
        notice.setContentDescription(profile.hasName() ? "立即同步课表、成绩与考试" : "登录学校账号");
        notice.setOnClickListener(v -> {
            if (profile.hasName()) {
                if (refresh != null) refresh.startRefresh();
            } else {
                openCasLogin();
            }
        });
        notice.setMinHeight(Ui.dp(activity, 48));
        Ui.selectable(notice);
        brand.addView(notice);
        header.addView(brand);
        return header;
    }

    private View courseLine(Models.Course course) {
        LinearLayout row = Ui.linear(activity, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(activity, 6), 0, Ui.dp(activity, 6));

        LinearLayout time = Ui.linear(activity, true);
        time.setGravity(Gravity.CENTER);
        time.setPadding(Ui.dp(activity, 3), Ui.dp(activity, 5),
                Ui.dp(activity, 3), Ui.dp(activity, 5));
        time.setBackground(Ui.round(activity, Ui.courseBg(course.colorIndex), 12));
        String range = course.sectionTime();
        String start = range;
        String end = "";
        int split = range.indexOf('-');
        if (split > 0) {
            start = range.substring(0, split);
            end = range.substring(split + 1);
        }
        time.addView(Ui.bold(activity, start.isEmpty() ? course.sectionText() : start,
                start.isEmpty() ? 12 : 14, Ui.courseFg(course.colorIndex)));
        if (!end.isEmpty()) time.addView(Ui.caption(activity, end));
        if (!range.isEmpty()) {
            time.addView(Ui.text(activity, course.sectionText(), 10,
                    Ui.courseFg(course.colorIndex)));
        }
        row.addView(time, new LinearLayout.LayoutParams(Ui.dp(activity, 62),
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout info = Ui.linear(activity, true);
        info.setPadding(Ui.dp(activity, 12), 0, 0, 0);
        TextView courseName = Ui.bold(activity, course.name, 15, Ui.TEXT);
        courseName.setMaxLines(2);
        courseName.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(courseName);
        String meta = join(course.teacher, course.room);
        if (!meta.isEmpty()) {
            TextView details = Ui.caption(activity, meta);
            details.setMaxLines(2);
            details.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(details);
        }
        row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.setOnClickListener(v -> showCourse(course));
        row.setContentDescription(course.name + "，" + course.sectionText()
                + (range.isEmpty() ? "" : "，" + range) + "，" + meta);
        Ui.selectable(row);
        return row;
    }

    private static String join(String a, String b) {
        boolean hasA = a != null && !a.isEmpty();
        boolean hasB = b != null && !b.isEmpty();
        if (hasA && hasB) return a + " · " + b;
        return hasA ? a : (hasB ? b : "");
    }

    private LinearLayout serviceRow(String[] names, int[] icons, int[] colors, Runnable[] actions) {
        LinearLayout row = Ui.linear(activity, false);
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            LinearLayout item = Ui.linear(activity, true);
            item.setGravity(Gravity.CENTER);
            item.setPadding(0, Ui.dp(activity, 8), 0, Ui.dp(activity, 8));
            ImageView icon = new ImageView(activity);
            icon.setImageResource(icons[i]);
            icon.setImageTintList(Ui.tint(Ui.courseFg(colors[i])));
            icon.setScaleType(ImageView.ScaleType.CENTER);
            icon.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 12),
                    Ui.dp(activity, 12), Ui.dp(activity, 12));
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            icon.setBackground(Ui.round(activity, Ui.courseBg(colors[i]), 16));
            item.addView(icon, new LinearLayout.LayoutParams(Ui.dp(activity, 46), Ui.dp(activity, 46)));
            TextView name = Ui.text(activity, names[i], 12, Ui.TEXT);
            name.setGravity(Gravity.CENTER);
            name.setMaxLines(1);
            name.setPadding(0, Ui.dp(activity, 6), 0, 0);
            item.addView(name);
            item.setOnClickListener(v -> actions[index].run());
            item.setContentDescription(names[index]);
            Ui.selectable(item);
            row.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        return row;
    }

    private View newsCard(Models.News news) {
        LinearLayout card = Ui.card(activity);
        LinearLayout meta = Ui.linear(activity, false);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        meta.addView(Ui.pill(activity, news.category, Ui.courseBg(news.id.hashCode()), Ui.courseFg(news.id.hashCode())));
        TextView date = Ui.caption(activity, news.date);
        date.setGravity(Gravity.END);
        meta.addView(date, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.addView(meta);
        TextView title = Ui.bold(activity, news.title, 15, Ui.TEXT);
        title.setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 5));
        card.addView(title);
        if (!news.summary.isEmpty()) card.addView(Ui.text(activity, news.summary, 13, Ui.MUTED));
        card.addView(Ui.caption(activity, "查看详情 ›"));
        card.setOnClickListener(v -> showNews(news));
        Ui.selectable(card);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.dp(activity, 16), 0, Ui.dp(activity, 16), Ui.dp(activity, 10));
        card.setLayoutParams(lp);
        return card;
    }

    private void showNews(Models.News news) {
        LinearLayout body = dialogBody();
        body.addView(Ui.pill(activity, news.category, Ui.courseBg(news.id.hashCode()), Ui.courseFg(news.id.hashCode())));
        body.addView(Ui.space(activity, 12));
        body.addView(Ui.bold(activity, news.title, 19, Ui.TEXT));
        if (!news.date.isEmpty()) body.addView(Ui.caption(activity, news.date));
        body.addView(Ui.space(activity, 12));
        body.addView(Ui.text(activity, news.content.isEmpty() ? news.summary : news.content, 15, Ui.TEXT));
        new AlertDialog.Builder(activity).setView(scroll(body)).setPositiveButton("知道了", null).show();
    }

    private void showCourse(Models.Course course) {
        showMessage(course.name, course.sectionText() + "  " + course.sectionTime()
                + "\n教师：" + course.teacher + "\n地点：" + course.room
                + "\n周次：" + course.weeksText());
    }

    private void syncNews() {
        android.widget.Toast.makeText(activity, "正在拉取校园快讯…", android.widget.Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            // 先拉学校配置的 tab，再按当前 tab 取新闻（原来写死 yyid="1"，本校实际 tabId 是 4）。
            newsSource.syncTabs();
            String message = newsSource.sync(newsSource.currentTabId());
            activity.runOnUiThread(() -> {
                if (message != null) {
                    android.widget.Toast.makeText(activity, message, android.widget.Toast.LENGTH_LONG).show();
                } else {
                    android.widget.Toast.makeText(activity, "未登录移动平台，无法拉取快讯",
                            android.widget.Toast.LENGTH_SHORT).show();
                }
                onShow();
            });
        }).start();
    }

    private void openCasLogin() {
        activity.startActivity(new android.content.Intent(activity, CasLoginActivity.class));
    }

    private void openApiSettings() {
        activity.startActivity(new android.content.Intent(activity, ApiSettingsActivity.class));
    }

    private void openLogin() {
        activity.startActivity(new android.content.Intent(activity, LoginActivity.class));
    }

    private void openContacts() {
        activity.startActivity(new android.content.Intent(activity, ContactsActivity.class));
    }

    private void openServices() {
        activity.startActivity(new android.content.Intent(activity, CampusServicesActivity.class));
    }

    private void openHotWater() {
        activity.startActivity(new android.content.Intent(activity, HotWaterActivity.class));
    }

    private void openYuketang() {
        activity.startActivity(new android.content.Intent(activity, YuketangActivity.class));
    }

    /** 雨课堂隐藏入口：按住首页“昭”字满 5 秒，中途抬起或取消均不触发。 */
    private void installHiddenYuketang(TextView logo) {
        final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
        final Runnable[] pending = new Runnable[1];
        logo.setOnClickListener(v -> { });
        logo.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                pending[0] = () -> {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    openYuketang();
                };
                v.setPressed(true);
                handler.postDelayed(pending[0], 5000L);
            } else if (action == android.view.MotionEvent.ACTION_UP
                    || action == android.view.MotionEvent.ACTION_CANCEL) {
                if (pending[0] != null) handler.removeCallbacks(pending[0]);
                pending[0] = null;
                v.setPressed(false);
                if (action == android.view.MotionEvent.ACTION_UP) v.performClick();
            }
            return true;
        });
    }

    private void openAcademic() {
        activity.startActivity(new android.content.Intent(activity, JwxtAcademicActivity.class));
    }

    private void openJwxtNative(String code) {
        activity.startActivity(new android.content.Intent(activity, JwxtNativeActivity.class)
                .putExtra(JwxtNativeActivity.EXTRA_CODE, code));
    }

    private void showSyncInfo() {
        String meta = repository.lastSyncSummary();
        Identity.Profile profile = Identity.of(activity);
        StringBuilder sb = new StringBuilder();
        if (profile.hasName()) {
            sb.append("身份：").append(profile.name).append("\n");
            if (!profile.className.isEmpty()) sb.append("班级：").append(profile.className).append("\n");
            if (!profile.studentId.isEmpty()) sb.append("学号：").append(profile.maskedStudentId()).append("\n");
            sb.append("来源：").append(profile.source).append("\n\n");
        } else {
            sb.append("当前未登录，暂无姓名、班级、学号。\n\n");
        }
        sb.append("课表：").append(repository.coursesSource());
        String semester = repository.currentSemesterKey();
        if (semester != null && !semester.isEmpty()) {
            sb.append(" · ").append(repository.semesterLabel(semester));
        }
        String coursesMeta = repository.coursesMeta();
        if (!coursesMeta.isEmpty()) sb.append("\n").append(coursesMeta);
        sb.append("\n\n最近同步：").append(meta.isEmpty() ? "尚未同步" : meta);
        showMessage("同步状态", sb.toString());
    }

    private void showAbout() {
        showMessage("关于昭院通", "昭院通 " + cn.ztu.campus.BuildConfig.VERSION_NAME
                + "\n\n面向昭通学院学习生活的独立校园助手。\n\n"
                + "本应用不是学校官方产品。所有课程、考试、成绩、快讯都来自登录后的学校接口，"
                + "未登录时不展示任何示例数据。");
    }

    private LinearLayout dialogBody() {
        LinearLayout body = Ui.linear(activity, true);
        body.setPadding(Ui.dp(activity, 22), Ui.dp(activity, 18), Ui.dp(activity, 22), Ui.dp(activity, 8));
        return body;
    }

    private ScrollView scroll(LinearLayout body) {
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(body);
        return scroll;
    }

    private void showMessage(String title, String message) {
        LinearLayout body = dialogBody();
        body.addView(Ui.bold(activity, title, 19, Ui.TEXT));
        body.addView(Ui.space(activity, 12));
        body.addView(Ui.text(activity, message, 15, Ui.TEXT));
        new AlertDialog.Builder(activity).setView(scroll(body)).setPositiveButton("知道了", null).show();
    }
}
