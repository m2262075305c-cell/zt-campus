package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * 自定义课程冲突判定回归（纯 JVM）。
 *
 * 样本取自教务真实课表（_dump_20261128_v2/schedule_result.json）：
 * - 概率论与数理统计 d1 3-4节 weeks="1-12,14-16" -> 第 13 周是空档
 * - 概率论与数理统计 d4 8-9节 weeks="2-16" 双周
 * - 定向运动选修一（本科） d5 10-11节 weeks="9"  只有第 9 周
 */
public class CourseConflictTest {

    private static Models.Course course(String name, int day, int from, int to, String weeks, int oddEven) {
        Models.Course c = new Models.Course("id_" + name + day + from, name, "教师", "教室",
                day, (from - 1) / 2, 1, 16, 0, false);
        c.startSection = from;
        c.endSection = to;
        c.weeksText = weeks;
        c.oddEven = oddEven;
        return c;
    }

    private static List<Models.Course> fixture() {
        List<Models.Course> list = new ArrayList<>();
        list.add(course("概率论与数理统计", 1, 3, 4, "1-12,14-16", 0));
        list.add(course("概率论与数理统计", 4, 8, 9, "2-16", 2));
        list.add(course("定向运动选修一（本科）", 5, 10, 11, "9", 0));
        return list;
    }

    @Test
    public void gapWeekIsFree() {
        // 第 13 周概率论没课，同一时段必须允许添加别的课
        assertNull(CourseConflict.firstConflict(fixture(), 1, 3, 4, 13, 13));
    }

    @Test
    public void occupiedWeekIsBlocked() {
        String msg = CourseConflict.firstConflict(fixture(), 1, 3, 4, 5, 5);
        assertNotNull(msg);
        assertTrue(msg, msg.contains("第5周"));
        assertTrue(msg, msg.contains("概率论与数理统计"));
    }

    @Test
    public void gapInRangeReportsTheRealWeek() {
        // 跨 12-14 周添加：第 12、14 周有课，报出来的必须是真正撞上的那一周
        String msg = CourseConflict.firstConflict(fixture(), 1, 3, 4, 12, 14);
        assertNotNull(msg);
        assertTrue(msg, msg.contains("第12周"));
    }

    @Test
    public void oddEvenWeeksAreRespected() {
        // d4 8-9节是双周课：第 9 周（单周）空，第 10 周（双周）被占
        assertNull(CourseConflict.firstConflict(fixture(), 4, 8, 9, 9, 9));
        assertNotNull(CourseConflict.firstConflict(fixture(), 4, 8, 9, 10, 10));
    }

    @Test
    public void adjacentSectionsDoNotConflict() {
        // 3-4 节有课，5-6 节紧邻但不重叠，必须允许
        assertNull(CourseConflict.firstConflict(fixture(), 1, 5, 6, 5, 5));
    }

    @Test
    public void otherDayNeverConflicts() {
        assertNull(CourseConflict.firstConflict(fixture(), 7, 3, 4, 5, 5));
    }

    @Test
    public void singleWeekCourseOnlyBlocksThatWeek() {
        // 定向运动只有第 9 周：第 8、10 周同一时段是空的
        assertNotNull(CourseConflict.firstConflict(fixture(), 5, 10, 11, 9, 9));
        assertNull(CourseConflict.firstConflict(fixture(), 5, 10, 11, 8, 8));
        assertNull(CourseConflict.firstConflict(fixture(), 5, 10, 11, 10, 10));
    }

    @Test
    public void emptyRosterNeverConflicts() {
        assertNull(CourseConflict.firstConflict(new ArrayList<>(), 1, 1, 2, 1, 16));
        assertNull(CourseConflict.firstConflict(null, 1, 1, 2, 1, 16));
    }

    @Test
    public void invalidWeekRangeStillChecksFirstWeek() {
        // weekTo < weekFrom 时按单周处理，不能因为循环一次都不跑就放过冲突
        assertNotNull(CourseConflict.firstConflict(fixture(), 1, 3, 4, 5, 3));
    }

    @Test
    public void messageIsChineseAndActionable() {
        String msg = CourseConflict.firstConflict(fixture(), 1, 3, 4, 5, 5);
        assertNotNull(msg);
        assertEquals("第5周该时段已有「概率论与数理统计」，请换一个节次或周次", msg);
    }
}
