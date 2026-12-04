package cn.ztu.campus.data;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 教务「学生学业情况查询」页面的解析器（纯逻辑，无 Android 依赖，可 JVM 单测）。
 *
 * <p><b>为什么是解析 HTML 而不是调 JSON 接口</b>：实测这一页的摘要数据
 * （姓名 / GPA / 计划总课程 / 通过 / 未通过 / 未修 / 在读）是服务端直接渲染在 HTML 里的，
 * 没有独立 JSON 端点；而分类树（各课程类别的学分要求）由页面 JS 通过 AJAX 动态拉取，
 * 反查成本高且易随学校改版失效。所以原生界面只做「摘要」这一块，
 * 需要看明细时仍可打开网页版（JwxtPageActivity）。</p>
 *
 * <p>解析依据（2026-12-04 实测抓取的真实页面，保存样本见 selftest 的 fixture）：
 * <pre>
 *   马永灿 同学，您的课程修读情况（供参考）：( 统计时间 2026-12-04 21:12:22 之前有效)
 *   当前所有课程 平均学分绩点（GPA）： 2.66
 *   计划总课程 106 门 通过 30 门，未通过 0 门；未修 62 门；在读 14 门！
 * </pre>
 * </p>
 */
public final class JwxtAcademicParser {
    private JwxtAcademicParser() { }

    /** 解析结果；取不到的字段为 null / -1，界面按「未知」展示，不编造 0。 */
    public static final class Summary {
        public String name;
        public String statTime;
        public String gpa;
        public int totalCourses = -1;
        public int passed = -1;
        public int failed = -1;
        public int notTaken = -1;
        public int reading = -1;

        public boolean hasAny() {
            return gpa != null || totalCourses >= 0 || passed >= 0;
        }
    }

    /** 把 HTML 压成便于正则的一行（去注释、去 &nbsp;、合并空白）。 */
    private static String flatten(String html) {
        if (html == null) return "";
        return html.replaceAll("<!--[\\s\\S]*?-->", "")
                .replace("&nbsp;", " ")
                .replaceAll("[ \\t\\r\\n]+", " ");
    }

    private static String grab(String text, String regex) {
        Matcher m = Pattern.compile(regex).matcher(text);
        return m.find() ? m.group(1).trim() : null;
    }

    private static int grabInt(String text, String regex) {
        String s = grab(text, regex);
        if (s == null) return -1;
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return -1;
        }
    }

    /** 解析摘要。传入整页 HTML，返回结构化结果。 */
    public static Summary parse(String html) {
        Summary s = new Summary();
        String t = flatten(html);
        if (t.isEmpty()) return s;

        s.name = grab(t, "([\\u4e00-\\u9fa5]{2,10})\\s*同学，您的课程修读情况");
        s.statTime = grab(t, "统计时间\\s*([\\d\\-: ]{10,25}?)之前有效");
        // GPA：全角或半角冒号都可能，数字在紧随的 <font> 里
        s.gpa = grab(t, "GPA）[：:]\\s*<font[^>]*>\\s*([\\d.]+)");
        if (s.gpa == null) {
            // 兜底：GPA）后 120 字符内第一个小数
            s.gpa = grab(t, "GPA）[^0-9]{0,120}?([\\d]+\\.[\\d]+)");
        }
        s.totalCourses = grabInt(t, "计划总课程\\s*(\\d+)\\s*门");
        s.passed = grabInt(t, "通过\\s*(\\d+)\\s*门");
        s.failed = grabInt(t, "未通过\\s*(\\d+)\\s*门");
        s.notTaken = grabInt(t, "未修\\s*(\\d+)\\s*门");
        s.reading = grabInt(t, "在读\\s*(\\d+)\\s*门");
        return s;
    }
}
