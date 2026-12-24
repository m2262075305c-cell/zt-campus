package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Calendar;
import java.util.List;

/**
 * 上课进行态纯逻辑回归测试（1.9.64）。
 *
 * <p>钉死三条约定：</p>
 * <ul>
 *   <li>只有「作息表能给出完整起止时间」的课才有进行态（缺下课边界的课不做）；</li>
 *   <li>进行中区间是「含上课瞬间、不含下课瞬间」——下课立刻翻页；</li>
 *   <li>进度按已上课时占比取整，边界外钉在 0 与 100。</li>
 * </ul>
 */
public class ClassProgressPolicyTest {

    private static long day(int year, int month, int dayOfMonth, int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.set(year, month - 1, dayOfMonth, hour, minute, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    @Test
    public void sessionsOfKeepsOnlyFullyTimedCourses() {
        long base = day(2026, 12, 25, 0, 0);
        Models.setSectionTime(7, "13:40", "14:25");
        Models.setSectionTime(8, "14:30", "15:15");
        Models.setSectionTime(9, "15:25", ""); // 缺下课时间
        Models.Course full = course("A", 7, 8);
        Models.Course broken = course("B", 9, 9);
        List<ClassProgressPolicy.Session> sessions = ClassProgressPolicy.sessionsOf(
                java.util.Arrays.asList(full, broken), base);
        assertEquals(1, sessions.size());
        assertEquals("A", sessions.get(0).course.name);
        assertEquals(day(2026, 12, 25, 13, 40), sessions.get(0).startMillis);
        assertEquals(day(2026, 12, 25, 15, 15), sessions.get(0).endMillis);
        Models.clearSectionTimes();
    }

    @Test
    public void ongoingIncludesStartExcludesEnd() {
        long start = day(2026, 12, 25, 13, 40);
        long end = day(2026, 12, 25, 15, 15);
        assertFalse(ClassProgressPolicy.isOngoing(start, end, start - 1));
        assertTrue(ClassProgressPolicy.isOngoing(start, end, start));
        assertTrue(ClassProgressPolicy.isOngoing(start, end, end - 1));
        assertFalse(ClassProgressPolicy.isOngoing(start, end, end));
        // 数据残缺（end 不晚于 start）永远不在进行
        assertFalse(ClassProgressPolicy.isOngoing(start, start, start));
    }

    @Test
    public void progressPercentClampsAtBounds() {
        long start = day(2026, 12, 25, 13, 40);
        long end = day(2026, 12, 25, 15, 15); // 95 分钟
        assertEquals(0, ClassProgressPolicy.progressPercent(start, end, start));
        assertEquals(50, ClassProgressPolicy.progressPercent(start, end,
                start + (end - start) / 2));
        assertEquals(100, ClassProgressPolicy.progressPercent(start, end, end));
        assertEquals(0, ClassProgressPolicy.progressPercent(0, 0, start));
    }

    @Test
    public void minutesLeftRoundsUpAndStopsAtZero() {
        long end = day(2026, 12, 25, 15, 15);
        assertEquals(60, ClassProgressPolicy.minutesLeft(end, end - 60 * 60_000L));
        assertEquals(1, ClassProgressPolicy.minutesLeft(end, end - 30_000L));
        assertEquals(0, ClassProgressPolicy.minutesLeft(end, end));
        assertEquals(0, ClassProgressPolicy.minutesLeft(end, end + 60_000L));
    }

    @Test
    public void titleFallsBackGracefully() {
        Models.Course c = course("数据结构", 7, 8);
        c.room = "韶华楼403";
        assertEquals("数据结构 · 韶华楼403", ClassProgressPolicy.title(c));
        c.room = "";
        assertEquals("数据结构", ClassProgressPolicy.title(c));
    }

    @Test
    public void alarmKeySeparatesStartAndEnd() {
        Models.Course c = course("A", 7, 8);
        long base = day(2026, 12, 25, 0, 0);
        assertTrue(!ClassProgressPolicy.alarmKey(true, c, base)
                .equals(ClassProgressPolicy.alarmKey(false, c, base)));
        assertEquals(ClassProgressPolicy.alarmKey(true, c, base),
                ClassProgressPolicy.alarmKey(true, c, base));
    }

    private static Models.Course course(String name, int startSection, int endSection) {
        Models.Course c = new Models.Course("id-" + name, name, "教师", "教室101",
                5, 0, 1, 20, 0, false);
        c.startSection = startSection;
        c.endSection = endSection;
        return c;
    }
}
