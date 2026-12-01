package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Calendar;
import java.util.Date;

import org.junit.Test;

/**
 * 教务考试时间解析（1.9.4）。
 *
 * 这些用例来自真实教务字段形状：ksrq 与 kssj 分两个字段给，kssj 可能只有时分、
 * 可能带日期、可能是区间；1.9.3 把它们统一压在 08:30，这里的断言就是把那个漏洞锁住。
 */
public class TimesTest {

    /** 把「某天某时某分」换算成毫秒，避免测试里写死时间戳（依赖本地时区）。 */
    private static long moment(int year, int month, int day, int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(year, month - 1, day, hour, minute, 0);
        return c.getTimeInMillis();
    }

    @Test
    public void dateAndClockAreCombined() {
        long actual = Times.parseExamMoment("2026-12-07", "09:00");
        assertEquals(moment(2026, 12, 7, 9, 0), actual);
    }

    @Test
    public void afternoonExamKeepsItsHour() {
        // 1.9.3 的 bug：14:30 会被算成 08:30。
        long actual = Times.parseExamMoment("2026-12-07", "14:30");
        assertEquals(moment(2026, 12, 7, 14, 30), actual);
    }

    @Test
    public void clockRangeTakesTheStart() {
        long actual = Times.parseExamMoment("2026-12-07", "09:00~11:00");
        assertEquals(moment(2026, 12, 7, 9, 0), actual);
    }

    @Test
    public void clockWithFullDateTimeWins() {
        long actual = Times.parseExamMoment("", "2026-12-07 15:00");
        assertEquals(moment(2026, 12, 7, 15, 0), actual);
    }

    @Test
    public void dateOnlyFallsBackToFirstMorningSlot() {
        long actual = Times.parseExamMoment("2026-12-07", "");
        assertEquals(moment(2026, 12, 7, 8, 30), actual);
    }

    @Test
    public void singleDigitMonthAndDayAreAccepted() {
        long actual = Times.parseExamMoment("2026/1/5", "8:05");
        assertEquals(moment(2026, 1, 5, 8, 5), actual);
    }

    @Test
    public void unparsableReturnsZeroInsteadOfGuessing() {
        assertEquals(0, Times.parseExamMoment("", ""));
        assertEquals(0, Times.parseExamMoment("待定", "详见通知"));
    }

    @Test
    public void daysUntilIsPositiveForFuture() {
        long future = System.currentTimeMillis() + 36L * 3600L * 1000L;
        assertTrue(Times.daysUntil(future) >= 1);
    }

    @Test
    public void formatUsesChineseMonthAndWeekday() {
        String text = Times.formatExamTime(moment(2026, 12, 7, 9, 0));
        assertTrue(text, text.contains("12月7日"));
        assertTrue(text, text.contains("09:00"));
    }

    @Test
    public void formatPatternIsHonoured() {
        String text = Times.format(new Date(moment(2026, 12, 7, 9, 0)).getTime(), "yyyy-MM-dd");
        assertEquals("2026-12-07", text);
    }
}
