package cn.ztu.campus.data;

import java.util.List;

/**
 * 自定义课程与已有课程的时间冲突判定。
 *
 * 抽成纯逻辑（不碰 Android）有两个原因：
 * 1) 冲突必须按「真实周次」逐周比，教务的 weeksText 可能是 "1-12,14-16"，
 *    只看 startWeek..endWeek 会把第 13 周的空档误判成有课；
 * 2) 这段判定要能被单元测试和 selfcheck 直接跑到，不能只活在对话框的点击回调里。
 */
public final class CourseConflict {
    private CourseConflict() {}

    /**
     * 返回第一条冲突的可读说明；没有冲突返回 null。
     *
     * @param existing 现有课程（含教务与自定义）
     * @param dayOfWeek 1=周一 … 7=周日
     * @param fromPeriod 起始节次（1 起，含）
     * @param toPeriod 结束节次（1 起，含）
     * @param weekFrom 起始周（含）
     * @param weekTo 结束周（含）
     */
    public static String firstConflict(List<Models.Course> existing, int dayOfWeek,
                                       int fromPeriod, int toPeriod, int weekFrom, int weekTo) {
        if (existing == null) return null;
        int start = Math.max(1, weekFrom);
        int end = Math.max(start, weekTo);
        for (Models.Course other : existing) {
            if (other == null) continue;
            if (other.dayOfWeek != dayOfWeek) continue;
            // 节次区间不相交就不冲突（允许紧邻）。
            if (other.startPeriod() > toPeriod || other.endPeriod() < fromPeriod) continue;
            for (int week = start; week <= end; week++) {
                if (!other.activeInWeek(week)) continue;
                return "第" + week + "周该时段已有「" + other.name + "」，请换一个节次或周次";
            }
        }
        return null;
    }
}
