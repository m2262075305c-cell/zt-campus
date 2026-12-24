package cn.ztu.campus.data;

import java.util.ArrayList;
import java.util.List;

/**
 * 上课进行态的纯逻辑（1.9.64）：把「今天的课 + 作息表」换算成
 * 「哪些课正在进行 / 进度百分比 / 边界闹钟时刻」。
 *
 * <p>不碰 Android API，全部可在纯 JVM 单测。调度与通知见
 * {@code reminder/ClassProgressHelper} 与 {@code reminder/ClassProgressReceiver}。</p>
 *
 * <p>设计要点：通知的倒数由系统 Chronometer 自己刷新（setUsesChronometer +
 * setChronometerCountDown），App 只在「上课 / 下课」两个边界各排一次闹钟，
 * 不需要前台服务，也不需要每分钟唤醒。</p>
 */
public final class ClassProgressPolicy {

    private ClassProgressPolicy() {}

    /** 一节课的进行中区间（毫秒）。 */
    public static final class Session {
        public final Models.Course course;
        public final long startMillis;
        public final long endMillis;

        public Session(Models.Course course, long startMillis, long endMillis) {
            this.course = course;
            this.startMillis = startMillis;
            this.endMillis = endMillis;
        }
    }

    /**
     * 从「某一天的课」里算出进行中区间：作息表能给出完整起止时间的课才保留
     * （只有开始没有结束的课，取不到下课边界，宁可不做进行态）。
     */
    public static List<Session> sessionsOf(List<Models.Course> courses, long dayMillis) {
        List<Session> result = new ArrayList<>();
        if (courses == null) return result;
        for (Models.Course course : courses) {
            if (course == null) continue;
            long start = CourseReminderPolicy.momentOfDay(dayMillis,
                    Models.sectionStart(course.startPeriod()));
            long end = CourseReminderPolicy.momentOfDay(dayMillis,
                    Models.sectionEnd(course.endPeriod()));
            if (start <= 0 || end <= start) continue;
            result.add(new Session(course, start, end));
        }
        return result;
    }

    /** 此刻是否正在上课（start 含，end 不含——下课瞬间立刻翻「已下课」）。 */
    public static boolean isOngoing(long startMillis, long endMillis, long nowMillis) {
        return startMillis > 0 && endMillis > startMillis
                && nowMillis >= startMillis && nowMillis < endMillis;
    }

    /** 进度百分比 0-100；未开始为 0，进行中按已上课时间占比，结束后为 100。 */
    public static int progressPercent(long startMillis, long endMillis, long nowMillis) {
        if (startMillis <= 0 || endMillis <= startMillis) return 0;
        if (nowMillis <= startMillis) return 0;
        if (nowMillis >= endMillis) return 100;
        return (int) ((nowMillis - startMillis) * 100 / (endMillis - startMillis));
    }

    /** 距下课的整分钟数（向上取整）；已下课返回 0。 */
    public static int minutesLeft(long endMillis, long nowMillis) {
        long left = endMillis - nowMillis;
        if (left <= 0) return 0;
        return (int) ((left + 59_999L) / 60_000L);
    }

    /** 通知文案：「数据结构 · 韶华楼403」；地点未知省略。 */
    public static String title(Models.Course course) {
        String name = course == null || course.name == null || course.name.isEmpty() ? "课程" : course.name;
        String room = course == null || course.room == null ? "" : course.room.trim();
        return room.isEmpty() ? name : name + " · " + room;
    }

    /** 唯一闹钟键：边界（上课/下课）+ 课程 + 日期。 */
    public static String alarmKey(boolean start, Models.Course course, long dayMillis) {
        String id = course.id == null ? "" : course.id;
        return (start ? "start" : "end") + "|" + id + "|" + CourseReminderPolicy.dayStart(dayMillis);
    }
}
