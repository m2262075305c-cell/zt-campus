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

    /* ---------------- 考试状态机与结束时刻（1.9.55） ---------------- */

    @Test
    public void endMomentTakesRangeEnd() {
        assertEquals(moment(2026, 12, 7, 11, 0),
                Times.parseExamEndMoment("2026-12-07", "09:00~11:00"));
        assertEquals(moment(2026, 12, 7, 16, 0),
                Times.parseExamEndMoment("", "2026-12-07 14:00-16:00"));
        assertEquals(moment(2026, 1, 5, 10, 5),
                Times.parseExamEndMoment("2026/1/5", "8:05~10:05"));
    }

    @Test
    public void endMomentMissingWhenNoRange() {
        // 单一时刻/无时间/纯日期都没有区间终点，返回 0 交给默认时长兜底，不编造。
        assertEquals(0, Times.parseExamEndMoment("2026-12-07", "09:00"));
        assertEquals(0, Times.parseExamEndMoment("2026-12-07", ""));
        assertEquals(0, Times.parseExamEndMoment("", ""));
        assertEquals(0, Times.parseExamEndMoment("待定", "详见通知"));
    }

    @Test
    public void examStateFlipsExactlyAtStartAndEnd() {
        long start = moment(2026, 12, 18, 19, 0);
        long end = moment(2026, 12, 18, 21, 0);
        assertEquals(Times.EXAM_UPCOMING, Times.examState(start, end, start - 1));
        assertEquals(Times.EXAM_ONGOING, Times.examState(start, end, start));
        assertEquals(Times.EXAM_ONGOING, Times.examState(start, end, end - 1));
        assertEquals(Times.EXAM_ENDED, Times.examState(start, end, end));
        assertEquals(Times.EXAM_ENDED, Times.examState(start, end, end + 1));
    }

    @Test
    public void examStateUsesDefaultDurationWhenEndUnknown() {
        long start = moment(2026, 12, 18, 19, 0);
        // 没给结束时刻：开赛后 1 小时仍考试中，3 小时后已结束。
        assertEquals(Times.EXAM_ONGOING, Times.examState(start, 0, start + 3600_000L));
        assertEquals(Times.EXAM_ENDED, Times.examState(start, 0, start + 3 * 3600_000L));
        assertEquals(Times.EXAM_ENDED, Times.examState(0, 0, start));
    }

    @Test
    public void countdownCountsCalendarDays() {
        // 日历日语义：今晚 23 点到明早 1 点的考试也算「明天」（1 天），不按满 24 小时。
        long today23 = moment(2026, 12, 13, 23, 0);
        assertEquals(1, Times.examCountdownDays(moment(2026, 12, 14, 1, 0), today23));
        assertEquals(0, Times.examCountdownDays(moment(2026, 12, 13, 8, 0), today23));
        assertEquals(5, Times.examCountdownDays(moment(2026, 12, 18, 19, 0), moment(2026, 12, 13, 8, 0)));
        assertTrue(Times.examCountdownDays(moment(2026, 12, 12, 9, 0), today23) < 0);
        assertEquals(0, Times.examCountdownDays(0, today23));
    }

    @Test
    public void nextStatusFlipPicksEarliestBoundary() {
        long now = moment(2026, 12, 13, 20, 0);
        long start = moment(2026, 12, 14, 9, 0);
        long end = moment(2026, 12, 14, 11, 0);
        // 开考比午夜远？不：午夜 00:00 先于明早 9 点，翻转点是午夜。
        assertEquals(moment(2026, 12, 14, 0, 0), Times.nextStatusFlip(now, new long[]{start}, new long[]{end}));
        // 开考在午夜前：翻转点是开考时刻。
        long soon = moment(2026, 12, 13, 22, 0);
        assertEquals(soon, Times.nextStatusFlip(now, new long[]{soon}, new long[]{0}));
        // 正在考：翻转点是结束时刻（含默认时长兜底）。
        long during = moment(2026, 12, 13, 20, 30);
        assertEquals(moment(2026, 12, 13, 22, 30),
                Times.nextStatusFlip(during, new long[]{moment(2026, 12, 13, 20, 30)}, new long[]{0}));
        // 全部结束：只剩午夜（倒数天数仍要翻页）。
        long past = moment(2026, 12, 10, 9, 0);
        assertEquals(moment(2026, 12, 14, 0, 0),
                Times.nextStatusFlip(now, new long[]{past}, new long[]{0}));
        // 空表也有午夜翻转；null 安全。
        assertEquals(moment(2026, 12, 14, 0, 0), Times.nextStatusFlip(now, new long[0], new long[0]));
        assertEquals(moment(2026, 12, 14, 0, 0), Times.nextStatusFlip(now, null, null));
    }
}
