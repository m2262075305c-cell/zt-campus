package cn.ztu.campus.data;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 纯 JVM 回归测试：只覆盖不依赖 Android 的数据逻辑（周次过滤、节次换算、绩点/学分绩、借阅剩余天数）。
 *
 * 样本取自真实抓包 _dump_20261128_v2/schedule_result.json 解析出来的 21 条课程
 * （字段值与设备上 selfcheck 打印的完全一致）。
 *
 * 运行：tools\selftest\run.ps1
 */
public final class SelfTest {
    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        testWeekFilter();
        testOddEven();
        testWeeksText();
        testSectionPeriods();
        testCreditPoint();
        testBorrowingDaysLeft();
        testTimesDaysUntil();

        System.out.println();
        System.out.println("passed=" + passed + " failed=" + failed);
        if (failed > 0) System.exit(1);
    }

    /* ---------------- 周次过滤（真实课表样本） ---------------- */

    private static void testWeekFilter() {
        // 「概率论与数理统计」d1 jc3-4 weeks=1-12,14-16：第 13 周没课。
        Models.Course gap = course("概率论与数理统计", 1, 3, 4, "1-12,14-16", 0);
        check("weeks 1-12,14-16 含第 12 周", gap.activeInWeek(12));
        checkFalse("weeks 1-12,14-16 不含第 13 周", gap.activeInWeek(13));
        check("weeks 1-12,14-16 含第 14 周", gap.activeInWeek(14));

        // 「定向运动选修一（本科）」d5 jc10-11 weeks=9：只有第 9 周一次。
        Models.Course once = course("定向运动选修一（本科）", 5, 10, 11, "9", 0);
        check("weeks=9 含第 9 周", once.activeInWeek(9));
        checkFalse("weeks=9 不含第 8 周", once.activeInWeek(8));
        checkFalse("weeks=9 不含第 10 周", once.activeInWeek(10));

        // 「形势与政策(三)」d6 weeks=10-13。
        Models.Course policy = course("形势与政策(三)", 6, 1, 2, "10-13", 0);
        check("weeks 10-13 含第 10 周", policy.activeInWeek(10));
        checkFalse("weeks 10-13 不含第 9 周", policy.activeInWeek(9));

        // weeksText 为空时回落到 startWeek/endWeek（老缓存兼容）。
        Models.Course legacy = new Models.Course("legacy", "旧缓存课程", "教师", "教室", 2, 1, 3, 8, 0, false);
        check("空 weeksText 回落到 startWeek..endWeek（第 5 周）", legacy.activeInWeek(5));
        checkFalse("空 weeksText 回落到 startWeek..endWeek（第 9 周）", legacy.activeInWeek(9));
    }

    private static void testOddEven() {
        // 单周课：weeks=11-15 oe=1。
        Models.Course odd = course("办公软件高级应用", 2, 10, 11, "11-15", 1);
        check("单周第 11 周有课", odd.activeInWeek(11));
        checkFalse("单周第 12 周无课", odd.activeInWeek(12));
        // 双周课：weeks=10-16 oe=2。
        Models.Course even = course("教学技能训练", 3, 1, 2, "10-16", 2);
        check("双周第 12 周有课", even.activeInWeek(12));
        checkFalse("双周第 11 周无课", even.activeInWeek(11));
        // 双周且起点是双周：weeks=2-16 oe=2。
        Models.Course even2 = course("概率论与数理统计", 4, 8, 9, "2-16", 2);
        check("双周第 2 周有课", even2.activeInWeek(2));
        checkFalse("双周第 3 周无课", even2.activeInWeek(3));
    }

    private static void testWeeksText() {
        checkEquals("weeksText 1-12,14-16 渲染", "第1-12周,14-16周",
                course("x", 1, 1, 2, "1-12,14-16", 0).weeksText());
        checkEquals("weeksText 9 渲染", "第9周", course("x", 1, 1, 2, "9", 0).weeksText());
        checkEquals("单双周补在后面", "第11-15周（单周）",
                course("x", 1, 1, 2, "11-15", 1).weeksText());
        checkEquals("双周补在后面", "第10-16周（双周）",
                course("x", 1, 1, 2, "10-16", 2).weeksText());
    }

    /* ---------------- 节次换算 ---------------- */

    private static void testSectionPeriods() {
        Models.clearSectionTimes();
        // 没有作息表时，末档（section=4）要落到默认最大节次 11，而不是 9-10。
        Models.Course last = new Models.Course("c", "定向运动", "", "", 4, 4, 1, 16, 0, false);
        checkEquals("无作息表时末档结束节次 = maxSection", String.valueOf(Models.maxSection()),
                String.valueOf(last.endPeriod()));

        // 有真实作息表时按节次取时间。
        Models.setSectionTime(1, "08:00", "08:45");
        Models.setSectionTime(2, "08:55", "09:40");
        Models.setSectionTime(10, "16:30", "17:15");
        Models.setSectionTime(11, "17:25", "18:10");
        checkEquals("1-2 节时间", "08:00-09:40", Models.sectionTimeText(1, 2));
        checkEquals("10-11 节时间", "16:30-18:10", Models.sectionTimeText(10, 11));
        check("hasSectionTimes 为真", Models.hasSectionTimes());

        Models.Course real = new Models.Course("c2", "数据库原理", "", "", 1, 0, 1, 16, 0, false);
        real.startSection = 1;
        real.endSection = 2;
        checkEquals("真实节次优先", "1-2节", real.sectionText());
        checkEquals("真实节次时间段", "08:00-09:40", real.sectionTime());
        Models.clearSectionTimes();
        checkEquals("清空后无作息表时间", "", Models.sectionTimeText(1, 2));
    }

    /* ---------------- 绩点与学分绩（真实教务样本） ---------------- */

    private static void testCreditPoint() {
        // grade_result_2026_3.json items[0]：xf=5.0 jd=1.00 xfjd=5.00 bfzcj=86
        Models.Grade grade = new Models.Grade("2026-2027-1", "高等数学(二)", "学科基础课", 5.0, 86);
        grade.scoreText = "86";
        grade.examType = "补考一";
        grade.schoolPoint = 1.00;
        grade.creditPoint = 5.00;
        check("教务下发学分绩", grade.hasCreditPoint());
        checkEquals("学分绩原样取用", "5.00", String.format(Locale.CHINA, "%.2f", grade.creditPointOrCompute()));
        checkEquals("绩点原样取用", "1.00", String.format(Locale.CHINA, "%.2f", grade.gradePoint()));

        // 老缓存没有 xfjd：用 绩点×学分 现算，口径相同。
        Models.Grade old = new Models.Grade("2026-2027-1", "高等数学(二)", "学科基础课", 5.0, 86);
        old.schoolPoint = 1.00;
        old.creditPoint = -1;
        checkFalse("老缓存没有学分绩", old.hasCreditPoint());
        checkEquals("缺失时按 绩点×学分 推算", "5.00",
                String.format(Locale.CHINA, "%.2f", old.creditPointOrCompute()));

        // 教务既没给绩点也没给数值成绩（等级制）：不做任何推算。
        Models.Grade level = new Models.Grade("2026-2027-1", "军训", "实践课", 2.0, 0);
        level.scoreText = "优";
        checkEquals("等级制不推算学分绩", "-1",
                String.format(Locale.CHINA, "%.0f", level.creditPointOrCompute()));

        // 学分绩合计：4 门课 5.0+3.0+2.0+4.0 学分，绩点 1.0/3.6/4.0/2.5。
        double total = 0;
        total += grade.creditPointOrCompute();
        total += old.creditPointOrCompute();
        checkEquals("两门课学分绩合计", "10.00", String.format(Locale.CHINA, "%.2f", total));
    }

    /* ---------------- 借阅剩余天数 ---------------- */

    private static void testBorrowingDaysLeft() {
        String due = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
                .format(new Date(System.currentTimeMillis() + 3L * 86400000L));
        Models.Borrowing borrowing = new Models.Borrowing("b1", "数据结构", "严蔚敏", "TP311",
                "2026-11-20", due, "", 0, "三楼");
        check("应还日期解析成功", borrowing.daysLeft() != Integer.MIN_VALUE);
        check("剩余天数不超过 4 天", borrowing.daysLeft() <= 4);
        checkFalse("未归还", borrowing.returned());

        Models.Borrowing returned = new Models.Borrowing("b2", "算法导论", "", "", "2026-11-01",
                "2026-12-01", "2026-11-20", 1, "");
        check("已归还", returned.returned());
        checkEquals("已归还剩余天数为 MIN_VALUE", String.valueOf(Integer.MIN_VALUE),
                String.valueOf(returned.daysLeft()));

        Models.Borrowing bad = new Models.Borrowing("b3", "无日期", "", "", "", "", "", -1, "");
        checkEquals("无应还日期返回 MIN_VALUE", String.valueOf(Integer.MIN_VALUE),
                String.valueOf(bad.daysLeft()));
        checkEquals("无日期状态文案", "在借", bad.statusText());
    }

    /* ---------------- 日期差 ---------------- */

    private static void testTimesDaysUntil() {
        long now = System.currentTimeMillis();
        checkEquals("今天的考试 daysUntil=1", "1", String.valueOf(Times.daysUntil(now + 1000)));
        checkEquals("三天后的考试 daysUntil=3", "3", String.valueOf(Times.daysUntil(now + 3L * 86400000L)));
        check("昨天的考试 daysUntil<0", Times.daysUntil(now - 86400000L) < 0);

        Calendar calendar = Calendar.getInstance(Locale.CHINA);
        calendar.add(Calendar.DAY_OF_MONTH, 1);
        String text = Times.formatExamTime(calendar.getTimeInMillis());
        check("考试时间文案含「月」与「日」", text.contains("月") && text.contains("日"));
    }

    /* ---------------- 辅助 ---------------- */

    private static Models.Course course(String name, int day, int from, int to, String weeks, int oddEven) {
        Models.Course course = new Models.Course("id_" + name + "_" + day + "_" + from, name,
                "教师", "教室", day, (from - 1) / 2, 1, 16, 0, false);
        course.startSection = from;
        course.endSection = to;
        course.weeksText = weeks;
        course.oddEven = oddEven;
        return course;
    }

    private static void check(String name, boolean value) {
        if (value) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL " + name);
        }
    }

    private static void checkFalse(String name, boolean value) {
        check(name, !value);
    }

    private static void checkEquals(String name, String expected, String actual) {
        if (expected.equals(actual)) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL " + name + "  expected=[" + expected + "] actual=[" + actual + "]");
        }
    }
}
