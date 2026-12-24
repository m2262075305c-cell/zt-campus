package cn.ztu.campus.ui;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import cn.ztu.campus.MainActivity;
import cn.ztu.campus.data.Exporter;
import cn.ztu.campus.data.LocalStore;
import cn.ztu.campus.data.Models;
import cn.ztu.campus.data.Repository;
import cn.ztu.campus.data.ScheduleSwipePolicy;
import cn.ztu.campus.data.ShareIntent;
import cn.ztu.campus.data.ShareProvider;

/**
 * 周课表：按真实节次成行（仿 i昭院布局），节次越多表格越长；
 * 课程块按 startSection..endSection 跨行显示，周次/学期切换、课程详情、自定义课程与导出。
 *
 * 课表内容只来自学校接口同步结果 + 用户自己添加的课程；没有数据时给空态和登录引导。
 */
public class SchedulePage implements Page {
    private final MainActivity activity;
    private final Repository repository;
    private final LocalStore store;
    private FrameLayout root;
    private RefreshLayout refresh;
    private ScrollView verticalScroll;
    private HorizontalScrollView horizontalScroll;
    private int week = -1;
    private int pendingSlideDir = 0;
    private int savedScrollY = 0;
    private int savedScrollX = 0;
    private static final String[] DAYS = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};

    /** 表格尺寸常量（dp）：左栏节次轴、每天列宽、每节行高、表头高度、格子内边距。 */
    private static final int GUTTER_DP = 46;
    private static final int COLUMN_DP = 104;
    private static final int ROW_DP = 56;
    private static final int HEADER_DP = 48;
    private static final int CELL_PAD_DP = 3;

    public SchedulePage(MainActivity activity, Repository repository) {
        this.activity = activity;
        this.repository = repository;
        this.store = new LocalStore(activity);
        try {
            String saved = store.getString("schedule_week", "");
            if (!TextUtils.isEmpty(saved)) week = Integer.parseInt(saved);
        } catch (Exception ignored) { }
    }

    @Override
    public View view() {
        if (root == null) root = new FrameLayout(activity);
        return root;
    }

    @Override
    public void onShow() {
        if (week < 1) week = currentWeek();   // 首次进入落到真实本周
        root.removeAllViews();
        refresh = new RefreshLayout(activity);
        refresh.setContent(build());
        refresh.setOnRefresh(() -> activity.forceSync(() -> {
            if (refresh != null) refresh.finishRefresh();
        }));
        root.addView(refresh, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private View build() {
        LinearLayout main = Ui.linear(activity, true);
        main.setBackground(Ui.pageBackground());
        main.addView(toolbar());
        main.addView(semesterBar());
        main.addView(weekBar());
        main.addView(timetable(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        // 1.9.64：固定两行换行位，避免括号尾巴在任意屏宽下折成「配置）」孤行。
        TextView tip = Ui.caption(activity, "点击课程查看详情 · 自定义课程仅保存在本机\n自定义课程上限 "
                + repository.maxCustomCourses() + " 门，由学校配置");
        tip.setGravity(Gravity.CENTER);
        tip.setPadding(0, Ui.dp(activity, 5), 0, Ui.dp(activity, 5));
        main.addView(tip);
        return main;
    }

    private View toolbar() {
        LinearLayout bar = Ui.linear(activity, false);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(activity, 18), Ui.dp(activity, 14), Ui.dp(activity, 12), Ui.dp(activity, 8));
        LinearLayout names = Ui.linear(activity, true);
        names.addView(Ui.title(activity, "我的课表"));
        String meta = repository.coursesMeta();
        names.addView(Ui.caption(activity, "数据来源：" + repository.coursesSource()
                + (meta.isEmpty() ? "" : " · " + meta)));
        bar.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView pin = Ui.outlineButton(activity, "桌面");
        pin.setContentDescription("添加液态玻璃今日课表到手机桌面");
        pin.setOnClickListener(v -> pinScheduleWidget());
        bar.addView(pin);
        TextView share = Ui.outlineButton(activity, "分享");
        LinearLayout.LayoutParams shareLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        shareLp.leftMargin = Ui.dp(activity, 8);
        bar.addView(share, shareLp);
        share.setOnClickListener(v -> exportSchedule());
        TextView add = Ui.button(activity, "＋ 添加");
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        addLp.setMargins(Ui.dp(activity, 8), 0, 0, 0);
        bar.addView(add, addLp);
        add.setOnClickListener(v -> showAddCourse());
        return bar;
    }

    /** 调起系统桌面固定流程；不伪造“已添加”，最终以 launcher 回调和实际组件为准。 */
    private void pinScheduleWidget() {
        if (android.os.Build.VERSION.SDK_INT < 26) {
            Toast.makeText(activity, "请回到手机桌面长按空白处，在小组件中选择昭院通", Toast.LENGTH_LONG).show();
            return;
        }
        android.appwidget.AppWidgetManager manager = android.appwidget.AppWidgetManager.getInstance(activity);
        android.content.ComponentName provider = new android.content.ComponentName(activity,
                cn.ztu.campus.widget.ScheduleWidgetProvider.class);
        if (!manager.isRequestPinAppWidgetSupported()) {
            Toast.makeText(activity, "当前桌面不支持应用内添加。请长按桌面空白处 → 小组件 → 昭院通",
                    Toast.LENGTH_LONG).show();
            return;
        }
        android.content.Intent done = new android.content.Intent(activity,
                cn.ztu.campus.widget.ScheduleWidgetProvider.class)
                .setAction(cn.ztu.campus.widget.ScheduleWidgetProvider.ACTION_DATA_CHANGED);
        android.app.PendingIntent callback = android.app.PendingIntent.getBroadcast(activity, 8101, done,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
        boolean requested = manager.requestPinAppWidget(provider, null, callback);
        if (!requested) Toast.makeText(activity, "请长按桌面空白处，在小组件中选择昭院通", Toast.LENGTH_LONG).show();
    }

    /* ---------------- 学期切换 ---------------- */

    /**
     * 学期切换条。教务一次同步会把各学期课表各自缓存，这里直接读缓存切换。
     * 只要知道「当前学期」就显示胶囊（即使可切换列表只有一项），避免整条消失、用户以为不能切换。
     */
    private View semesterBar() {
        List<String> keys = new ArrayList<>(repository.readAvailableSemesters());
        String current = repository.currentSemesterKey();
        if (TextUtils.isEmpty(current)) current = repository.teachingSemester();
        if (!TextUtils.isEmpty(current) && !keys.contains(current)) keys.add(0, current);
        if (keys.isEmpty()) return new View(activity);
        if (TextUtils.isEmpty(current)) current = keys.get(0);

        final String selected = current;
        LinearLayout bar = Ui.linear(activity, false);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(activity, 16), 0, Ui.dp(activity, 16), Ui.dp(activity, 6));

        final String label = repository.semesterLabel(current) + "  ⌄";
        TextView pill = Ui.pill(activity, label, Ui.withAlpha(Ui.PRIMARY, 18), Ui.PRIMARY);
        pill.setTextSize(13);
        pill.setContentDescription("选择学期，当前" + repository.semesterLabel(current));
        final List<String> all = keys;
        pill.setOnClickListener(v -> openSemesterPicker(all, selected));
        Ui.selectable(pill);
        bar.addView(pill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                Ui.dp(activity, 48)));
        return bar;
    }

    /** 学期选择弹窗：列出全部已缓存学期及各自的课程数，选中即切换并给出结果提示。 */
    private void openSemesterPicker(final List<String> all, final String selected) {
        if (all.size() <= 1) {
            Toast.makeText(activity, "教务只返回 1 个学期：" + repository.semesterLabel(selected)
                    + "（登录教务同步后才会出现其余学期）", Toast.LENGTH_LONG).show();
            return;
        }
        String[] items = new String[all.size()];
        int checked = 0;
        for (int i = 0; i < all.size(); i++) {
            String key = all.get(i);
            int count = repository.getCoursesForSemester(key).size();
            items[i] = repository.semesterLabel(key) + " · " + count + " 门" + (key.equals(selected) ? "（当前）" : "");
            if (key.equals(selected)) checked = i;
        }
        new AlertDialog.Builder(activity).setTitle("选择学期")
                .setSingleChoiceItems(items, checked, (dialog, which) -> {
                    String key = all.get(which);
                    repository.selectSemester(key);
                    // 周次不重置：切学期后仍停在同一个教学周，方便对比。
                    if (week < 1 || week > maxWeeks()) week = currentWeek();
                    store.putString("schedule_week", String.valueOf(week));
                    dialog.dismiss();
                    onShow();
                    int count = repository.getCoursesForSemester(key).size();
                    Toast.makeText(activity, "已切换到 " + repository.semesterLabel(key) + " · " + count + " 门"
                            + (count == 0 ? "（该学期教务未返回课表）" : ""), Toast.LENGTH_SHORT).show();
                }).show();
    }

    private View weekBar() {
        LinearLayout bar = Ui.linear(activity, false);
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(Ui.dp(activity, 16), 0, Ui.dp(activity, 16), Ui.dp(activity, 8));
        TextView previous = Ui.outlineButton(activity, "‹");
        previous.setContentDescription("上一周");
        previous.setOnClickListener(v -> {
            pendingSlideDir = -1;
            changeWeek(week - 1);
        });
        bar.addView(previous);
        boolean viewingCurrentSemester = isCurrentSemester();
        boolean weekKnown = repository.weekKnown();
        TextView current = Ui.pill(activity, "第 " + week + " 周"
                        + (viewingCurrentSemester && weekKnown && week == currentWeek() ? "（本周）" : "") + "  ⌄",
                Ui.withAlpha(Ui.PRIMARY, 22), Ui.PRIMARY);
        current.setTextSize(14);
        current.setContentDescription("选择教学周，当前第 " + week + " 周"
                + (viewingCurrentSemester && weekKnown && week == currentWeek() ? "，本周" : ""));
        current.setOnClickListener(v -> chooseWeek());
        Ui.selectable(current);
        LinearLayout.LayoutParams currentLp = new LinearLayout.LayoutParams(0, Ui.dp(activity, 48), 1);
        currentLp.setMargins(Ui.dp(activity, 10), 0, Ui.dp(activity, 10), 0);
        bar.addView(current, currentLp);
        TextView next = Ui.outlineButton(activity, "›");
        next.setContentDescription("下一周");
        next.setOnClickListener(v -> {
            pendingSlideDir = 1;
            changeWeek(week + 1);
        });
        bar.addView(next);
        // 校历缺失时「本周」无从判断：按钮变成「选周」，由用户指定真实教学周。
        TextView today = Ui.text(activity, weekKnown ? "本周" : "选周", 12, Ui.PRIMARY);
        today.setOnClickListener(v -> {
            if (repository.weekKnown()) changeWeek(currentWeek());
            else chooseWeek();
        });
        today.setPadding(Ui.dp(activity, 10), 0, 0, 0);
        today.setGravity(Gravity.CENTER);
        Ui.selectable(today);
        bar.addView(today);
        // 校历：教务不下发学期开始日期时，允许用户自己填一个真实日期，
        // 之后「本周」和 .ics 导出都按这个日期推算，不再靠猜。
        TextView calendar = Ui.text(activity, "校历", 12, Ui.PRIMARY);
        calendar.setPadding(Ui.dp(activity, 10), 0, 0, 0);
        calendar.setOnClickListener(v -> chooseTermStart());
        calendar.setContentDescription("设置开学日期");
        calendar.setGravity(Gravity.CENTER);
        Ui.selectable(calendar);
        bar.addView(calendar);
        View barRoot = bar;
        if (!weekKnown || !repository.hasTermRange()) {
            LinearLayout wrap = Ui.linear(activity, true);
            wrap.addView(bar);
            // 文案由 Repository.termRangeCaption() 统一给出：有校历说有校历、是手填的说手填、
            // 都没有才说没有。原来这里就地写了个三元表达式，两个分支一反就说出「从  起算」。
            TextView note = Ui.caption(activity, repository.termRangeCaption());
            note.setGravity(Gravity.CENTER);
            note.setPadding(Ui.dp(activity, 18), 0, Ui.dp(activity, 18), Ui.dp(activity, 6));
            wrap.addView(note);
            barRoot = wrap;
        }
        // 周次条上直接支持左右轻扫切周，7 天窄屏模式下也能一滑换周。
        WeekSwipeContainer barWrap = new WeekSwipeContainer(null);
        barWrap.addContent(barRoot);
        return barWrap;
    }

    /** 选一个真实的开学日期（第 1 周周一所在那周），写进仓库后全校历相关推算都用它。 */
    private void chooseTermStart() {
        Calendar initial = Calendar.getInstance();
        java.util.Date saved = Exporter.parseDate(repository.termStartText());
        if (saved != null) initial.setTime(saved);
        DatePickerDialog dialog = new DatePickerDialog(activity, (view, year, month, dayOfMonth) -> {
            Calendar picked = Calendar.getInstance();
            picked.set(year, month, dayOfMonth, 0, 0, 0);
            picked.set(Calendar.MILLISECOND, 0);
            String start = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(picked.getTime());
            // 结束日期按 20 个教学周自动给出，之后 maxWeeks() 按真实起止算。
            Calendar finish = (Calendar) picked.clone();
            finish.add(Calendar.DAY_OF_MONTH, 20 * 7 - 1);
            String end = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(finish.getTime());
            repository.saveTermRange(start, end, cn.ztu.campus.data.Repository.SOURCE_USER);
            week = currentWeek();
            store.putString("schedule_week", String.valueOf(week));
            onShow();
            Toast.makeText(activity, "已设置开学日期 " + start + "，本周为第 " + currentWeek() + " 周",
                    Toast.LENGTH_LONG).show();
        }, initial.get(Calendar.YEAR), initial.get(Calendar.MONTH), initial.get(Calendar.DAY_OF_MONTH));
        dialog.setTitle("选择开学日期（第 1 周）");
        dialog.show();
    }

    /** 当前看的是不是真实教学学期（切到别的学期时不该再标「本周」）。 */
    private boolean isCurrentSemester() {
        String current = repository.currentSemesterKey();
        String teaching = repository.teachingSemester();
        if (TextUtils.isEmpty(current)) return true;
        return current.equals(teaching);
    }

    /** 真实当前教学周（来自学期开始日期）。 */
    private int currentWeek() {
        return repository.currentWeek();
    }

    /** 本学期总周数（来自教务学期起止日期 / 课表最大周次）。 */
    private int maxWeeks() {
        return repository.maxWeeks();
    }

    private boolean isThisWeek() {
        return isCurrentSemester() && repository.weekKnown() && week == currentWeek();
    }

    private static int todayIndex() {
        int day = Calendar.getInstance().get(Calendar.DAY_OF_WEEK);
        return day == Calendar.SUNDAY ? 7 : day - 1;
    }

    /* ---------------- 课表本体（真实节次 × 星期） ---------------- */

    /**
     * 表格行数 = 教务作息表的最大节次，并容纳课程实际结束节次。
     * 因此节次越多、表格越长，不会再把 14 节压成 5 个固定档位。
     */
    private int periodCount() {
        int max = Math.max(8, Models.maxSection());
        try {
            for (Models.Course course : repository.getCourses(activity)) {
                max = Math.max(max, course.endPeriod());
            }
        } catch (Exception ignored) { }
        return Math.min(20, max);
    }

    /**
     * 左侧节次轴的一格：节次号居中，本节开始时间贴顶、结束时间贴底。
     *
     * 时间必须贴在本行的上下边界上，不能居中：跨节课程（如周二数据结构 3-5 节）的色块底边
     * 正好落在第 5 行的下边界，用户在那里看到的应该是 12:35（第 5 节结束），而不是 11:50（第 5 节开始）。
     */
    private View timeAxisCell(int period, int width, int height) {
        FrameLayout cell = new FrameLayout(activity);
        cell.setLayoutParams(new LinearLayout.LayoutParams(width, height));
        cell.addView(Ui.bold(activity, String.valueOf(period), 11, Ui.TEXT), centerIn(cell));

        String text = Models.sectionTimeText(period, period);
        if (text.isEmpty()) return cell;
        int dash = text.indexOf('-');
        String from = dash < 0 ? text.trim() : text.substring(0, dash).trim();
        String to = dash < 0 ? "" : text.substring(dash + 1).trim();

        if (!from.isEmpty()) {
            TextView start = Ui.text(activity, from, 9, Ui.MUTED);
            start.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.TOP);
            start.setPadding(0, Ui.dp(activity, 2), 0, 0);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.TOP;
            cell.addView(start, lp);
        }
        if (!to.isEmpty()) {
            TextView end = Ui.text(activity, to, 9, Ui.withAlpha(Ui.MUTED, 170));
            end.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
            end.setPadding(0, 0, 0, Ui.dp(activity, 2));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.BOTTOM;
            cell.addView(end, lp);
        }
        return cell;
    }

    private static FrameLayout.LayoutParams centerIn(ViewGroup parent) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER;
        return lp;
    }

    private View timetable() {
        boolean weekend = store.getBool("show_weekend", true);
        final int dayCount = weekend ? 7 : 5;
        final int periods = periodCount();
        final int padX = Ui.dp(activity, 8);
        final int gutter = Ui.dp(activity, GUTTER_DP);
        final int row = Ui.dp(activity, ROW_DP);
        final int header = Ui.dp(activity, HEADER_DP);
        final int pad = Ui.dp(activity, CELL_PAD_DP);
        // 列宽按屏幕自适应：7 天尽量一屏放下（像 i昭院），最小 56dp 时才横向滚动。
        int screen = activity.getResources().getDisplayMetrics().widthPixels;
        int column = Math.max(Ui.dp(activity, 56), Math.min(Ui.dp(activity, COLUMN_DP),
                (screen - padX * 2 - gutter) / dayCount));
        final int canvasWidth = column * dayCount;
        final int bodyHeight = row * periods;

        final List<Models.Course> courses = repository.getCourses(activity);
        final int today = todayIndex();
        final boolean thisWeek = isThisWeek();

        // 同一格（星期 + 起始节次）可能挤多门课，先归组再绘制，跨节课程只画一次。
        Map<String, List<Models.Course>> cells = new HashMap<>();
        for (int day = 1; day <= dayCount; day++) {
            for (Models.Course course : courses) {
                if (course.dayOfWeek != day) continue;
                if (!course.activeInWeek(week)) continue;
                int from = Math.min(periods, Math.max(1, course.startPeriod()));
                String key = day + ":" + from;
                List<Models.Course> bucket = cells.get(key);
                if (bucket == null) {
                    bucket = new ArrayList<>();
                    cells.put(key, bucket);
                }
                bucket.add(course);
            }
        }

        // 表头：节次轴位置留白 + 每天一列（今天高亮）
        LinearLayout headerRow = Ui.linear(activity, false);
        headerRow.addView(new View(activity), new LinearLayout.LayoutParams(gutter, header));
        for (int day = 1; day <= dayCount; day++) {
            LinearLayout cell = Ui.linear(activity, true);
            cell.setGravity(Gravity.CENTER);
            boolean active = thisWeek && day == today;
            cell.setBackground(Ui.round(activity, active ? Ui.withAlpha(Ui.PRIMARY, 25) : Ui.BG, 10));
            cell.addView(Ui.bold(activity, DAYS[day - 1], 12, active ? Ui.PRIMARY : Ui.TEXT));
            cell.addView(Ui.caption(activity, active ? "今天" : ""));
            headerRow.addView(cell, new LinearLayout.LayoutParams(column, header));
        }

        // 左侧节次轴：每节一行，跟随课表一起纵向滚动。
        LinearLayout gutterRows = Ui.linear(activity, true);
        for (int period = 1; period <= periods; period++) {
            gutterRows.addView(timeAxisCell(period, gutter, row), new LinearLayout.LayoutParams(gutter, row));
        }

        FrameLayout canvas = new FrameLayout(activity);
        canvas.setLayoutParams(new ViewGroup.LayoutParams(canvasWidth, bodyHeight));
        for (int period = 1; period <= periods; period++) {
            int top = (period - 1) * row;
            for (int day = 1; day <= dayCount; day++) {
                View empty = new View(activity);
                empty.setBackground(Ui.round(activity, Ui.SHEET, 10));
                canvas.addView(empty, at((day - 1) * column + pad, top + pad,
                        column - pad * 2, row - pad * 2));
            }
        }
        // 课程块：高度 = 节数 × 行高，节次越多、课程越长，表格与色块一起变长。
        for (int day = 1; day <= dayCount; day++) {
            for (int period = 1; period <= periods; period++) {
                List<Models.Course> bucket = cells.get(day + ":" + period);
                if (bucket == null || bucket.isEmpty()) continue;
                Models.Course course = bucket.get(0);
                int from = Math.min(periods, Math.max(1, course.startPeriod()));
                int to = Math.min(periods, Math.max(from, course.endPeriod()));
                int span = to - from + 1;
                int width = column - pad * 2;
                int height = span * row - pad * 2;
                canvas.addView(courseBlock(bucket, width, height, column < Ui.dp(activity, 76)),
                        at((day - 1) * column + pad, (from - 1) * row + pad, width, height));
            }
        }

        LinearLayout bodyRow = Ui.linear(activity, false);
        bodyRow.addView(gutterRows, new LinearLayout.LayoutParams(gutter, bodyHeight));
        bodyRow.addView(canvas, new LinearLayout.LayoutParams(canvasWidth, bodyHeight));

        ScrollView vertical = new ScrollView(activity);
        vertical.setVerticalScrollBarEnabled(false);
        vertical.setFillViewport(false);
        vertical.addView(bodyRow);
        verticalScroll = vertical;
        if (savedScrollY > 0) {
            final int restoreY = savedScrollY;
            vertical.post(() -> vertical.scrollTo(0, restoreY));
        }

        LinearLayout sheet = Ui.linear(activity, true);
        // 表格容器铺页面底色，和四周留白同色，课程块看起来是浮在同一张纸上。
        sheet.setBackgroundColor(Ui.BG);
        sheet.setPadding(padX, 0, padX, 0);
        sheet.addView(headerRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, header));
        sheet.addView(vertical, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        HorizontalScrollView horizontal = new HorizontalScrollView(activity);
        horizontal.setHorizontalScrollBarEnabled(false);
        horizontal.setFillViewport(true);
        horizontal.addView(sheet, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        horizontalScroll = horizontal;
        if (savedScrollX > 0) {
            final int restoreX = savedScrollX;
            horizontal.post(() -> horizontal.scrollTo(restoreX, 0));
        }

        FrameLayout contentLayer = new FrameLayout(activity);
        contentLayer.addView(horizontal, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        if (courses.isEmpty()) contentLayer.addView(emptyState());

        if (pendingSlideDir != 0) {
            int dir = pendingSlideDir;
            pendingSlideDir = 0;
            contentLayer.setTranslationX(dir * Ui.dp(activity, 56));
            contentLayer.setAlpha(0.55f);
            contentLayer.animate().translationX(0f).alpha(1f)
                    .setDuration(190).setInterpolator(new DecelerateInterpolator()).start();
        }

        WeekSwipeContainer wrap = new WeekSwipeContainer(horizontal);
        wrap.addContent(contentLayer);
        return wrap;
    }

    /** 一门课都没有时的空态（而不是一整屏灰格子）。 */
    private View emptyState() {
        LinearLayout box = Ui.linear(activity, true);
        box.setGravity(Gravity.CENTER);
        box.setPadding(Ui.dp(activity, 24), Ui.dp(activity, 24), Ui.dp(activity, 24), Ui.dp(activity, 24));
        box.setBackground(Ui.round(activity, Ui.SURFACE, 14));
        boolean hasSemester = !TextUtils.isEmpty(repository.currentSemesterKey());
        // 已登录过教务却仍没有课表时，按钮该是「重新同步」而不是「登录」（1.9.16 修）。
        boolean jwxtLoggedIn = cn.ztu.campus.data.JwxtLoginPolicy.everLoggedIn(
                cn.ztu.campus.net.JwxtClient.hasSession(),
                cn.ztu.campus.data.Identity.of(activity).source);
        box.addView(Ui.bold(activity, hasSemester ? "该学期暂无课表" : "尚未同步课表", 16, Ui.TEXT));
        box.addView(Ui.space(activity, 8));
        TextView hint = Ui.text(activity, hasSemester
                ? "教务这个学期返回 0 门课：可能是未选课、未开放，或该学期还没上。点上方学期胶囊可切回有课表的学期。"
                : (jwxtLoggedIn
                ? "教务已登录，但还没取到课表。点下面重新同步一次，也可以先手动添加课程。"
                : "课表来自学校教务系统。登录统一身份认证后会自动同步，也可以先手动添加课程。"),
                13, Ui.MUTED);
        hint.setGravity(Gravity.CENTER);
        box.addView(hint);
        if (!hasSemester) {
            TextView login = Ui.button(activity, jwxtLoggedIn ? "重新从教务同步" : "登录统一身份认证");
            login.setOnClickListener(v -> {
                // 已登录教务却空课表 → 直接重同步（forceSync 会走教务分支）；
                // 没登录过 → 引导去统一身份认证（密码只在学校的页面上输入）。
                if (jwxtLoggedIn) activity.forceSync(null);
                else activity.startActivity(new android.content.Intent(activity, CasLoginActivity.class));
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, Ui.dp(activity, 14), 0, 0);
            box.addView(login, lp);
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(activity, 300),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER;
        box.setLayoutParams(lp);
        return box;
    }

    private FrameLayout.LayoutParams at(int left, int top, int width, int height) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width, height);
        lp.leftMargin = left;
        lp.topMargin = top;
        return lp;
    }

    /** 一个课程块：跨若干节，高度够时显示地点；同一格多门课时点击弹出选择。 */
    private View courseBlock(final List<Models.Course> bucket, int width, int height, boolean narrow) {
        final Models.Course course = bucket.get(0);
        FrameLayout cell = new FrameLayout(activity);
        LinearLayout card = Ui.linear(activity, true);
        card.setPadding(Ui.dp(activity, narrow ? 5 : 8), Ui.dp(activity, 5), Ui.dp(activity, narrow ? 4 : 6),
                Ui.dp(activity, 5));
        card.setBackground(Ui.round(activity, Ui.courseBg(course.colorIndex), 10));
        boolean roomy = height >= Ui.dp(activity, 96);
        TextView name = Ui.bold(activity, course.name, narrow ? 11 : 12, Ui.courseFg(course.colorIndex));
        name.setGravity(Gravity.CENTER_VERTICAL);
        name.setMaxLines(roomy ? 6 : 4);
        name.setEllipsize(TextUtils.TruncateAt.END);
        if (roomy) {
            card.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        } else {
            card.addView(name);
        }
        if (height >= Ui.dp(activity, 76)) {
            TextView room = Ui.text(activity, course.room, narrow ? 9 : 10, Ui.courseFg(course.colorIndex));
            room.setMaxLines(3);
            room.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(room);
        }
        if (course.custom && height >= Ui.dp(activity, 76)) {
            card.addView(Ui.text(activity, "自定义", 9, Ui.courseFg(course.colorIndex)));
        } else if (bucket.size() > 1) {
            card.addView(Ui.text(activity, "共 " + bucket.size() + " 门", 9, Ui.courseFg(course.colorIndex)));
        }
        cell.addView(card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        cell.setOnClickListener(v -> {
            if (bucket.size() == 1) {
                showCourse(bucket.get(0));
            } else {
                showCoursesAt(bucket);
            }
        });
        return cell;
    }

    /** 同一时段挤了多门课：先列出让用户点选。 */
    private void showCoursesAt(final List<Models.Course> bucket) {
        String[] items = new String[bucket.size()];
        for (int i = 0; i < bucket.size(); i++) {
            Models.Course course = bucket.get(i);
            items[i] = course.name + " · " + course.sectionText()
                    + (TextUtils.isEmpty(course.room) ? "" : " · " + course.room);
        }
        new AlertDialog.Builder(activity).setTitle("同一时段 " + bucket.size() + " 门课")
                .setItems(items, (dialog, which) -> showCourse(bucket.get(which))).show();
    }

    private void showCourse(Models.Course course) {
        LinearLayout body = Ui.linear(activity, true);
        body.setPadding(Ui.dp(activity, 22), Ui.dp(activity, 18), Ui.dp(activity, 22), 0);
        String pillText = course.custom ? "自定义课程" : repository.coursesSource();
        body.addView(Ui.pill(activity, pillText,
                Ui.courseBg(course.colorIndex), Ui.courseFg(course.colorIndex)));
        body.addView(Ui.space(activity, 10));
        body.addView(Ui.bold(activity, course.name, 20, Ui.TEXT));
        body.addView(Ui.space(activity, 12));
        body.addView(Ui.text(activity, DAYS[course.dayOfWeek - 1] + " · " + course.sectionText()
                + "  " + course.sectionTime() + "\n\n教师：" + course.teacher
                + "\n地点：" + course.room + "\n周次：" + course.weeksText()
                + (repository.weekKnown() && course.activeInWeek(currentWeek())
                        ? "\n本周有课（第 " + currentWeek() + " 周）" : ""), 15, Ui.TEXT));
        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setView(body).setPositiveButton("关闭", null);
        if (course.custom) {
            builder.setNegativeButton("删除课程", (dialog, which) -> confirmDelete(course));
        }
        builder.show();
    }

    private void confirmDelete(Models.Course course) {
        new AlertDialog.Builder(activity).setTitle("删除自定义课程")
                .setMessage("确定删除「" + course.name + "」吗？")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (dialog, which) -> {
                    store.deleteCourse(course.id);
                    onShow();
                    Toast.makeText(activity, "课程已删除", Toast.LENGTH_SHORT).show();
                }).show();
    }

    private void changeWeek(int value) {
        int limit = maxWeeks();
        if (value < 1 || value > limit) {
            pendingSlideDir = 0;
            Toast.makeText(activity, "本学期教学周为第 1—" + limit + " 周", Toast.LENGTH_SHORT).show();
            return;
        }
        if (verticalScroll != null) savedScrollY = verticalScroll.getScrollY();
        if (horizontalScroll != null) savedScrollX = horizontalScroll.getScrollX();
        boolean firstPick = !repository.weekKnown();
        week = value;
        store.putString("schedule_week", String.valueOf(week));
        onShow();
        if (firstPick) Toast.makeText(activity, "已记录你的教学周：第 " + week + " 周",
                Toast.LENGTH_SHORT).show();
    }

    /** 课表横向手势翻周容器：边缘触发、跟手阻尼、越界回弹，不抢纵向滚动和课程点击。 */
    private final class WeekSwipeContainer extends FrameLayout {
        private final HorizontalScrollView horizontal;
        private final float touchSlop;
        private final float minFlingVelocity;
        private final int thresholdPx;
        private final int maxDragPx;
        private View contentView;
        private VelocityTracker velocityTracker;
        private float downX;
        private float downY;
        private int axis = ScheduleSwipePolicy.AXIS_NONE;
        private boolean canLeftAtDown;
        private boolean canRightAtDown;

        WeekSwipeContainer(HorizontalScrollView horizontal) {
            super(activity);
            this.horizontal = horizontal;
            ViewConfiguration vc = ViewConfiguration.get(activity);
            this.touchSlop = Math.max(vc.getScaledTouchSlop(), Ui.dp(activity, 10));
            this.minFlingVelocity = Math.max(vc.getScaledMinimumFlingVelocity() * 4f, Ui.dp(activity, 320));
            this.thresholdPx = Ui.dp(activity, 56);
            this.maxDragPx = Ui.dp(activity, 48);
        }

        void addContent(View child) {
            this.contentView = child;
            addView(child, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }

        private void trackMovement(MotionEvent ev) {
            if (velocityTracker == null) velocityTracker = VelocityTracker.obtain();
            velocityTracker.addMovement(ev);
        }

        private void recycleTracker() {
            if (velocityTracker != null) {
                velocityTracker.recycle();
                velocityTracker = null;
            }
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    axis = ScheduleSwipePolicy.AXIS_NONE;
                    downX = ev.getX();
                    downY = ev.getY();
                    canLeftAtDown = horizontal != null && horizontal.canScrollHorizontally(-1);
                    canRightAtDown = horizontal != null && horizontal.canScrollHorizontally(1);
                    recycleTracker();
                    trackMovement(ev);
                    return false;
                case MotionEvent.ACTION_MOVE:
                    trackMovement(ev);
                    if (axis == ScheduleSwipePolicy.AXIS_VERTICAL) return false;
                    if (axis == ScheduleSwipePolicy.AXIS_HORIZONTAL) return true;
                    float dx = ev.getX() - downX;
                    float dy = ev.getY() - downY;
                    int nextAxis = ScheduleSwipePolicy.decideAxis(dx, dy, touchSlop);
                    if (nextAxis == ScheduleSwipePolicy.AXIS_HORIZONTAL) {
                        if (ScheduleSwipePolicy.shouldInterceptHorizontal(dx, canLeftAtDown, canRightAtDown)) {
                            axis = ScheduleSwipePolicy.AXIS_HORIZONTAL;
                            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                            return true;
                        }
                        axis = ScheduleSwipePolicy.AXIS_VERTICAL;
                        return false;
                    } else if (nextAxis == ScheduleSwipePolicy.AXIS_VERTICAL) {
                        axis = ScheduleSwipePolicy.AXIS_VERTICAL;
                        return false;
                    }
                    return false;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    recycleTracker();
                    axis = ScheduleSwipePolicy.AXIS_NONE;
                    return false;
                default:
                    return false;
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            trackMovement(ev);
            float dx = ev.getX() - downX;
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    if (contentView != null && horizontal != null) {
                        float tx = ScheduleSwipePolicy.dragOffset(dx, canLeftAtDown, canRightAtDown, maxDragPx);
                        contentView.setTranslationX(tx);
                        contentView.setAlpha(1f - Math.min(0.22f, Math.abs(tx) / (maxDragPx * 2.5f)));
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    float vx = 0f;
                    if (velocityTracker != null) {
                        velocityTracker.computeCurrentVelocity(1000);
                        vx = velocityTracker.getXVelocity();
                    }
                    recycleTracker();
                    boolean isUp = ev.getActionMasked() == MotionEvent.ACTION_UP;
                    int delta = isUp ? ScheduleSwipePolicy.decideWeekDelta(
                            dx, vx, !canLeftAtDown, !canRightAtDown, thresholdPx, minFlingVelocity) : 0;
                    axis = ScheduleSwipePolicy.AXIS_NONE;
                    if (delta != 0 && !ScheduleSwipePolicy.isBoundaryBlocked(week, delta, maxWeeks())) {
                        pendingSlideDir = delta;
                        changeWeek(week + delta);
                    } else {
                        if (contentView != null) {
                            contentView.animate().translationX(0f).alpha(1f).setDuration(160).start();
                        }
                        if (delta != 0) changeWeek(week + delta);
                    }
                    return true;
                default:
                    return super.onTouchEvent(ev);
            }
        }
    }

    private void chooseWeek() {
        boolean known = repository.weekKnown();
        int thisWeek = known ? currentWeek() : 0;
        int limit = maxWeeks();
        String[] items = new String[limit];
        for (int i = 0; i < limit; i++) {
            int value = i + 1;
            items[i] = "第 " + value + " 周" + (value == thisWeek ? "（本周）" : "");
        }
        new AlertDialog.Builder(activity).setTitle("选择教学周")
                .setItems(items, (dialog, which) -> changeWeek(which + 1)).show();
    }

    /** 添加自定义课程时可选的真实节次标签（1..periodCount）。 */
    private String[] periodLabels() {
        int periods = periodCount();
        String[] out = new String[periods];
        for (int i = 0; i < periods; i++) out[i] = "第 " + (i + 1) + " 节";
        return out;
    }

    private void showAddCourse() {
        // 学校的策略（api/schedule/termParams）：能不能加、最多几门。1.8.6 起不再只靠本机自说自话。
        if (!repository.customCourseEnabled()) {
            Toast.makeText(activity, "学校已关闭自定义课程新增", Toast.LENGTH_LONG).show();
            return;
        }
        int maxCustom = repository.maxCustomCourses();
        int used = store.getCustomCourses().size();
        if (used >= maxCustom) {
            Toast.makeText(activity, "学校限制最多 " + maxCustom + " 门自定义课程，先删掉一门再加",
                    Toast.LENGTH_LONG).show();
            return;
        }
        LinearLayout body = Ui.linear(activity, true);
        body.setPadding(Ui.dp(activity, 20), Ui.dp(activity, 10), Ui.dp(activity, 20), 0);
        EditText name = Ui.input(activity, "课程名称（必填）");
        EditText teacher = Ui.input(activity, "任课教师");
        EditText room = Ui.input(activity, "上课地点");
        body.addView(name);
        body.addView(Ui.space(activity, 8));
        body.addView(teacher);
        body.addView(Ui.space(activity, 8));
        body.addView(room);
        body.addView(Ui.space(activity, 12));
        Spinner day = spinner(DAYS);
        final String[] labels = periodLabels();
        Spinner startSection = spinner(labels);
        Spinner endSection = spinner(labels);
        final int weeks = maxWeeks();
        String[] weekLabels = new String[weeks];
        for (int i = 0; i < weeks; i++) weekLabels[i] = "第" + (i + 1) + "周";
        Spinner start = spinner(weekLabels);
        Spinner end = spinner(weekLabels);
        start.setSelection(Math.max(0, Math.min(weeks - 1, currentWeek() - 1)));
        end.setSelection(weeks - 1);
        endSection.setSelection(Math.min(labels.length - 1, 1));
        int today = Calendar.getInstance().get(Calendar.DAY_OF_WEEK);
        day.setSelection(today == Calendar.SUNDAY ? 6 : Math.max(0, today - 2));
        body.addView(Ui.caption(activity, "上课星期")); body.addView(day);
        body.addView(Ui.caption(activity, "开始节次")); body.addView(startSection);
        body.addView(Ui.caption(activity, "结束节次")); body.addView(endSection);
        body.addView(Ui.caption(activity, "开始周")); body.addView(start);
        body.addView(Ui.caption(activity, "结束周")); body.addView(end);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(body);
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("添加自定义课程")
                .setView(scroll).setNegativeButton("取消", null)
                .setPositiveButton("保存", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (TextUtils.isEmpty(name.getText().toString().trim())) {
                name.setError("请输入课程名称");
                return;
            }
            if (start.getSelectedItemPosition() > end.getSelectedItemPosition()) {
                Toast.makeText(activity, "开始周不能晚于结束周", Toast.LENGTH_SHORT).show();
                return;
            }
            int from = startSection.getSelectedItemPosition() + 1;
            int to = endSection.getSelectedItemPosition() + 1;
            if (from > to) {
                Toast.makeText(activity, "开始节次不能晚于结束节次", Toast.LENGTH_SHORT).show();
                return;
            }
            int dayOfWeek = day.getSelectedItemPosition() + 1;
            int weekFrom = start.getSelectedItemPosition() + 1;
            int weekTo = end.getSelectedItemPosition() + 1;
            // 冲突判定抽到 CourseConflict（纯逻辑，单元测试与 selfcheck 都能直接跑）。
            // 必须按真实周次逐周比：教务的 weeksText 可能是 "1-12,14-16"，
            // 只看 startWeek..endWeek 会把第 13 周的空档误判成有课。
            String conflict = cn.ztu.campus.data.CourseConflict.firstConflict(
                    repository.getCourses(activity), dayOfWeek, from, to, weekFrom, weekTo);
            if (conflict != null) {
                Toast.makeText(activity, conflict, Toast.LENGTH_LONG).show();
                return;
            }
            Models.Course course = new Models.Course("custom_" + System.currentTimeMillis(),
                    name.getText().toString().trim(), valueOr(teacher, "未填写"), valueOr(room, "地点待定"),
                    dayOfWeek, Math.max(0, (from - 1) / 2), weekFrom, weekTo,
                    (int) (System.currentTimeMillis() % 6), true);
            course.startSection = from;
            course.endSection = to;
            store.addCourse(course);
            week = Math.max(weekFrom, Math.min(weekTo, week));
            dialog.dismiss();
            onShow();
            Toast.makeText(activity, "已添加到课表", Toast.LENGTH_SHORT).show();
        });
    }

    private String valueOr(EditText input, String fallback) {
        String value = input.getText().toString().trim();
        return value.isEmpty() ? fallback : value;
    }

    private Spinner spinner(String[] items) {
        // 走 Ui.spinner：深色模式下系统默认的下拉文字是深灰，几乎看不见。
        return Ui.spinner(activity, items);
    }

    /** 分享课表：JSON（原样数据）/ 日历 .ics（真实日期）/ 长图（课表截图）。 */
    private void exportSchedule() {
        if (repository.getCourses(activity).isEmpty()) {
            Toast.makeText(activity, "当前学期没有课程可导出", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] items = {"分享为日历文件（.ics）", "分享为长图（课表截图）", "分享为 JSON 数据"};
        new AlertDialog.Builder(activity).setTitle("分享课表").setItems(items, (dialog, which) -> {
            if (which == 0) exportIcs();
            else if (which == 1) exportImage();
            else exportJson();
        }).show();
    }

    private void exportJson() {
        List<Models.Course> courses = repository.getCourses(activity);
        String semester = repository.currentSemesterKey();
        String json = store.exportCourses(courses,
                TextUtils.isEmpty(semester) ? "尚未同步学期" : repository.semesterLabel(semester));
        // 文本照旧带在 EXTRA_TEXT（短信/记事本能直接吃），同时落一份 JSON 文件走 URI：
        // 只给 EXTRA_TEXT 时，长 JSON 会被部分接收方截断，也没法让文件管理器存盘。
        java.io.File file = writeShareFile("schedule.json", json);
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_SUBJECT, "昭院通课表");
        share.putExtra(Intent.EXTRA_TEXT, json);
        if (file != null) {
            // 文件版给文件管理器/网盘；EXTRA_TEXT 保留给只看文本的接收方（短信、记事本）。
            share = ShareIntent.forFile(activity, file, "text/plain", "昭院通课表");
            share.putExtra(Intent.EXTRA_TEXT, json);
        }
        activity.startActivity(Intent.createChooser(share, "分享课表 JSON"));
    }

    private void exportIcs() {
        java.util.Date start = Exporter.parseDate(repository.termStartText());
        if (start == null) {
            new AlertDialog.Builder(activity).setTitle("先设置开学日期")
                    .setMessage("日历文件里每个日程都要落成真实日期。现在还没有学期开始日期，"
                            + "算不出第 1 周是哪一天，所以先设置一次开学日期再导出。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("去设置", (dialog, which) -> chooseTermStart()).show();
            return;
        }
        String semester = repository.currentSemesterKey();
        String ics = Exporter.toIcs(repository.getCourses(activity), start,
                TextUtils.isEmpty(semester) ? "" : repository.semesterLabel(semester));
        java.io.File file = writeShareFile("schedule.ics", ics);
        if (file == null) {
            Toast.makeText(activity, "生成日历文件失败", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent share = ShareIntent.forFile(activity, file, "text/calendar", "昭院通课表");
        activity.startActivity(Intent.createChooser(share, "分享日历文件"));
    }

    /** 把课表画成一张长图（不依赖截屏权限，直接绘制当前课表视图）。 */
    private void exportImage() {
        try {
            View sheet = buildImageSheet();
            // 宽度按列数反推：5 列时每列更宽（64dp）、7 列时收到 46dp。
            // 写死 360dp 会让 5 列的图右半边空着、7 列的字挤成一团。
            int width = sheetWidth();
            int height = Ui.dp(activity, 80);
            sheet.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            height = sheet.getMeasuredHeight();
            Bitmap bitmap = Bitmap.createBitmap(width, Math.max(height, Ui.dp(activity, 200)),
                    Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            canvas.drawColor(Ui.SURFACE);
            sheet.layout(0, 0, width, bitmap.getHeight());
            sheet.draw(canvas);
            Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
            mark.setColor(Ui.MUTED);
            mark.setTextSize(Ui.dp(activity, 10));
            canvas.drawText("由昭院通生成 · " + new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
                    .format(new Date()), Ui.dp(activity, 12), bitmap.getHeight() - Ui.dp(activity, 8), mark);
            java.io.File file = new java.io.File(exportDir(), "schedule.png");
            java.io.FileOutputStream out = new java.io.FileOutputStream(file);
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            out.close();
            bitmap.recycle();
            Intent share = ShareIntent.forFile(activity, file, "image/png", "昭院通课表");
            activity.startActivity(Intent.createChooser(share, "分享课表长图"));
        } catch (Exception exc) {
            Toast.makeText(activity, "生成图片失败：" + exc.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    /** 专供导出的课表视图：固定宽度、固定白底，不受当前滚动位置影响。 */
    private View buildImageSheet() {
        int dayCount = sheetDays();
        int periods = periodCount();
        int column = sheetColumnWidth(dayCount);
        int row = Ui.dp(activity, 48);
        int font = sheetFontSize(column);
        LinearLayout sheet = Ui.linear(activity, true);
        // 导出图要单独分享出去，用纯白底，不铺光斑。
        sheet.setBackgroundColor(Ui.SURFACE);
        sheet.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 10), Ui.dp(activity, 10), Ui.dp(activity, 26));
        String semester = repository.currentSemesterKey();
        TextView title = Ui.bold(activity, "昭院通 · 我的课表", 15, Ui.TEXT);
        sheet.addView(title);
        sheet.addView(Ui.caption(activity, (TextUtils.isEmpty(semester) ? ""
                : repository.semesterLabel(semester) + " · ") + "第 " + week + " 周"));
        sheet.addView(Ui.space(activity, 8));

        LinearLayout header = Ui.linear(activity, false);
        header.addView(new View(activity), new LinearLayout.LayoutParams(Ui.dp(activity, 16), Ui.dp(activity, 24)));
        for (int day = 1; day <= dayCount; day++) {
            TextView cell = Ui.bold(activity, DAYS[day - 1], font, Ui.TEXT);
            cell.setGravity(Gravity.CENTER);
            header.addView(cell, new LinearLayout.LayoutParams(column, Ui.dp(activity, 24)));
        }
        sheet.addView(header);

        LinearLayout body = Ui.linear(activity, false);
        LinearLayout gutter = Ui.linear(activity, true);
        for (int period = 1; period <= periods; period++) {
            TextView num = Ui.text(activity, String.valueOf(period), Math.max(9, font - 1), Ui.MUTED);
            num.setGravity(Gravity.CENTER);
            gutter.addView(num, new LinearLayout.LayoutParams(Ui.dp(activity, 16), row));
        }
        body.addView(gutter);
        for (int day = 1; day <= dayCount; day++) {
            LinearLayout dayColumn = Ui.linear(activity, true);
            for (int period = 1; period <= periods; period++) {
                Models.Course hit = null;
                for (Models.Course course : repository.getCourses(activity)) {
                    if (course.dayOfWeek != day) continue;
                    if (!course.activeInWeek(week)) continue;
                    if (course.startPeriod() == period) { hit = course; break; }
                }
                FrameLayout cell = new FrameLayout(activity);
                cell.setBackground(Ui.round(activity, hit == null ? Ui.SHEET : Ui.courseBg(hit.colorIndex), 6));
                if (hit != null) {
                    TextView name = Ui.bold(activity, hit.name, font, Ui.courseFg(hit.colorIndex));
                    name.setMaxLines(4);
                    name.setEllipsize(TextUtils.TruncateAt.END);
                    name.setPadding(Ui.dp(activity, 2), Ui.dp(activity, 2), Ui.dp(activity, 2), Ui.dp(activity, 2));
                    cell.addView(name, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(column - Ui.dp(activity, 2),
                        row - Ui.dp(activity, 2));
                lp.setMargins(Ui.dp(activity, 1), Ui.dp(activity, 1), Ui.dp(activity, 1), Ui.dp(activity, 1));
                dayColumn.addView(cell, lp);
            }
            body.addView(dayColumn);
        }
        sheet.addView(body);
        return sheet;
    }

    /** 导出图包含几天（周末开关）。 */
    private int sheetDays() {
        return store.getBool("show_weekend", true) ? 7 : 5;
    }

    /** 列宽 / 字号 / 图宽都来自 SheetLayout（纯逻辑，有单测）。 */
    private int sheetColumnWidth(int dayCount) {
        return Ui.dp(activity, cn.ztu.campus.data.SheetLayout.columnDp(dayCount));
    }

    private int sheetFontSize(int columnPx) {
        return cn.ztu.campus.data.SheetLayout.fontSp(Math.round(columnPx / density()));
    }

    private int sheetWidth() {
        return Ui.dp(activity, cn.ztu.campus.data.SheetLayout.widthDp(sheetDays()));
    }

    private float density() {
        return activity.getResources().getDisplayMetrics().density;
    }

    private java.io.File exportDir() {
        java.io.File dir = new java.io.File(activity.getCacheDir(), "share");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private java.io.File writeShareFile(String name, String content) {
        try {
            java.io.File file = new java.io.File(exportDir(), name);
            java.io.FileOutputStream out = new java.io.FileOutputStream(file);
            out.write(content.getBytes("UTF-8"));
            out.close();
            return file;
        } catch (Exception ignored) {
            return null;
        }
    }
}
