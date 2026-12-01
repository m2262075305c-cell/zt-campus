package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Locale;

/**
 * 数据层回归测试（纯 JVM，不依赖 Android）。
 *
 * 样本全部取自真实抓包解析出来的数据：
 * - 课表：_dump_20261128_v2/schedule_result.json 解析出的 21 条课程
 * - 成绩：_dump_20261128_v2/grade_result_2026_3.json（xf=5.0 / jd=1.00 / xfjd=5.00 / bfzcj=86）
 *
 * 运行：gradlew :app:testDebugUnitTest
 */
public class ModelsTest {

    /* ---------- 周次过滤：教务 weeks 文本 "1-12,14-16" / "9" / 单双周 ---------- */

    @Test
    public void weeksRangeSkipsGapWeek() {
        Models.Course gap = course("概率论与数理统计", 1, 3, 4, "1-12,14-16", 0);
        assertTrue("第 12 周有课", gap.activeInWeek(12));
        assertFalse("第 13 周是空档", gap.activeInWeek(13));
        assertTrue("第 14 周有课", gap.activeInWeek(14));
    }

    @Test
    public void weeksSingleWeekOnly() {
        Models.Course once = course("定向运动选修一（本科）", 5, 10, 11, "9", 0);
        assertTrue(once.activeInWeek(9));
        assertFalse(once.activeInWeek(8));
        assertFalse(once.activeInWeek(10));
    }

    @Test
    public void weeksRangeTenToThirteen() {
        Models.Course policy = course("形势与政策(三)", 6, 1, 2, "10-13", 0);
        assertTrue(policy.activeInWeek(10));
        assertFalse(policy.activeInWeek(9));
    }

    @Test
    public void emptyWeeksTextFallsBackToStartEndWeek() {
        Models.Course legacy = new Models.Course("legacy", "旧缓存课程", "教师", "教室", 2, 1, 3, 8, 0, false);
        assertTrue(legacy.activeInWeek(5));
        assertFalse(legacy.activeInWeek(9));
    }

    @Test
    public void oddWeekFilter() {
        Models.Course odd = course("办公软件高级应用", 2, 10, 11, "11-15", 1);
        assertTrue(odd.activeInWeek(11));
        assertFalse(odd.activeInWeek(12));
    }

    @Test
    public void evenWeekFilter() {
        Models.Course even = course("教学技能训练", 3, 1, 2, "10-16", 2);
        assertTrue(even.activeInWeek(12));
        assertFalse(even.activeInWeek(11));

        Models.Course even2 = course("概率论与数理统计", 4, 8, 9, "2-16", 2);
        assertTrue(even2.activeInWeek(2));
        assertFalse(even2.activeInWeek(3));
    }

    /* ---------- 周次文案 ---------- */

    @Test
    public void weeksTextRendering() {
        assertEquals("第1-12周,14-16周", course("x", 1, 1, 2, "1-12,14-16", 0).weeksText());
        assertEquals("第9周", course("x", 1, 1, 2, "9", 0).weeksText());
        assertEquals("第11-15周（单周）", course("x", 1, 1, 2, "11-15", 1).weeksText());
        assertEquals("第10-16周（双周）", course("x", 1, 1, 2, "10-16", 2).weeksText());
    }

    /* ---------- 节次换算 ---------- */

    @Test
    public void lastSectionWithoutTimetableUsesMaxSection() {
        Models.clearSectionTimes();
        Models.Course last = new Models.Course("c", "定向运动", "", "", 4, 4, 1, 16, 0, false);
        assertEquals(Models.maxSection(), last.endPeriod());
    }

    @Test
    public void sectionTimesFromTimetable() {
        Models.clearSectionTimes();
        try {
            Models.setSectionTime(1, "08:00", "08:45");
            Models.setSectionTime(2, "08:55", "09:40");
            Models.setSectionTime(10, "16:30", "17:15");
            Models.setSectionTime(11, "17:25", "18:10");
            assertEquals("08:00-09:40", Models.sectionTimeText(1, 2));
            assertEquals("16:30-18:10", Models.sectionTimeText(10, 11));
            assertTrue(Models.hasSectionTimes());

            Models.Course real = new Models.Course("c2", "数据库原理", "", "", 1, 0, 1, 16, 0, false);
            real.startSection = 1;
            real.endSection = 2;
            assertEquals("1-2节", real.sectionText());
            assertEquals("08:00-09:40", real.sectionTime());
        } finally {
            Models.clearSectionTimes();
        }
        assertEquals("", Models.sectionTimeText(1, 2));
    }

    /* ---------- 绩点与学分绩 ---------- */

    @Test
    public void schoolCreditPointUsedAsIs() {
        Models.Grade grade = new Models.Grade("2026-2027-1", "高等数学(二)", "学科基础课", 5.0, 86);
        grade.scoreText = "86";
        grade.examType = "补考一";
        grade.schoolPoint = 1.00;
        grade.creditPoint = 5.00;

        assertTrue(grade.hasCreditPoint());
        assertEquals(5.00, grade.creditPointOrCompute(), 0.001);
        assertEquals(1.00, grade.gradePoint(), 0.001);
    }

    @Test
    public void missingCreditPointIsComputedFromPointTimesCredit() {
        Models.Grade old = new Models.Grade("2026-2027-1", "高等数学(二)", "学科基础课", 5.0, 86);
        old.schoolPoint = 1.00;
        old.creditPoint = -1;

        assertFalse(old.hasCreditPoint());
        assertEquals(5.00, old.creditPointOrCompute(), 0.001);
    }

    @Test
    public void levelGradeNeverInventsCreditPoint() {
        Models.Grade level = new Models.Grade("2026-2027-1", "军训", "实践课", 2.0, 0);
        level.scoreText = "优";
        assertEquals(-1.0, level.creditPointOrCompute(), 0.001);
        assertEquals("优", level.scoreDisplay());
    }

    @Test
    public void creditPointTotalAddsUp() {
        Models.Grade a = new Models.Grade("s", "高等数学(二)", "学科基础课", 5.0, 86);
        a.schoolPoint = 1.00;
        Models.Grade b = new Models.Grade("s", "大学英语(一)", "必修课", 3.0, 90);
        b.schoolPoint = 3.60;
        assertEquals(5.00 + 10.80, a.creditPointOrCompute() + b.creditPointOrCompute(), 0.001);
    }



    @Test
    public void daysUntilCountsCalendarDays() {
        long now = System.currentTimeMillis();
        assertEquals(1, Times.daysUntil(now + 1000));
        assertEquals(3, Times.daysUntil(now + 3L * 86400000L));
        assertTrue(Times.daysUntil(now - 86400000L) < 0);
    }

    @Test
    public void examTimeTextIsChinese() {
        String text = Times.formatExamTime(System.currentTimeMillis() + 86400000L);
        assertTrue(text, text.contains("月") && text.contains("日"));
    }

    /* ---------- 辅助 ---------- */

    private static Models.Course course(String name, int day, int from, int to, String weeks, int oddEven) {
        Models.Course course = new Models.Course("id_" + name + "_" + day + "_" + from, name,
                "教师", "教室", day, (from - 1) / 2, 1, 16, 0, false);
        course.startSection = from;
        course.endSection = to;
        course.weeksText = weeks;
        course.oddEven = oddEven;
        return course;
    }
}
