package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

/** 2026-12-04 真实教务响应的脱敏结构样本。 */
public class JwxtNativeParsersTest {
    @Test
    public void evaluationUsesRealFieldsAndTotal() {
        String json = "{\"totalResult\":16,\"items\":["
                + "{\"kcmc\":\"线性代数\",\"jzgmc\":\"某教师\",\"tjztmc\":\"未评\","
                + "\"jxbmc\":\"教学班01\",\"xsmc\":\"理论\",\"jgmc\":\"某学院\","
                + "\"sksj\":\"星期四第12-13节{1-16周}\"}]}";
        JwxtGridParser.Table table = JwxtFeatureParser.parse("N401605", json);
        assertTrue(table.valid);
        assertEquals(16, table.total);
        assertEquals(1, table.rows.size());
        assertEquals("线性代数", table.rows.get(0).get("kcmc"));
        assertEquals("未评", table.rows.get(0).get("tjztmc"));
        assertEquals("", table.rows.get(0).get("bfzpf"));
    }

    @Test
    public void freeRoomUsesRealFields() {
        String json = "{\"totalResult\":\"450\",\"items\":[{\"cdmc\":\"美术实训室\","
                + "\"cdbh\":\"6-404-1\",\"xqmc\":\"新校区\",\"jxlmc\":\"韶华楼\","
                + "\"lch\":\"40401\",\"cdlbmc\":\"普通教室\",\"zws\":\"60\","
                + "\"kszws1\":\"60\",\"sfkpk\":\"是\"}]}";
        JwxtGridParser.Table table = JwxtFeatureParser.parse("N2155", json);
        assertTrue(table.valid);
        assertEquals(450, table.total);
        assertEquals("韶华楼", table.rows.get(0).get("jxlmc"));
        assertEquals("60", table.rows.get(0).get("zws"));
    }

    @Test
    public void retakeAndRosterHaveDistinctColumns() {
        String json = "{\"totalResult\":613,\"items\":[{\"kcmc\":\"文学概论(一)\","
                + "\"kch\":\"A01\",\"cxxnmc\":\"2026-2027\",\"cxxqmc\":\"1\","
                + "\"xf\":\"2.0\",\"kkbmmc\":\"人文学院\",\"kclbmc\":\"必修课\",\"cxzt\":\"空\"}]}";
        JwxtGridParser.Table retake = JwxtFeatureParser.parse("N255720", json);
        assertEquals(613, retake.total);
        assertEquals("2.0", retake.rows.get(0).get("xf"));

        JwxtGridParser.Table roster = JwxtFeatureParser.parse("N255010",
                "{\"totalResult\":0,\"items\":[]}");
        assertTrue(roster.valid);
        assertEquals(0, roster.total);
        assertTrue(roster.rows.isEmpty());
    }

    @Test
    public void calendarSupportsEmptyAndDetailedRows() {
        assertTrue(JwxtFeatureParser.parse("N155015",
                "{\"totalResult\":0,\"items\":[]}").valid);
        JwxtGridParser.Table table = JwxtFeatureParser.parse("N155015",
                "{\"items\":[{\"kcmc\":\"课程\",\"jxbmc\":\"教学班\",\"jsxm\":\"教师\","
                        + "\"lrztmc\":\"已录入\",\"qsz\":\"1\",\"zzz\":\"16\",\"zxs\":\"32\"}]}");
        assertTrue(table.valid);
        assertEquals(-1, table.total);
        assertEquals("16", table.rows.get(0).get("zzz"));
    }

    @Test
    public void errorPageIsNotAnEmptyResult() {
        JwxtGridParser.Table table = JwxtFeatureParser.parse("N2155",
                "<html><head><title>错误提示</title></head></html>");
        assertFalse(table.valid);
        assertEquals(-1, table.total);
        assertTrue(table.error.length() > 0);
    }

