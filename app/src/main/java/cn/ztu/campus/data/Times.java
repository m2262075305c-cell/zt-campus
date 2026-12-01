package cn.ztu.campus.data;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 时间与日期的统一格式化（原来挂在演示仓库上，现在与数据源解耦）。 */
public final class Times {
    private Times() {
    }

    /** "12月7日 周一 09:00"。 */
    public static String formatExamTime(long millis) {
        return new SimpleDateFormat("M月d日 E HH:mm", Locale.CHINA).format(new Date(millis));
    }

    /** 距目标时间还有几天（向上取整，已过期为负）。 */
    public static int daysUntil(long millis) {
        long diff = millis - System.currentTimeMillis();
        return (int) Math.ceil(diff / 86400000.0);
    }

    public static String format(long millis, String pattern) {
        return new SimpleDateFormat(pattern, Locale.CHINA).format(new Date(millis));
    }

    /** 只给日期时按上午第一场 08:30 起考（教务排考惯例），与 1.9.3 之前的行为一致。 */
    private static final int DEFAULT_EXAM_MINUTE_OF_DAY = 8 * 60 + 30;

    /**
     * 解析教务考试时间（纯逻辑，可单测）。
     *
     * 教务 jqGrid 的两个字段是分开给的，形状不固定：
     * <ul>
     *   <li>{@code ksrq="2026-12-07"} + {@code kssj="09:00"}（最常见）</li>
     *   <li>{@code kssj="2026-12-07 09:00~11:00"}（有的学校把日期塞进 kssj）</li>
     *   <li>{@code kssj="09:00-11:00"}（只给时段）</li>
     *   <li>只有 {@code ksrq}，没有开始时间</li>
     * </ul>
     *
     * 1.9.4 修正：1.9.3 的 examTimeOf 先拿 kssj 整体去 parse，只给 "09:00" 时必然失败，
     * 于是退回 ksrq 单独解析、被统一按 08:30 计，把真实的 09:00/14:30 全丢了。
     * 这里改成「先拼日期+开始时间，拼不出才退回默认时刻」。
     *
     * @param dateText 日期字段（ksrq），可为空
     * @param clockText 时间字段（kssj），可为空；可以带日期、可以是区间
     * @return 毫秒时间戳；解析不出返回 0（调用方据此丢弃该行，不编造时间）
     */
    public static long parseExamMoment(String dateText, String clockText) {
        String date = dateText == null ? "" : dateText.trim().replace('/', '-').replace('T', ' ');
        String clock = clockText == null ? "" : clockText.trim().replace('/', '-').replace('T', ' ');

        // 情形一：时间字段自己就带完整日期（"2026-12-07 09:00~11:00" / "2026-12-07 09:00:00"）
        long full = parseDateTime(date.isEmpty() ? clock : date + " " + clock, true);
        if (full > 0) return full;

        // 情形二：日期字段带日期，时间字段只有时分（"09:00" / "09:00-11:00" / "9:00~11:00"）
        String day = firstDatePart(date);
        if (day.isEmpty()) day = firstDatePart(clock);
        if (day.isEmpty()) return 0;

        int minuteOfDay = firstMinuteOfDay(clock);
        if (minuteOfDay < 0) minuteOfDay = firstMinuteOfDay(date);
        if (minuteOfDay < 0) minuteOfDay = DEFAULT_EXAM_MINUTE_OF_DAY;

        long midnight = parseDateTime(day, false);
        if (midnight <= 0) return 0;
        return midnight + minuteOfDay * 60000L;
    }

    /** 从任意文本里截出第一段 yyyy-MM-dd；没有返回空串。 */
    private static String firstDatePart(String text) {
        if (text == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})")
                .matcher(text);
        if (!m.find()) return "";
        return m.group(1) + "-" + pad2(m.group(2)) + "-" + pad2(m.group(3));
    }

    /** 从任意文本里截出第一个 HH:mm 并换算成「当天第几分钟」；没有返回 -1。 */
    private static int firstMinuteOfDay(String text) {
        if (text == null) return -1;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(\\d{1,2}):(\\d{2})")
                .matcher(text);
        if (!m.find()) return -1;
        int hour = Integer.parseInt(m.group(1));
        int minute = Integer.parseInt(m.group(2));
        if (hour > 23 || minute > 59) return -1;
        return hour * 60 + minute;
    }

    private static String pad2(String value) {
        return value.length() >= 2 ? value : "0" + value;
    }

    /** 解析 yyyy-MM-dd[ HH:mm[:ss]]；strict 为 true 时要求带时分。 */
    private static long parseDateTime(String text, boolean strict) {
        if (text == null) return 0;
        String value = text.trim().replace('/', '-').replace('T', ' ');
        String[] patterns = strict
                ? new String[]{"yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm"}
                : new String[]{"yyyy-MM-dd"};
        for (String pattern : patterns) {
            try {
                SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.CHINA);
                format.setLenient(false);
                Date date = format.parse(value);
                if (date != null) return date.getTime();
            } catch (Exception ignored) {
                // 换下一个 pattern
            }
        }
        return 0;
    }
}
