package cn.ztu.campus.data;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * 课前提醒的纯逻辑（1.9.64）：把「课 + 日期 + 作息表」换算成闹钟触发时刻。
 *
 * <p>不碰 Android API，全部可在纯 JVM 上单测。系统闹钟的调度与撤消见
 * {@code reminder/CourseReminderHelper}，通知的组装见
 * {@code reminder/CourseReminderReceiver}。</p>
 *
 * <p>核心取舍：</p>
 * <ul>
 *   <li>只排「今天 + 明天」两天的课。排得更远没有意义——课表会被教务同步、
 *       用户改周次、调休改写，两天内的数据才是新鲜的；开机/同步/进首页都会重排。</li>
 *   <li>触发点已过就放弃这节课，绝不补弹：上课铃响过再提醒「15 分钟后上课」
 *       只会误导。</li>
 *   <li>周次未知（教务没给校历、用户也没手选）时整个功能静默不排，
 *       首页已有「周次未同步」的提示，不在这里重复造状态。</li>
 * </ul>
 */
public final class CourseReminderPolicy {

    /** 默认提前 15 分钟提醒（与灰鸟课表等主流课表一致）。 */
    public static final int DEFAULT_LEAD_MINUTES = 15;

    private static final long DAY_MS = 24L * 60 * 60 * 1000;

    private CourseReminderPolicy() {}

    /** 当天 00:00 的时间戳（本地时区）。 */
    public static long dayStart(long millis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(millis);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** 毫秒时刻对应的星期：1=周一 … 7=周日（与 Models.Course.dayOfWeek 一致）。 */
    public static int dayOfWeek(long millis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(millis);
        int raw = c.get(Calendar.DAY_OF_WEEK); // 周日=1 … 周六=7
        return raw == Calendar.SUNDAY ? 7 : raw - 1;
    }

    /**
     * 把 "HH:mm" 叠到 dayMillis 所在日历日，返回毫秒时刻。
     * 解析失败（空串、格式不符、越界）返回 0，调用方跳过这节课。
     */
    public static long momentOfDay(long dayMillis, String hhmm) {
        if (hhmm == null) return 0;
        String text = hhmm.trim();
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^(\\d{1,2}):(\\d{2})$").matcher(text);
        if (!m.find()) return 0;
        int hour = Integer.parseInt(m.group(1));
        int minute = Integer.parseInt(m.group(2));
        if (hour > 23 || minute > 59) return 0;
        return dayStart(dayMillis) + (hour * 60L + minute) * 60 * 1000L;
    }

    /**
     * 这节课的提醒触发时刻 = 上课时刻 - 提前量。
     * 上课时刻取不到（作息表缺这节）或触发点已过时返回 0。
     */
    public static long triggerAt(long dayMillis, String startHHmm, int leadMinutes, long nowMillis) {
        long start = momentOfDay(dayMillis, startHHmm);
        if (start <= 0) return 0;
        long trigger = start - leadMinutes * 60L * 1000L;
        return trigger > nowMillis ? trigger : 0;
    }

    /**
     * 某天属于「学期开始日」起的第几周（与 Repository.currentWeekOrZero 同一公式：
     * floor(天数差 / 7) + 1）。termStartMillis <= 0（未同步校历）时返回 fallback
     * （通常是用户手选周）；fallback <= 0 表示周次真的未知，返回 0。
     */
    public static int weekOf(long termStartMillis, long dayMillis, int fallback) {
        if (termStartMillis <= 0) return Math.max(0, fallback);
        long days = (dayStart(dayMillis) - dayStart(termStartMillis)) / DAY_MS;
        int week = (int) Math.floor(days / 7.0) + 1;
        return Math.max(1, week);
    }

    /**
     * 从「某一天的课」里挑出还需要提醒的：作息表能给出上课时刻、
     * 且触发点在未来。保持输入顺序，不排序（课表本身按节次存）。
     */
    public static List<Models.Course> pending(List<Models.Course> courses, long dayMillis,
                                              int leadMinutes, long nowMillis) {
        List<Models.Course> result = new ArrayList<>();
        if (courses == null) return result;
        for (Models.Course course : courses) {
            if (course == null) continue;
            String start = Models.sectionStart(course.startPeriod());
            if (triggerAt(dayMillis, start, leadMinutes, nowMillis) > 0) result.add(course);
        }
        return result;
    }

    /** 课程的唯一闹钟键：同一节课同一天同一提前量只排一次。 */
    public static String alarmKey(Models.Course course, long dayMillis, int leadMinutes) {
        String id = course.id == null ? "" : course.id;
        return id + "|" + dayStart(dayMillis) + "|" + leadMinutes;
    }

    /** 通知栏一句话：「08:00 开始 · 韶华楼403」；地点未知时如实写「地点待定」。 */
    public static String caption(Models.Course course, long dayMillis) {
        String time = Models.sectionStart(course.startPeriod());
        String room = course.room == null || course.room.trim().isEmpty() ? "地点待定" : course.room.trim();
        return (time.isEmpty() ? "即将开始" : time + " 开始") + " · " + room;
    }
}
