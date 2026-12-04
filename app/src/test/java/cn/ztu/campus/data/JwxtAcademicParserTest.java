package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 教务学业情况页解析测试。
 *
 * <p>样本取自 2026-12-04 实测抓取的真实页面片段（已去掉个人身份细节），
 * 结构与学校 JSP 模板一致。</p>
 */
public class JwxtAcademicParserTest {

    /** 真实页面里摘要那一段（保留了 font / 注释 / &nbsp; 等原始结构）。 */
    private static final String SAMPLE =
            "<div role=\"alert\"><font size=\"2px\" style=\"font-weight: bold\">某同学&nbsp;同学，您的课程修读情况（供参考）：(\n" +
            " 统计时间<!-- 统计时间 -->2026-12-04 21:12:22之前有效<!-- 之前有效 -->)</font>\n" +
            "<font size=\"2px\">当前所有课程<!-- 当前所有课程 -->\n" +
            "<a class=\"clj\" name=\"showGpa\"> 平均学分绩点<!-- 平均学分绩点 --></a>（GPA）：\n" +
            "<font size=\"2px\" style=\"color: red;\">\n    \n    2.66\n</font>\n</font>&nbsp;\n" +
            "<font size=\"2px\"> 计划总课程<!-- 计划总课程 -->&nbsp;106&nbsp;\n 门<!-- 门 --> 通过<!-- 通过 -->&nbsp;30&nbsp;\n" +
            " 门<!-- 门 -->，<font size=\"2px\" style=\"color: red;\">未通过<!-- 未通过 -->\n &nbsp;0&nbsp;门&nbsp;<!-- 门 --></font>；未修<!-- 未修 -->&nbsp;62&nbsp;\n 门<!-- 门 -->；</font>\n" +
            "<font size=\"2px\" style=\"color: blue;\">在读&nbsp;14&nbsp;\n 门<!-- 门 -->！</font></div>";

    @Test
    public void parsesAllSummaryFields() {
        JwxtAcademicParser.Summary s = JwxtAcademicParser.parse(SAMPLE);
        assertEquals("某同学", s.name);
        assertEquals("2026-12-04 21:12:22", s.statTime);
        assertEquals("2.66", s.gpa);
        assertEquals(106, s.totalCourses);
        assertEquals(30, s.passed);
        assertEquals(0, s.failed);
        assertEquals(62, s.notTaken);
        assertEquals(14, s.reading);
        assertTrue(s.hasAny());
    }

    @Test
    public void missingDataYieldsUnknownNotZero() {
        // 关键：取不到必须是 -1（未知），不能默认 0，否则会和「真的 0 门」混淆
        JwxtAcademicParser.Summary s = JwxtAcademicParser.parse("<html><body>无摘要</body></html>");
        assertNull(s.gpa);
        assertEquals(-1, s.totalCourses);
        assertEquals(-1, s.passed);
        assertEquals(-1, s.failed);
        assertEquals(-1, s.notTaken);
        assertEquals(-1, s.reading);
        assertTrue(!s.hasAny());
    }

    @Test
    public void handlesNullAndEmpty() {
        assertEquals(-1, JwxtAcademicParser.parse(null).totalCourses);
        assertEquals(-1, JwxtAcademicParser.parse("").passed);
    }

    @Test
    public void toleratesHalfwidthColon() {
        String alt = "平均学分绩点（GPA）: <font>3.12</font> 计划总课程 8 门 通过 8 门";
        JwxtAcademicParser.Summary s = JwxtAcademicParser.parse(alt);
        assertEquals("3.12", s.gpa);
        assertEquals(8, s.totalCourses);
        assertEquals(8, s.passed);
    }
}
