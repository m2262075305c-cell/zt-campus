package cn.ztu.campus.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 成绩页个人年级映射与过滤生命周期（纯逻辑，无 Android 依赖，可 JVM 单测）。
 *
 * 学校 `/api/schedule/getGradeList` 的「大一 / 大二」是全校当前课表年级字典，
 * 不是某个学生的历史修读年级。个人成绩必须用教务身份里的入学年级计算：
 * 2025 级学生的 2025-2026 学年是大一，2026-2027 学年是大二。
 *
 * 年级与学期是两个独立筛选维度：切学期不应清掉年级；身份或入学年级变化才清空。
 */
public final class GradeFilterPolicy {
    private GradeFilterPolicy() { }

    /**
     * 上下文：学号 + 身份来源 + 教务会话 + 入学年级。任一变化都要让过滤失效。
     * 参数允许为 null，统一按空串处理。
     */
    public static String context(String studentId, String source, boolean jwxtSession, String enrollmentYear) {
        return (studentId == null ? "" : studentId.trim()) + "|"
                + (source == null ? "" : source.trim()) + "|"
                + (jwxtSession ? "1" : "0") + "|"
                + (enrollmentYear == null ? "" : enrollmentYear.trim());
    }

    /**
     * 从真实成绩学期生成当前学生的年级选项：[显示名, 学年起始年]。
     * 只展示确实存在的学期；入学前、格式错误的学期不参与映射，缺少真实入学年级时不猜。
     */
    public static List<String[]> personalGradeYears(List<String> semesters, String enrollmentYear) {
        List<String[]> result = new ArrayList<>();
        int enrollment = parseYear(enrollmentYear);
        if (enrollment < 0 || semesters == null) return result;
        Map<Integer, String> academicYears = new LinkedHashMap<>();
        for (String semester : semesters) {
            if (semester == null) continue;
            String[] parts = semester.trim().split("-");
            if (parts.length < 3) continue;
            int start = parseYear(parts[0]);
            int end = parseYear(parts[1]);
            if (start < enrollment || end != start + 1) continue;
            academicYears.put(start, String.valueOf(end));
        }
        for (Map.Entry<Integer, String> entry : academicYears.entrySet()) {
            int start = entry.getKey();
            result.add(new String[]{gradeName(start - enrollment + 1), String.valueOf(start)});
        }
        Collections.sort(result, Comparator.comparingInt(year -> parseYear(year[1])));
        return result;
    }

    /** 大一、大二……；超出常见学制时仍按真实差值命名，不循环回大一。 */
    static String gradeName(int yearIndex) {
        String[] names = {"大一", "大二", "大三", "大四", "大五", "大六"};
        return yearIndex >= 1 && yearIndex <= names.length
                ? names[yearIndex - 1] : "第" + yearIndex + "学年";
    }

    private static int parseYear(String value) {
        if (value == null || !value.trim().matches("\\d{4}")) return -1;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    /** 过滤非空且记录的上下文与当前不一致时，必须清空。 */
    public static boolean shouldReset(String storedContext, String currentContext, String gradeFilter) {
        if (gradeFilter == null || gradeFilter.trim().isEmpty()) return false;
        String stored = storedContext == null ? "" : storedContext;
        return !stored.equals(currentContext == null ? "" : currentContext);
    }

    /** UI 上的当前过滤说明；没有过滤时返回空串由调用方显示默认副标题。 */
    public static String caption(String gradeName, String gradeFilter) {
        if (gradeFilter == null || gradeFilter.trim().isEmpty()) return "";
        String name = gradeName == null || gradeName.trim().isEmpty() ? gradeFilter : gradeName.trim();
        int start = parseYear(gradeFilter);
        if (start >= 0) name += "（" + start + "-" + (start + 1) + "）";
        return "已按「" + name + "」筛选 · 选「全部」清除";
    }
}