    @Test
    public void stateMessagesComeFromRenderedBody() {
        assertEquals("没有个人培养方案", JwxtStateParser.parseMessage(
                "<html><body><div class='alert'>没有个人培养方案！</div></body></html>"));
        assertEquals("当前不属于选课阶段，如有需要，请与管理员联系",
                JwxtStateParser.parseMessage("<script>bad()</script><p>对不起，当前不属于选课阶段，"
                        + "如有需要，请与管理员联系！</p>"));
        assertEquals("", JwxtStateParser.parseMessage(null));
    }

    @Test
    public void formParserKeepsValuesSelectionAndEntities() {
        List<JwxtFormParser.Select> selects = JwxtFormParser.parseSelects(
                "<select id='xnm'><option value='2026' selected>2026-2027</option>"
                        + "<option value='2025'>2025-2026</option></select>"
                        + "<select id='xqh_id'><option value=''>全部</option>"
                        + "<option value='3'>新校区&amp;校本部</option></select>");
        assertEquals(2, selects.size());
        assertEquals("2026", JwxtFormParser.find(selects, "xnm").selectedValue());
        assertEquals("新校区&校本部",
                JwxtFormParser.find(selects, "xqh_id").options.get(1).label);
        assertEquals("", JwxtFormParser.find(selects, "xqh_id").options.get(0).value);
        assertEquals(0, JwxtFormParser.find(selects, "xqh_id").selectedIndex());
    }

    @Test
    public void warningParsesNodesCoursesAndStatuses() {
        String json = "[{\"xfyqjdmc\":\"学科基础课\",\"yqzdxf\":\"29\",\"kcList\":["
                + "{\"kch\":\"A\",\"kcmc\":\"已通过\",\"xf\":\"3\",\"yxxf\":\"3\","
                + "\"bfzcj\":\"80\",\"cj\":\"80\",\"xnmc\":\"2025-2026\",\"xqmc\":\"1\"},"
                + "{\"kch\":\"B\",\"kcmc\":\"未修\",\"xf\":\"2\",\"yxxf\":\"0\"}]}]";
        JwxtWarningParser.Result result = JwxtWarningParser.parse(json);
        assertTrue(result.valid);
        assertEquals(1, result.nodes.size());
        assertEquals("29", result.nodes.get(0).requiredCredit);
        assertEquals(Double.valueOf(3), result.nodes.get(0).earnedCredit);
        assertEquals("通过", result.nodes.get(0).courses.get(0).status);
        assertEquals("未选", result.nodes.get(0).courses.get(1).status);
    }

    @Test
    public void warningMissingCourseArrayIsUnknownNotZero() {
        JwxtWarningParser.Result result = JwxtWarningParser.parse(
                "[{\"xfyqjdmc\":\"专业拓展课\",\"yqzdxf\":\"18\"}]");
        assertTrue(result.valid);
        assertNull(result.nodes.get(0).earnedCredit);
        assertFalse(JwxtWarningParser.parse("错误页").valid);
    }

    @Test
    public void freeRoomSectionsComeFromSchoolDictionary() {
        List<JwxtFormParser.Option> options = JwxtFeatureParser.parseSections(
                "{\"jcList\":[{\"JCMC\":1,\"RSDMC\":\"上午\",\"SJD\":\"08:00-08:45\"},"
                        + "{\"JCMC\":2,\"RSDMC\":\"上午\",\"SJD\":\"08:55-09:40\"}]}");
        assertEquals(2, options.size());
        assertEquals("1", options.get(0).value);
        assertEquals("第1节 · 上午 08:00-08:45", options.get(0).label);
        assertTrue(JwxtFeatureParser.parseSections("错误页").isEmpty());
    }

    @Test
    public void rosterNoticeIsPreserved() {
        assertEquals("注：【2026-2027学年2学期】选课名单查询未开放！",
                JwxtStateParser.parseNotice("<p>注：【2026-2027学年2学期】选课名单查询未开放！</p>"));
        assertEquals("", JwxtStateParser.parseNotice("<p>正常查询</p>"));
    }
}
