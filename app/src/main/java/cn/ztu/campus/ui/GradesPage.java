package cn.ztu.campus.ui;

import android.app.AlertDialog;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

import cn.ztu.campus.MainActivity;
import cn.ztu.campus.data.Models;
import cn.ztu.campus.data.Repository;

/**
 * 成绩页：按学期统计加权平均分、GPA、学分及分数段分布。
 *
 * 成绩只来自教务系统/移动平台同步。没有任何学期或成绩时显示空状态与登录入口，
 * 不会用虚构分数填充页面。
 */
public class GradesPage implements Page {
    private final MainActivity activity;
    private final Repository repository;
    private FrameLayout root;
    private RefreshLayout refresh;
    private ScrollView contentScroll;
    private String semester = "";
    /** 个人修读年级筛选：空串 = 全部；非空值为学年起始年，例如大二=2026。 */
    private String gradeFilter = "";
    /** 选中过滤时的「身份 + 入学年级」上下文；身份变化即清空过滤（B-5）。 */
    private String filterContext = "";

    /** 自动同步状态：避免每次重建页面都重复打教务。 */
    private static boolean autoSyncing;
    private static long lastAutoSyncMs;
    /** 页面级单线程执行器：整页复用一条线程，onDestroy 时关闭，不再每次新建线程池。 */
    private static java.util.concurrent.ExecutorService worker;

