package cn.ztu.campus.data;

import java.text.SimpleDateFormat;
import java.util.Calendar;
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

    /* ---------------- 考试状态机（纯逻辑，全部可单测） ---------------- */

    /** 考试状态：未开始。 */
    public static final int EXAM_UPCOMING = 0;
    /** 考试状态：正在考试时间内。 */
    public static final int EXAM_ONGOING = 1;
    /** 考试状态：已经结束。 */
    public static final int EXAM_ENDED = 2;

    /** 教务没给结束时刻时的默认考试时长（2 小时，教务排考惯例；仅用于状态判定，不展示为数据）。 */
    public static final long DEFAULT_EXAM_DURATION_MS = 2 * 3600 * 1000L;

    /**
     * 考试结束时刻：教务给了时段区间（"09:00~11:00"）就用区间终点；
     * 没给就按开考 + 默认 2 小时兜底，保证「已结束」能及时翻出来。
     */
    public static long examEndMillis(long startMillis, long parsedEndMillis) {
        if (startMillis <= 0) return 0;
        return parsedEndMillis > startMillis ? parsedEndMillis : startMillis + DEFAULT_EXAM_DURATION_MS;
    }

    /** 考试状态：开考瞬间进入「考试中」，结束瞬间立刻「已结束」，不看日历日、不等教务同步。 */
    public static int examState(long startMillis, long parsedEndMillis, long nowMillis) {
        if (startMillis <= 0) return EXAM_ENDED;
        if (nowMillis < startMillis) return EXAM_UPCOMING;
        if (nowMillis < examEndMillis(startMillis, parsedEndMillis)) return EXAM_ONGOING;
        return EXAM_ENDED;
    }

    /**
     * 倒数天数按日历日算：今天考 = 0，明天考 = 1，跨午夜即变。
     * 与 daysUntil 的「满 24 小时才算一天」不同——倒数牌翻页应该发生在午夜，
     * 而不是开考时刻往前数的同一时刻，用户看到的天数才符合直觉。
     */
    public static int examCountdownDays(long startMillis, long nowMillis) {
        if (startMillis <= 0) return 0;
        return (int) ((midnight(startMillis) - midnight(nowMillis)) / 86400000L);
    }

    /**
     * 下一个状态翻转点：最近的开考时刻、结束时刻、或下一个午夜（倒数天数变化）。
     * 页面据此挂一次性定时器，到点自动刷新；没有翻转点返回 0。
     */
    public static long nextStatusFlip(long nowMillis, long[] starts, long[] ends) {
        long next = Long.MAX_VALUE;
        if (starts != null) {
            for (int i = 0; i < starts.length; i++) {
                long s = starts[i];
                if (s <= 0) continue;
                if (s > nowMillis) next = Math.min(next, s);
                long e = examEndMillis(s, ends == null || i >= ends.length ? 0 : ends[i]);
                if (e > nowMillis) next = Math.min(next, e);
            }
        }
        long mid = midnight(nowMillis) + 86400000L;
        if (mid > nowMillis) next = Math.min(next, mid);
        return next == Long.MAX_VALUE ? 0 : next;
    }

    /** 当天 00:00 的时间戳（本地时区）。 */
    private static long midnight(long millis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(millis);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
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

    /**
     * 解析考试结束时刻：kssj 常是时段区间（"09:00~11:00" / "2026-12-07 09:00-11:00"），
     * 取第二段 HH:mm 作结束。只给了单一时刻就返回 0——调用方用默认时长兜底，不编造结束时间。
     */
    public static long parseExamEndMoment(String dateText, String clockText) {
        String date = dateText == null ? "" : dateText.trim().replace('/', '-').replace('T', ' ');
        String clock = clockText == null ? "" : clockText.trim().replace('/', '-').replace('T', ' ');
        String day = firstDatePart(date);
        if (day.isEmpty()) day = firstDatePart(clock);
        if (day.isEmpty()) return 0;
        int minuteOfDay = secondMinuteOfDay(clock);
        if (minuteOfDay < 0) minuteOfDay = secondMinuteOfDay(date);
        if (minuteOfDay < 0) return 0;
        long midnight = parseDateTime(day, false);
        if (midnight <= 0) return 0;
        return midnight + minuteOfDay * 60000L;
    }

    /** 从任意文本里截出第二段 HH:mm（时段区间的终点）；没有返回 -1。 */
    private static int secondMinuteOfDay(String text) {
        if (text == null) return -1;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(\\d{1,2}):(\\d{2})")
                .matcher(text);
        if (!m.find()) return -1;
        if (!m.find()) return -1;
        int hour = Integer.parseInt(m.group(1));
        int minute = Integer.parseInt(m.group(2));
        if (hour > 23 || minute > 59) return -1;
        return hour * 60 + minute;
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
