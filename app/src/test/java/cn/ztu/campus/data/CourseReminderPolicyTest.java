package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * 课前提醒纯逻辑回归测试（1.9.64）。
 *
 * <p>钉死三条产品约定：</p>
 * <ul>
 *   <li>「HH:mm 叠到某天」只认标准格式，脏数据返回 0（跳过这节课，不猜时间）；</li>
 *   <li>触发点已过就放弃，绝不补弹「15 分钟后上课」的过时提醒；</li>
 *   <li>周次按「学期开始日起 floor(天数差/7)+1」换算，与 Repository 的公式一致。</li>
 * </ul>
 */
public class CourseReminderPolicyTest {

    /** 2026-12-24（周四）00:00 本地时间的毫秒。 */
    private static long day(int year, int month, int dayOfMonth) {
        Calendar c = Calendar.getInstance();
        c.set(year, month - 1, dayOfMonth, 0, 0, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    @Test
    public void momentOfDayParsesStandardClock() {
        long base = day(2026, 12, 24);
        long expect = base + (8 * 60L) * 60 * 1000L;
        assertEquals(expect, CourseReminderPolicy.momentOfDay(base, "08:00"));
        assertEquals(base + (19 * 60L + 30) * 60 * 1000L,
                CourseReminderPolicy.momentOfDay(base, "19:30"));
    }

    @Test
    public void momentOfDayRejectsDirtyInput() {
        long base = day(2026, 12, 24);
        assertEquals(0, CourseReminderPolicy.momentOfDay(base, null));
        assertEquals(0, CourseReminderPolicy.momentOfDay(base, ""));
        assertEquals(0, CourseReminderPolicy.momentOfDay(base, "8点"));
        assertEquals(0, CourseReminderPolicy.momentOfDay(base, "25:00"));
        assertEquals(0, CourseReminderPolicy.momentOfDay(base, "08:60"));
        assertEquals(0, CourseReminderPolicy.momentOfDay(base, "08:00:00"));
    }

    @Test
    public void triggerAtSubtractsLeadAndDropsPast() {
        long base = day(2026, 12, 24);
        long classStart = base + 8 * 3600_000L; // 08:00
        long now = base + 7 * 3600_000L;        // 07:00
        assertEquals(classStart - 15 * 60_000L,
                CourseReminderPolicy.triggerAt(base, "08:00", 15, now));
        // 07:50 时 08:00 的触发点（07:45）已过：返回 0，不补弹
        long late = base + 7 * 3600_000L + 50 * 60_000L;
        assertEquals(0, CourseReminderPolicy.triggerAt(base, "08:00", 15, late));
        // 作息表缺这节（空串）→ 0
        assertEquals(0, CourseReminderPolicy.triggerAt(base, "", 15, now));
    }

    @Test
    public void weekOfMatchesRepositoryFormula() {
        long termStart = day(2026, 9, 1); // 9月1日开学
        assertEquals(1, CourseReminderPolicy.weekOf(termStart, day(2026, 9, 1), 0));
        assertEquals(1, CourseReminderPolicy.weekOf(termStart, day(2026, 9, 7), 0));
        assertEquals(2, CourseReminderPolicy.weekOf(termStart, day(2026, 9, 8), 0));
        assertEquals(17, CourseReminderPolicy.weekOf(termStart, day(2026, 12, 24), 0));
        // 未同步校历：用用户手选周兜底；没手选过返回 0（不冒充第 1 周）
        assertEquals(5, CourseReminderPolicy.weekOf(0, day(2026, 12, 24), 5));
        assertEquals(0, CourseReminderPolicy.weekOf(0, day(2026, 12, 24), 0));
    }

    @Test
    public void pendingFiltersFutureTriggersOnly() {
        long base = day(2026, 12, 24);
        long now = base + 7 * 3600_000L; // 07:00
        Models.setSectionTime(1, "08:00", "08:45");
        Models.setSectionTime(3, "10:00", "10:45");
        Models.setSectionTime(6, "06:00", "06:45");
        Models.Course morning = course("A", 1);
        Models.Course noon = course("B", 3);
        Models.Course early = course("C", 6);   // 06:00 已过
        Models.Course unknown = course("D", 9); // 作息表没有第 9 节
        List<Models.Course> all = new ArrayList<>();
        all.add(morning);
        all.add(noon);
        all.add(early);
        all.add(unknown);
        List<Models.Course> pending = CourseReminderPolicy.pending(all, base, 15, now);
        assertEquals(2, pending.size());
        assertEquals("A", pending.get(0).name);
        assertEquals("B", pending.get(1).name);
        Models.clearSectionTimes();
    }

    @Test
    public void dayOfWeekMatchesCalendar() {
        // 2026-12-24 是周四
        assertEquals(4, CourseReminderPolicy.dayOfWeek(day(2026, 12, 24)));
        // 2026-12-27 是周日 → 7
        assertEquals(7, CourseReminderPolicy.dayOfWeek(day(2026, 12, 27)));
    }

    @Test
    public void alarmKeyIsStableAndDistinct() {
        Models.Course c = course("大学英语", 1);
        long base = day(2026, 12, 24);
        String a = CourseReminderPolicy.alarmKey(c, base, 15);
        assertEquals(a, CourseReminderPolicy.alarmKey(c, base, 15));
        assertTrue(!a.equals(CourseReminderPolicy.alarmKey(c, base + 86_400_000L, 15)));
        assertTrue(!a.equals(CourseReminderPolicy.alarmKey(c, base, 30)));
    }

    @Test
    public void captionFallsBackToUnknownRoom() {
        Models.Course c = course("数据结构", 1);
        c.room = "";
        Models.setSectionTime(1, "08:00", "08:45");
        String text = CourseReminderPolicy.caption(c, day(2026, 12, 24));
        assertTrue(text.contains("08:00"));
        assertTrue(text.contains("地点待定"));
        Models.clearSectionTimes();
    }

    private static Models.Course course(String name, int startSection) {
        Models.Course c = new Models.Course("id-" + name, name, "教师", "教室101",
                4, 0, 1, 20, 0, false);
        c.startSection = startSection;
        c.endSection = startSection + 1;
        return c;
    }
}