    public GradesPage(MainActivity activity, Repository repository) {
        this.activity = activity;
        this.repository = repository;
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
        refresh = new RefreshLayout(activity);
        refresh.setContent(build());
        refresh.setOnRefresh(() -> activity.forceSync(() -> {
            if (refresh != null) refresh.finishRefresh();
        }));
        root.addView(refresh, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        if (contentScroll != null) contentScroll.post(() -> contentScroll.scrollTo(0, scrollY));
        maybeAutoSync();
    }

    /**
     * 只要教务已登录（Cookie 可用），进成绩页就自动导出，不需要手动点。
     * 60 秒内只自动跑一次，避免页面重建时反复请求。
     */
    private void maybeAutoSync() {
        try {
            if (autoSyncing) return;
            if (!cn.ztu.campus.net.JwxtClient.hasSession()) return;
            if (System.currentTimeMillis() - lastAutoSyncMs < 60_000L) return;
            autoSyncing = true;
            lastAutoSyncMs = System.currentTimeMillis();
            worker().execute(() -> {
                cn.ztu.campus.net.JwxtClient.Result result =
                        cn.ztu.campus.net.JwxtClient.syncGrades(activity);
                autoSyncing = false;
                activity.runOnUiThread(() -> {
                    if (result.ok) {
                        android.widget.Toast.makeText(activity,
                                "已自动从教务导出 " + result.count + " 条成绩", android.widget.Toast.LENGTH_SHORT).show();
                        onShow();
                    }
                });
            });
        } catch (Exception ignored) {
            autoSyncing = false;
        }
    }

    /** 复用同一条后台线程（多次进页面不再泄漏线程池）。 */
    private static synchronized java.util.concurrent.ExecutorService worker() {
        if (worker == null || worker.isShutdown()) {
            worker = java.util.concurrent.Executors.newSingleThreadExecutor();
        }
        return worker;
    }

    /** 页面销毁时由 MainActivity 调用：关闭后台线程并复位自动同步标记。 */
    public static synchronized void shutdown() {
        if (worker != null) {
            worker.shutdownNow();
            worker = null;
        }
        autoSyncing = false;
    }

    private View build() {
        // B-5：身份或入学年级变了就清掉过滤；年级与学期是两个独立筛选维度。
        String currentContext = currentFilterContext();
        if (cn.ztu.campus.data.GradeFilterPolicy.shouldReset(filterContext, currentContext, gradeFilter)) {
            gradeFilter = "";
            filterContext = "";
        }

        List<String> keys = repository.semesters();
        String enrollmentYear = cn.ztu.campus.data.Identity.of(activity).gradeYear;
        List<String[]> gradeYears = cn.ztu.campus.data.GradeFilterPolicy
                .personalGradeYears(keys, enrollmentYear);
        LinearLayout main = Ui.linear(activity, true);
        LinearLayout toolbar = Ui.linear(activity, false);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(Ui.dp(activity, 18), Ui.dp(activity, 14), Ui.dp(activity, 18), Ui.dp(activity, 8));
        LinearLayout titles = Ui.linear(activity, true);
        titles.addView(Ui.title(activity, "成绩分析"));
        String filterCaption = gradeFilterCaption(gradeYears);
        titles.addView(Ui.caption(activity, filterCaption.isEmpty() ? "按课程学分加权计算" : filterCaption));
        toolbar.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        if (!TextUtils.isEmpty(gradeFilter)) {
            List<String> filtered = new java.util.ArrayList<>();
            for (String key : keys) {
                // 学期 key 形如 2026-2027-1；个人大二（2025 级）对应 2026-2027。
                if (key.startsWith(gradeFilter + "-")) filtered.add(key);
            }
            if (filtered.isEmpty()) {
                gradeFilter = "";
            } else {
                keys = filtered;
            }
        }
        List<Models.Grade> allGrades = null;
        if (keys.isEmpty()) {
            main.addView(toolbar);
            ScrollView scroll = new ScrollView(activity);
            contentScroll = scroll;
            LinearLayout list = Ui.linear(activity, true);
            list.setPadding(Ui.dp(activity, 16), 0, Ui.dp(activity, 16), Ui.dp(activity, 20));
            list.addView(emptyState());
            scroll.addView(list);
            main.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            return main;
        }

        // 默认落在「当前教学学期」（教务同步时写进 semester 指针），没有就取最近一个学期。
        if (TextUtils.isEmpty(semester)) semester = repository.currentSemesterKey();
        if (!keys.contains(semester)) semester = keys.get(0);
        String[] labels = new String[keys.size()];
        for (int i = 0; i < keys.size(); i++) labels[i] = repository.semesterLabel(keys.get(i));
        final List<String> semesterKeys = keys;
        Spinner spinner = Ui.spinner(activity, labels);
        spinner.setSelection(Math.max(0, semesterKeys.indexOf(semester)), false);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position < semesterKeys.size()) {
                    String selected = semesterKeys.get(position);
                    if (!semester.equals(selected)) {
                        semester = selected;
                        onShow();
                    }
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        // 学期下拉单独占一行：和标题挤在同一行时，「2026-2027学年 秋季学期」会被标题顶掉、右侧被裁。
        LinearLayout toolbarWrap = Ui.linear(activity, true);
        toolbarWrap.addView(toolbar);
        LinearLayout spinnerRow = Ui.linear(activity, false);
        spinnerRow.setGravity(Gravity.CENTER_VERTICAL);
        spinnerRow.setPadding(Ui.dp(activity, 18), 0, Ui.dp(activity, 18), Ui.dp(activity, 6));
        // 年级按本人真实入学年级和已有成绩学期计算，不使用全校公共课表年级字典。
        if (!gradeYears.isEmpty()) {
            String[] yearLabels = new String[gradeYears.size() + 1];
            yearLabels[0] = "全部";
            int selected = 0;
            for (int i = 0; i < gradeYears.size(); i++) {
                yearLabels[i + 1] = gradeYears.get(i)[0];
                if (gradeYears.get(i)[1].equals(gradeFilter)) selected = i + 1;
            }
            final List<String[]> yearList = gradeYears;
            Spinner yearSpinner = Ui.spinner(activity, yearLabels);
            yearSpinner.setSelection(selected, false);
            yearSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                    String next = position == 0 ? "" : yearList.get(position - 1)[1];
                    if (!next.equals(gradeFilter)) {
                        gradeFilter = next;
                        // 年级与学期独立；之后身份或入学年级变化才自动清空。
                        filterContext = currentFilterContext();
                        onShow();
                    }
                }
                @Override public void onNothingSelected(AdapterView<?> parent) { }
            });
            // 年级名短（大一/大二），给它 4 成宽度，学期标签才不至于被截成「2026-2027学年 秋季..」
            spinnerRow.addView(yearSpinner, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f));
        }
        spinnerRow.addView(spinner, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.6f));
        toolbarWrap.addView(spinnerRow);
        main.addView(toolbarWrap);

        List<Models.Grade> grades = repository.getGrades(semester);
        allGrades = grades;
        // 只有教务给了数值成绩的课程才进加权统计：等级制（优/合格）不能编成 90/60 分。
        double totalCredits = 0, weightedScore = 0, scoreCredits = 0;
        double pointCredits = 0, weightedPoints = 0;
        boolean anySchoolPoint = false, anyEstimatedPoint = false;
        int passed = 0, numeric = 0;
        for (Models.Grade grade : grades) {
            totalCredits += grade.credit;
            if (grade.hasNumericScore()) {
                numeric++;
                weightedScore += grade.score * grade.credit;
                scoreCredits += grade.credit;
                if (grade.score >= 60) passed++;
            } else if (grade.credit > 0 && grade.hasSchoolPoint() && grade.schoolPoint > 0) {
                // 等级制课程教务仍可能给绩点：这种情况按教务绩点计入 GPA。
                passed++;
            }
            if (grade.credit > 0 && (grade.hasSchoolPoint() || grade.hasNumericScore())) {
                weightedPoints += grade.gradePoint() * grade.credit;
                pointCredits += grade.credit;
                if (grade.hasSchoolPoint()) anySchoolPoint = true;
                else if (grade.hasNumericScore()) anyEstimatedPoint = true;
            }
        }
        double average = scoreCredits == 0 ? 0 : weightedScore / scoreCredits;
        double gpa = pointCredits == 0 ? 0 : weightedPoints / pointCredits;
        // 学分绩合计：累加教务下发的 xfjd；没有就用 绩点×学分 累加，并标记为推算值。
        double creditPointTotal = 0;
        boolean anyRealCreditPoint = false, anyComputedCreditPoint = false;
        for (Models.Grade grade : grades) {
            double value = grade.creditPointOrCompute();
            if (value < 0) continue;
            creditPointTotal += value;
            if (grade.hasCreditPoint()) anyRealCreditPoint = true;
            else anyComputedCreditPoint = true;
        }
        // 只要有课程是推算的，就给合计加「估算」标记，不把混算结果说成教务原文。
        anyRealCreditPoint = anyRealCreditPoint && !anyComputedCreditPoint;

        ScrollView scroll = new ScrollView(activity);
        contentScroll = scroll;
        LinearLayout list = Ui.linear(activity, true);
        list.setPadding(Ui.dp(activity, 16), 0, Ui.dp(activity, 16), Ui.dp(activity, 20));
        scroll.addView(list);
        list.addView(summary(average, gpa, totalCredits, creditPointTotal, anyRealCreditPoint,
                grades.size(), numeric, scoreCredits > 0, pointCredits > 0));
        TextView term = Ui.caption(activity, cn.ztu.campus.data.GradeSummaryPolicy.passCaption(
                repository.semesterLabel(semester), passed, grades.size(), numeric));
        term.setGravity(Gravity.CENTER);
        term.setPadding(0, Ui.dp(activity, 10), 0, 0);
        list.addView(term);
        java.util.Map<String, List<Models.Grade>> gradesBySemester = new java.util.LinkedHashMap<>();
        for (String key : semesterKeys) gradesBySemester.put(key, repository.getGrades(key));
        List<cn.ztu.campus.data.GradeTrendPolicy.Point> trendPoints =
                cn.ztu.campus.data.GradeTrendPolicy.build(gradesBySemester);
        if (trendPoints.size() >= 2) {
            list.addView(Ui.section(activity, "GPA 趋势"));
            LinearLayout trendCard = Ui.card(activity);
            boolean estimated = false;
            for (cn.ztu.campus.data.GradeTrendPolicy.Point point : trendPoints) {
                estimated |= point.estimated;
            }
            trendCard.addView(Ui.caption(activity, trendPoints.size() + " 个学期 · 按学分加权"
                    + (estimated ? " · 含估算绩点" : " · 教务绩点")));
            GradeTrendView trendView = new GradeTrendView(activity);
            trendView.setData(trendPoints, semester);
            LinearLayout.LayoutParams trendLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 210));
            trendLp.setMargins(0, Ui.dp(activity, 4), 0, 0);
            trendCard.addView(trendView, trendLp);
            list.addView(trendCard);
        }
        list.addView(sourceNotice());

        if (grades.isEmpty()) {
            LinearLayout card = Ui.card(activity);
            TextView empty = Ui.text(activity, "这个学期还没有成绩记录。", 14, Ui.MUTED);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, Ui.dp(activity, 16), 0, Ui.dp(activity, 16));
            card.addView(empty);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, Ui.dp(activity, 10), 0, 0);
            list.addView(card, lp);
        } else {
            list.addView(Ui.section(activity, "成绩分布"));
            list.addView(distribution(grades));
            list.addView(Ui.section(activity, "课程成绩"));
            for (Models.Grade grade : grades) {
                list.addView(gradeCard(grade));
                list.addView(Ui.space(activity, 10));
            }
        }
        StringBuilder noteText = new StringBuilder("GPA = Σ(课程绩点×学分) ÷ Σ学分。");
        if (anySchoolPoint && !anyEstimatedPoint) {
            noteText.append("绩点取自教务系统下发的「绩点」字段。");
        } else if (anySchoolPoint) {
            noteText.append("有教务绩点的课程用教务绩点，其余按 (成绩-50)÷10 估算，上限 4.0。");
        } else if (anyEstimatedPoint) {
            noteText.append("教务未下发绩点，按 (成绩-50)÷10 估算，上限 4.0。");
        }
        noteText.append("加权平均分只统计有数值成绩的课程，等级制成绩不折算。数据来自教务系统。");
        TextView note = Ui.caption(activity, noteText.toString());
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, Ui.dp(activity, 10), 0, 0);
        list.addView(note);
        main.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return main;
    }

    private View emptyState() {
        // 这里一个学期都没有，说明还没从教务同步过。但「登录」和「重新同步」是两件事，
        // 已经登录过教务（Cookie 在或登录过）时不该再叫用户登录一次（1.9.16 修）。
        boolean loggedIn = cn.ztu.campus.data.JwxtLoginPolicy.everLoggedIn(
                cn.ztu.campus.net.JwxtClient.hasSession(),
                cn.ztu.campus.data.Identity.of(activity).source);
        LinearLayout card = Ui.card(activity);
        TextView title = Ui.bold(activity, "暂无成绩数据", 16, Ui.TEXT);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, Ui.dp(activity, 8), 0, Ui.dp(activity, 4));
        card.addView(title);
        TextView desc = Ui.text(activity, loggedIn
                ? "教务已登录，但还没取到任何学期成绩。点下面重新同步一次。"
                : "成绩只来自学校教务系统。登录统一身份认证后会自动导出，不用手动操作。", 13, Ui.MUTED);
        desc.setGravity(Gravity.CENTER);
        desc.setPadding(0, 0, 0, Ui.dp(activity, 12));
        card.addView(desc);
        TextView login = Ui.button(activity, loggedIn ? "重新从教务同步" : "登录统一身份认证");
        login.setOnClickListener(v -> loginJwxt());
        card.addView(login);
        card.addView(Ui.caption(activity, "密码只输入在学校自己的认证页面上，本 App 不读取、不保存。"));
        return card;
    }

    private View sourceNotice() {
        boolean hasReal = repository.hasRemoteGrades();
        String meta = repository.gradesMeta();

        LinearLayout card = Ui.card(activity);
        if (hasReal) {
            card.addView(Ui.bold(activity, "数据来源：教务系统", 14, Ui.GREEN));
            card.addView(Ui.caption(activity, meta.isEmpty() ? "成绩已从教务同步。" : meta));
            TextView again = Ui.outlineButton(activity, "重新从教务同步");
            again.setOnClickListener(v -> loginJwxt());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, Ui.dp(activity, 10), 0, 0);
            card.addView(again, lp);
            return card;
        }
        card.addView(Ui.bold(activity, "尚未同步成绩", 14, Ui.ACCENT));
        // Cookie 会随重启失效，但已落盘的「教务来源」身份说明登录过一次，措辞按它走更准。
        // 别用 Identity.isReal —— 移动平台登录后它同样为 true，会把「没登录过教务」说成「教务已登录」（1.9.15 修）。
        boolean loggedIn = cn.ztu.campus.data.JwxtLoginPolicy.everLoggedIn(
                cn.ztu.campus.net.JwxtClient.hasSession(),
                cn.ztu.campus.data.Identity.of(activity).source);
        if (loggedIn) {
            card.addView(Ui.caption(activity, "教务已登录，正在自动导出成绩…若没出来，点下面重新同步。"));
        } else {
            card.addView(Ui.caption(activity,
                    "还没有从教务同步过成绩。用统一身份认证登录一次后会自动导出，无需再手动操作。"));
        }
        TextView button = Ui.outlineButton(activity, loggedIn ? "重新从教务同步" : "用统一身份认证登录教务");
        button.setOnClickListener(v -> loginJwxt());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(activity, 10), 0, 0);
        card.addView(button, lp);
        card.addView(Ui.caption(activity, "密码只输入在学校自己的认证页面上，本 App 不读取、不保存。"));
        return card;
    }

    private void loginJwxt() {
        try {
            activity.startActivity(new android.content.Intent(activity,
                    cn.ztu.campus.ui.CasLoginActivity.class));
        } catch (Exception exc) {
            android.widget.Toast.makeText(activity, "无法打开认证页：" + exc.getMessage(),
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * 概览卡：加权平均分 / 平均绩点 / 修读学分 / 学分绩合计。
     * 学分绩合计是教务的 xfjd 累加（= 绩点×学分），没下发时用绩点×学分算出来并标注。
     */
    private View summary(double average, double gpa, double credits, double creditPoint, boolean realCreditPoint,
                         int total, int numeric, boolean hasScoreBase, boolean hasPointBase) {
        boolean hasRecords = cn.ztu.campus.data.GradeSummaryPolicy.hasRecords(total);
        LinearLayout card = Ui.linear(activity, true);
        card.setPadding(Ui.dp(activity, 20), Ui.dp(activity, 18), Ui.dp(activity, 20), Ui.dp(activity, 18));
        card.setBackground(Ui.brandBackground(activity, 20));
        card.addView(Ui.text(activity, cn.ztu.campus.data.GradeSummaryPolicy.title(hasRecords),
                13, Ui.withAlpha(Ui.WHITE, 200)));
        // 没有记录时整行指标不渲染：显示 0.0 会被读成「考了 0 分」，那是编造数据。
        if (hasRecords) {
            LinearLayout row = Ui.linear(activity, false);
            row.setPadding(0, Ui.dp(activity, 12), 0, 0);
            row.addView(metric(cn.ztu.campus.data.GradeSummaryPolicy.metric(hasScoreBase,
                    String.format(Locale.CHINA, "%.1f", average)), "加权平均分"));
            row.addView(metric(cn.ztu.campus.data.GradeSummaryPolicy.metric(hasPointBase,
                    String.format(Locale.CHINA, "%.2f", gpa)), "平均绩点 GPA"));
            row.addView(metric(String.format(Locale.CHINA, "%.1f", credits), "修读学分"));
            card.addView(row);
        }
        String summaryCaption = cn.ztu.campus.data.GradeSummaryPolicy.caption(total, numeric);
        if (!summaryCaption.isEmpty()) {
            TextView hint = Ui.text(activity, summaryCaption, 12, Ui.withAlpha(Ui.WHITE, 190));
            hint.setPadding(0, Ui.dp(activity, 10), 0, 0);
            card.addView(hint);
        }
        if (hasRecords && creditPoint > 0) {
            LinearLayout second = Ui.linear(activity, false);
            second.setPadding(0, Ui.dp(activity, 12), 0, 0);
            second.addView(metric(String.format(Locale.CHINA, "%.2f", creditPoint),
                    realCreditPoint ? getString(cn.ztu.campus.R.string.credit_point_total)
                            : getString(cn.ztu.campus.R.string.credit_point_total) + "（估算）"));
            card.addView(second);
        }
        return card;
    }

    private String getString(int id) {
        return activity.getString(id);
    }

    private View metric(String value, String label) {
        LinearLayout box = Ui.linear(activity, true);
        box.setGravity(Gravity.CENTER);
        box.addView(Ui.bold(activity, value, 27, Ui.WHITE));
        box.addView(Ui.text(activity, label, 11, Ui.withAlpha(Ui.WHITE, 200)));
        box.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return box;
    }

    private View distribution(List<Models.Grade> grades) {
        int[] counts = new int[5];
        for (Models.Grade grade : grades) {
            // 等级制成绩没有数值分，不进分数段统计（否则会被错算成「60分以下」）。
            if (!grade.hasNumericScore()) continue;
            if (grade.score >= 90) counts[0]++;
            else if (grade.score >= 80) counts[1]++;
            else if (grade.score >= 70) counts[2]++;
            else if (grade.score >= 60) counts[3]++;
            else counts[4]++;
        }
        String[] names = {"90分以上", "80—89分", "70—79分", "60—69分", "60分以下"};
        int[] colors = {Ui.GREEN, Ui.PRIMARY, Ui.BLUE, Ui.ACCENT, Ui.RED};
        LinearLayout card = Ui.card(activity);
        int max = 1;
        for (int count : counts) max = Math.max(max, count);
        for (int i = 0; i < counts.length; i++) {
            LinearLayout row = Ui.linear(activity, false);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(activity, 5), 0, Ui.dp(activity, 5));
            row.addView(Ui.text(activity, names[i], 12, Ui.MUTED), new LinearLayout.LayoutParams(Ui.dp(activity, 76),
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(max);
            bar.setProgress(counts[i]);
            bar.setProgressTintList(Ui.tint(colors[i]));
            bar.setProgressBackgroundTintList(Ui.tint(Ui.BORDER));
            row.addView(bar, new LinearLayout.LayoutParams(0, Ui.dp(activity, 8), 1));
            TextView count = Ui.bold(activity, String.valueOf(counts[i]), 12, colors[i]);
            count.setGravity(Gravity.END);
            row.addView(count, new LinearLayout.LayoutParams(Ui.dp(activity, 28), ViewGroup.LayoutParams.WRAP_CONTENT));
            card.addView(row);
        }
        return card;
    }

    private View gradeCard(Models.Grade grade) {
        LinearLayout card = Ui.card(activity);
        LinearLayout row = Ui.linear(activity, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout info = Ui.linear(activity, true);
        info.addView(Ui.bold(activity, grade.course, 15, Ui.TEXT));
        StringBuilder meta = new StringBuilder();
        meta.append(grade.type).append(" · ").append(formatCredit(grade.credit)).append(" 学分");
        if (grade.hasSchoolPoint()) {
            meta.append(" · 绩点 ").append(String.format(Locale.CHINA, "%.2f", grade.schoolPoint));
        } else if (grade.hasNumericScore()) {
            meta.append(" · 绩点 ")
                    .append(String.format(Locale.CHINA, "%.1f", grade.gradePoint())).append("（估算）");
        }
        double cardCreditPoint = grade.creditPointOrCompute();
        if (cardCreditPoint > 0) {
            meta.append(" · 学分绩 ").append(String.format(Locale.CHINA, "%.2f", cardCreditPoint));
        }
        if (!TextUtils.isEmpty(grade.examType)) meta.append(" · ").append(grade.examType);
        info.addView(Ui.caption(activity, meta.toString()));
        row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        // 右侧列：分数在上，排名做成醒目徽标贴在分数下面（教务 pm 字段，没给就不显示）。
        LinearLayout right = Ui.linear(activity, true);
        right.setGravity(Gravity.END);
        if (grade.hasNumericScore()) {
            TextView score = Ui.bold(activity, String.valueOf(grade.score), 27, scoreColor(grade.score));
            score.setGravity(Gravity.END);
            right.addView(score);
        } else {
            // 等级制成绩按教务原文显示，不换算成分数。
            TextView score = Ui.bold(activity, grade.scoreDisplay(), 22, Ui.MUTED);
            score.setGravity(Gravity.END);
            right.addView(score);
        }
        if (!TextUtils.isEmpty(grade.rank)) {
            TextView rankPill = Ui.pill(activity, "排名 " + grade.rank, Ui.ACCENT, Ui.WHITE);
            rankPill.setTextSize(13);
            LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pillLp.setMargins(0, Ui.dp(activity, 6), 0, 0);
            right.addView(rankPill, pillLp);
        }
        row.addView(right);
        card.addView(row);
        if (grade.hasNumericScore()) {
            ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            bar.setProgress(grade.score);
            bar.setProgressTintList(Ui.tint(scoreColor(grade.score)));
            bar.setProgressBackgroundTintList(Ui.tint(Ui.BORDER));
            LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 6));
            barLp.setMargins(0, Ui.dp(activity, 12), 0, 0);
            card.addView(bar, barLp);
        }
        card.setOnClickListener(v -> new AlertDialog.Builder(activity).setTitle(grade.course)
                .setMessage(gradeDetail(grade))
                .setPositiveButton("知道了", null).show());
        return card;
    }

    /** 成绩详情：只列出教务真实下发的字段，缺的字段直接不显示。 */
    private String gradeDetail(Models.Grade grade) {
        StringBuilder sb = new StringBuilder();
        sb.append("学期：").append(repository.semesterLabel(grade.semester));
        sb.append("\n课程性质：").append(grade.type);
        if (!TextUtils.isEmpty(grade.examType)) sb.append("\n考核方式：").append(grade.examType);
        sb.append("\n学分：").append(formatCredit(grade.credit));
        sb.append("\n成绩：").append(grade.scoreDisplay());
        if (grade.usualScore >= 0) {
            sb.append("\n平时成绩：").append(String.format(Locale.CHINA, "%.0f", grade.usualScore));
        }
        if (grade.finalScore >= 0) {
            sb.append("\n期末成绩：").append(String.format(Locale.CHINA, "%.0f", grade.finalScore));
        }
        if (grade.hasSchoolPoint()) {
            sb.append("\n绩点：").append(String.format(Locale.CHINA, "%.2f", grade.schoolPoint)).append("（教务）");
        } else if (grade.hasNumericScore()) {
            sb.append("\n绩点：").append(String.format(Locale.CHINA, "%.1f", grade.gradePoint())).append("（按成绩估算）");
        }
        double creditPoint = grade.creditPointOrCompute();
        if (creditPoint >= 0) {
            sb.append("\n学分绩：").append(String.format(Locale.CHINA, "%.2f", creditPoint))
                    .append(grade.hasCreditPoint() ? "（教务）" : "（绩点×学分推算）");
        }
        if (!TextUtils.isEmpty(grade.rank)) sb.append("\n排名：").append(grade.rank);
        return sb.toString();
    }

    /** 学分显示：整数不带小数点，小数保留一位。 */
    private String formatCredit(double credit) {
        if (Math.abs(credit - Math.rint(credit)) < 0.001) return String.valueOf((int) Math.rint(credit));
        return String.format(Locale.CHINA, "%.1f", credit);
    }

    private int scoreColor(int score) {
        if (score >= 90) return Ui.GREEN;
        if (score >= 80) return Ui.PRIMARY;
        if (score >= 70) return Ui.BLUE;
        if (score >= 60) return Ui.ACCENT;
        return Ui.RED;
    }

    /** 当前过滤绑定身份与真实入学年级；切换学期不会清掉年级。 */
    private String currentFilterContext() {
        cn.ztu.campus.data.Identity.Profile profile = cn.ztu.campus.data.Identity.of(activity);
        return cn.ztu.campus.data.GradeFilterPolicy.context(
                profile.studentId, profile.source,
                cn.ztu.campus.net.JwxtClient.hasSession(), profile.gradeYear);
    }

    /** 标题下方的当前过滤说明；没有过滤时返回空串。 */
    private String gradeFilterCaption(List<String[]> gradeYears) {
        if (gradeFilter.isEmpty()) return "";
        String name = "";
        for (String[] year : gradeYears) {
            if (year.length >= 2 && year[1].equals(gradeFilter)) {
                name = year[0];
                break;
            }
        }
        return cn.ztu.campus.data.GradeFilterPolicy.caption(name, gradeFilter);
    }
}
