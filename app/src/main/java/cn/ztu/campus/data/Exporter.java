package cn.ztu.campus.data;

import android.text.TextUtils;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 课表导出：iCalendar（.ics）文本生成。
 *
 * 只有在教务下发了学期开始日期（校历）时才导出，因为 .ics 里必须是真实日历日期；
 * 没有校历时算不出第 1 周是哪一天，此时由界面提示先设置开学日期，绝不拿「今天」冒充。
 */
public final class Exporter {
    private Exporter() {}

    /** 生成 .ics 文本；第一周周一取 termStart 所在周的周一。 */
    public static String toIcs(List<Models.Course> courses, Date termStart, String semesterLabel) {
        StringBuilder sb = new StringBuilder();
        sb.append("BEGIN:VCALENDAR\r\n");
        sb.append("VERSION:2.0\r\n");
        sb.append("PRODID:-//ZTCampus//Schedule//CN\r\n");
        sb.append("CALSCALE:GREGORIAN\r\n");
        sb.append("METHOD:PUBLISH\r\n");
        sb.append("X-WR-CALNAME:").append(esc("昭院通课表 " + safe(semesterLabel))).append("\r\n");
        // 中国无夏令时，直接按本地时间写 floating 时间，导入任何日历都不会偏移。
        sb.append("X-WR-TIMEZONE:Asia/Shanghai\r\n");
        sb.append("BEGIN:VTIMEZONE\r\n");
        sb.append("TZID:Asia/Shanghai\r\n");
        sb.append("BEGIN:STANDARD\r\n");
        sb.append("DTSTART:19700101T000000\r\n");
        sb.append("TZOFFSETFROM:+0800\r\n");
        sb.append("TZOFFSETTO:+0800\r\n");
        sb.append("TZNAME:CST\r\n");
        sb.append("END:STANDARD\r\n");
        sb.append("END:VTIMEZONE\r\n");

        Calendar monday = Calendar.getInstance(Locale.CHINA);
        monday.setTime(termStart);
        monday.set(Calendar.HOUR_OF_DAY, 0);
        monday.set(Calendar.MINUTE, 0);
        monday.set(Calendar.SECOND, 0);
        monday.set(Calendar.MILLISECOND, 0);
        // 归一到「第 1 周周一」：Calendar 里周日是 1，需要单独处理。
        int dayOfWeek = monday.get(Calendar.DAY_OF_WEEK);
        int offset = dayOfWeek == Calendar.SUNDAY ? -6 : Calendar.MONDAY - dayOfWeek;
        monday.add(Calendar.DAY_OF_MONTH, offset);

        // DTSTAMP 按 RFC 5545 必须是 UTC，用独立时区格式化，不能拿本地时间硬拼 Z。
        SimpleDateFormat stamp = new SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.CHINA);
        stamp.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        for (int i = 0; i < courses.size(); i++) {
            Models.Course course = courses.get(i);
            int from = course.startPeriod();
            int to = Math.max(from, course.endPeriod());
            String begin = Models.sectionStart(from);
            String finish = Models.sectionEnd(to);
            boolean allDay = TextUtils.isEmpty(begin) || TextUtils.isEmpty(finish);
            for (int week = 1; week <= 30; week++) {
                if (!course.activeInWeek(week)) continue;
                Calendar day = (Calendar) monday.clone();
                day.add(Calendar.DAY_OF_MONTH, (week - 1) * 7 + Math.max(0, course.dayOfWeek - 1));
                sb.append("BEGIN:VEVENT\r\n");
                sb.append("UID:").append(esc(course.id + "-w" + week)).append("@ztcampus\r\n");
                sb.append("DTSTAMP:").append(stamp.format(new Date())).append("\r\n");
                if (allDay) {
                    // 节次时间没同步到：退化成全天事件，并在描述里说明，避免写出假时间。
                    sb.append("DTSTART;VALUE=DATE:").append(dateOnly(day.getTime())).append("\r\n");
                    Calendar next = (Calendar) day.clone();
                    next.add(Calendar.DAY_OF_MONTH, 1);
                    sb.append("DTEND;VALUE=DATE:").append(dateOnly(next.getTime())).append("\r\n");
                } else {
                    sb.append("DTSTART;TZID=Asia/Shanghai:")
                            .append(dateOnly(day.getTime())).append("T").append(begin.replace(":", "")).append("00\r\n");
                    sb.append("DTEND;TZID=Asia/Shanghai:")
                            .append(dateOnly(day.getTime())).append("T").append(finish.replace(":", "")).append("00\r\n");
                }
                sb.append("SUMMARY:").append(esc(course.name)).append("\r\n");
                StringBuilder desc = new StringBuilder();
                desc.append("第").append(week).append("周 ").append(course.sectionText());
                if (!TextUtils.isEmpty(course.teacher)) desc.append(" · ").append(course.teacher);
                if (allDay) desc.append("（节次时间未同步）");
                if (course.custom) desc.append(" · 自定义课程");
                sb.append("DESCRIPTION:").append(esc(desc.toString())).append("\r\n");
                if (!TextUtils.isEmpty(course.room)) {
                    sb.append("LOCATION:").append(esc(course.room)).append("\r\n");
                }
                sb.append("BEGIN:VALARM\r\n");
                sb.append("TRIGGER:-PT10M\r\n");
                sb.append("ACTION:DISPLAY\r\n");
                sb.append("DESCRIPTION:").append(esc(course.name)).append("\r\n");
                sb.append("END:VALARM\r\n");
                sb.append("END:VEVENT\r\n");
            }
        }
        sb.append("END:VCALENDAR\r\n");
        // 中文 SUMMARY/DESCRIPTION 很容易超过 75 八位组，按 RFC 5545 §3.1 折行后再交出去。
        return IcsFolder.fold(sb.toString());
    }

    /** 解析 yyyy-MM-dd；失败返回 null。 */
    public static Date parseDate(String text) {
        if (TextUtils.isEmpty(text)) return null;
        String value = text.trim().replace("/", "-").replace(".", "-");
        String[] patterns = {"yyyy-MM-dd", "yyyy-M-d", "yyyyMMdd"};
        for (String pattern : patterns) {
            try {
                SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.CHINA);
                format.setLenient(false);
                Date date = format.parse(value);
                if (date != null) return date;
            } catch (Exception ignored) { }
        }
        return null;
    }

    private static String dateOnly(Date date) {
        return new SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(date);
    }

    /** iCalendar 的转义：反斜杠、分号、逗号、换行。 */
    private static String esc(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
                .replace("\r\n", "\\n").replace("\n", "\\n");
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
