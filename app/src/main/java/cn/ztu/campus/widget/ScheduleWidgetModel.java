package cn.ztu.campus.widget;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

import cn.ztu.campus.data.Models;

/** 桌面课表的真实数据筛选与展示文案（无 Android 依赖，可 JVM 测试）。 */
public final class ScheduleWidgetModel {
    public static final int STATUS_NONE = 0;
    public static final int STATUS_NOW = 1;
    public static final int STATUS_NEXT = 2;

    public static final class Entry {
        public final String name;
        public final String room;
        public final String period;
        public final String time;
        public final int colorIndex;
        /** 进行中 / 下一节 / 普通 */
        public final int status;
        /** 分钟数（0~1439），解析不到为 -1。 */
        final int startMin;
        final int endMin;

        Entry(Models.Course course, int status) {
            name = safe(course.name, "未命名课程");
            room = course.room == null ? "" : course.room.trim();
            period = course.sectionText();
            time = course.sectionTime();
            colorIndex = course.colorIndex;
            this.status = status;
            int[] span = parseSpan(time);
            startMin = span[0];
            endMin = span[1];
        }
    }

    public final List<Entry> entries;
    public final int totalToday;
    public final int week;
    public final boolean weekKnown;
    public final String emptyMessage;

    private ScheduleWidgetModel(List<Entry> entries, int totalToday, int week,
                                boolean weekKnown, String emptyMessage) {
        this.entries = entries;
        this.totalToday = totalToday;
        this.week = week;
        this.weekKnown = weekKnown;
        this.emptyMessage = emptyMessage;
    }

    public static ScheduleWidgetModel build(List<Models.Course> courses, int week,
                                            boolean weekKnown, int day, int limit) {
        Calendar now = Calendar.getInstance();
        int minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        return build(courses, week, weekKnown, day, limit, minutes);
    }

    /**
     * @param courses 教学学期课表（含用户自己的课程），不读取任何演示数据
     * @param week 当前真实教学周；weekKnown=false 时不按第 1 周冒充本周
     * @param day 1=周一…7=周日
     * @param limit 小组件最多显示几门，超出数量由 overflowCount() 表达
     * @param nowMinutes 当天第几分钟（便于测试）
     */
    public static ScheduleWidgetModel build(List<Models.Course> courses, int week,
                                            boolean weekKnown, int day, int limit,
                                            int nowMinutes) {
        List<Models.Course> matches = new ArrayList<>();
        boolean hasAny = courses != null && !courses.isEmpty();
        if (courses != null && day >= 1 && day <= 7) {
            for (Models.Course course : courses) {
                if (course == null || course.dayOfWeek != day) continue;
                // 自定义课程没有学校周次，始终保留；教务课程只有在周次可信时才筛选。
                if (!course.custom && (!weekKnown || !course.activeInWeek(week))) continue;
                matches.add(course);
            }
        }
        Collections.sort(matches, (a, b) -> {
            int byPeriod = Integer.compare(a.startPeriod(), b.startPeriod());
            if (byPeriod != 0) return byPeriod;
            String an = a.name == null ? "" : a.name;
            String bn = b.name == null ? "" : b.name;
            return an.compareTo(bn);
        });

        List<Entry> all = new ArrayList<>();
        int nowIndex = -1;
        int nextIndex = -1;
        for (int i = 0; i < matches.size(); i++) {
            int[] span = parseSpan(matches.get(i).sectionTime());
            if (span[0] < 0) continue;
            if (nowIndex < 0 && nowMinutes >= span[0] && nowMinutes < span[1]) {
                nowIndex = i;
            } else if (nextIndex < 0 && span[0] > nowMinutes) {
                nextIndex = i;
            }
        }
        for (int i = 0; i < matches.size() && i < 6; i++) {
            int status = STATUS_NONE;
            if (nowIndex == i) status = STATUS_NOW;
            else if (nextIndex == i) status = STATUS_NEXT;
            all.add(new Entry(matches.get(i), status));
        }

        List<Entry> visible = new ArrayList<>();
        int cap = Math.max(1, Math.min(6, limit));
        for (int i = 0; i < all.size() && i < cap; i++) visible.add(all.get(i));

        String empty = "";
        if (matches.isEmpty()) {
            if (!hasAny) empty = "尚未同步课表\n打开昭院通登录并同步";
            else if (!weekKnown) empty = "周次尚未确定\n打开课表选择本周";
            else empty = "今天没有课";
        }
        return new ScheduleWidgetModel(visible, matches.size(), week, weekKnown, empty);
    }

    public int overflowCount() {
        return Math.max(0, totalToday - entries.size());
    }

    public String accessibilityText() {
        if (!entries.isEmpty()) {
            StringBuilder out = new StringBuilder("今日课表，");
            for (Entry entry : entries) {
                out.append(entry.period).append('，').append(entry.name);
                if (!entry.room.isEmpty()) out.append('，').append(entry.room);
                if (entry.status == STATUS_NOW) out.append("，正在进行");
                else if (entry.status == STATUS_NEXT) out.append("，下一节");
                out.append('。');
            }
            if (overflowCount() > 0) out.append("另有").append(overflowCount()).append("门课");
            return out.toString();
        }
        return "今日课表。" + emptyMessage.replace('\n', '，');
    }

    /** "08:00-09:40" → [480, 580]；解析不到返回 [-1,-1]。 */
    static int[] parseSpan(String text) {
        int[] none = {-1, -1};
        if (text == null) return none;
        String t = text.trim();
        int dash = t.indexOf('-');
        if (dash <= 0) return none;
        int start = parseClock(t.substring(0, dash));
        int end = parseClock(t.substring(dash + 1));
        if (start < 0 || end < 0) return none;
        return new int[]{start, end};
    }

    private static int parseClock(String value) {
        String v = value == null ? "" : value.trim();
        int colon = v.indexOf(':');
        if (colon <= 0) return -1;
        try {
            int h = Integer.parseInt(v.substring(0, colon));
            int m = Integer.parseInt(v.substring(colon + 1));
            if (h < 0 || h > 23 || m < 0 || m > 59) return -1;
            return h * 60 + m;
        } catch (Exception ignored) {
            return -1;
        }
    }

    private static String safe(String value, String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value.trim();
    }
}
