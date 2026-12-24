package cn.ztu.campus.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** GPA 多学期趋势的纯数据逻辑：只汇总真实成绩，无法计算的学期不参与绘图。 */
public final class GradeTrendPolicy {
    private GradeTrendPolicy() { }

    public static final class Point {
        public final String semester;
        public final String shortLabel;
        public final double gpa;
        public final boolean estimated;

        private Point(String semester, String shortLabel, double gpa, boolean estimated) {
            this.semester = semester;
            this.shortLabel = shortLabel;
            this.gpa = gpa;
            this.estimated = estimated;
        }
    }

    /** 空学期、零学分及既无成绩又无教务绩点的学期跳过，绝不把不可计算当成 GPA 0。 */
    public static List<Point> build(Map<String, ? extends List<Models.Grade>> gradesBySemester) {
        List<Point> result = new ArrayList<>();
        if (gradesBySemester == null || gradesBySemester.isEmpty()) return result;
        List<String> keys = new ArrayList<>(gradesBySemester.keySet());
        Collections.sort(keys, new Comparator<String>() {
            @Override public int compare(String left, String right) {
                return compareSemesters(left, right);
            }
        });
        for (String key : keys) {
            Summary summary = summarize(gradesBySemester.get(key));
            if (summary.credits > 0 && Double.isFinite(summary.gpa)) {
                result.add(new Point(key, shortLabel(key), summary.gpa, summary.estimated));
            }
        }
        return result;
    }

    /** 与成绩页相同的 GPA 口径；不可计算时 credits=0，调用方不得显示 0。 */
    public static Summary summarize(List<Models.Grade> grades) {
        double credits = 0;
        double weighted = 0;
        boolean estimated = false;
        if (grades != null) {
            for (Models.Grade grade : grades) {
                if (grade == null || grade.credit <= 0) continue;
                if (!grade.hasSchoolPoint() && !grade.hasNumericScore()) continue;
                weighted += grade.gradePoint() * grade.credit;
                credits += grade.credit;
                if (!grade.hasSchoolPoint()) estimated = true;
            }
        }
        return new Summary(credits, credits > 0 ? weighted / credits : Double.NaN, estimated);
    }

    public static final class Summary {
        public final double credits;
        public final double gpa;
        public final boolean estimated;

        private Summary(double credits, double gpa, boolean estimated) {
            this.credits = credits;
            this.gpa = gpa;
            this.estimated = estimated;
        }
    }

    /** 两行短标签适配窄屏，例如「25-26」+「秋」。解析失败保留原 key。 */
    public static String shortLabel(String semester) {
        String[] parts = parts(semester);
        if (parts == null) return semester == null ? "" : semester;
        String start = parts[0].length() >= 2 ? parts[0].substring(parts[0].length() - 2) : parts[0];
        String end = parts[1].length() >= 2 ? parts[1].substring(parts[1].length() - 2) : parts[1];
        String term = "2".equals(parts[2]) ? "春" : ("3".equals(parts[2]) ? "短" : "秋");
        return start + "-" + end + "\n" + term;
    }

    /** 可解析的标准学期优先按学年、学期排序；异常 key 以稳定字典序放在后面。 */
    public static int compareSemesters(String left, String right) {
        String[] a = parts(left);
        String[] b = parts(right);
        if (a == null && b == null) return safe(left).compareTo(safe(right));
        if (a == null) return 1;
        if (b == null) return -1;
        for (int i = 0; i < 3; i++) {
            int compared = Integer.compare(parseInt(a[i]), parseInt(b[i]));
            if (compared != 0) return compared;
        }
        return safe(left).compareTo(safe(right));
    }

    private static String[] parts(String semester) {
        if (semester == null) return null;
        String[] parts = semester.trim().split("-");
        if (parts.length != 3) return null;
        for (String part : parts) {
            if (part.isEmpty()) return null;
            for (int i = 0; i < part.length(); i++) {
                if (!Character.isDigit(part.charAt(i))) return null;
            }
        }
        return parts;
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (Exception exc) {
            return Integer.MAX_VALUE;
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
