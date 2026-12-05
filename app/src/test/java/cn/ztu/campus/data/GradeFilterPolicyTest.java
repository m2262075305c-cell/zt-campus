package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

/** 成绩页个人年级映射与筛选生命周期。 */
public class GradeFilterPolicyTest {

    @Test
    public void 身份或入学年级变化才重置_切学期保留() {
        String c1 = GradeFilterPolicy.context("202500000001", "教务", true, "2026");
        String c2 = GradeFilterPolicy.context("202500000001", "教务", true, "2025");
        String c3 = GradeFilterPolicy.context("202500000001", "教务", false, "2025");
        String c4 = GradeFilterPolicy.context("202500000001", "移动平台", true, "2025");

        assertTrue(GradeFilterPolicy.shouldReset(c2, c1, "2026"));  // 入学年级变化
        assertTrue(GradeFilterPolicy.shouldReset(c2, c3, "2026"));  // 教务会话失效
        assertTrue(GradeFilterPolicy.shouldReset(c2, c4, "2026"));  // 身份来源变化
        assertFalse(GradeFilterPolicy.shouldReset(c2, c2, "2026")); // 切学期时上下文不变
    }

    @Test
    public void 没有过滤时永远不重置() {
        assertFalse(GradeFilterPolicy.shouldReset("a", "b", ""));
        assertFalse(GradeFilterPolicy.shouldReset("a", "b", null));
    }

    @Test
    public void UI说明带年级名并在无过滤时返回空串() {
        assertEquals("已按「大一（2025-2026）」筛选 · 选「全部」清除",
                GradeFilterPolicy.caption("大一", "2025"));
        assertEquals("已按「2026（2026-2027）」筛选 · 选「全部」清除",
                GradeFilterPolicy.caption("", "2026"));
        assertEquals("", GradeFilterPolicy.caption("大一", ""));
    }

    @Test
    public void 上下文参数为空时按空串处理不抛异常() {
        String c = GradeFilterPolicy.context(null, null, false, null);
        assertFalse(c.isEmpty());
        assertFalse(GradeFilterPolicy.shouldReset(c, c, "2026"));
    }

    @Test
    public void 按本人入学年级映射而不是全校当前年级() {
        List<String> semesters = Arrays.asList(
                "2026-2027-1", "2025-2026-2", "2025-2026-1");
        List<String[]> years = GradeFilterPolicy.personalGradeYears(semesters, "2025");
        assertEquals(2, years.size());
        assertEquals("大一", years.get(0)[0]);
        assertEquals("2025", years.get(0)[1]);
        assertEquals("大二", years.get(1)[0]);
        assertEquals("2026", years.get(1)[1]);
    }

    @Test
    public void 学期去重排序且忽略入学前和异常格式() {
        List<String> yearsInput = Arrays.asList(
                "2027-2028-1", "2026-2027-2", "2026-2027-1",
                "2024-2025-1", "2026-2028-1", "bad", null);
        List<String[]> years = GradeFilterPolicy.personalGradeYears(yearsInput, "2025");
        assertEquals(2, years.size());
        assertEquals("大二", years.get(0)[0]);
        assertEquals("大三", years.get(1)[0]);
    }

    @Test
    public void 缺真实入学年级时不猜年级() {
        assertTrue(GradeFilterPolicy.personalGradeYears(
                Collections.singletonList("2026-2027-1"), "").isEmpty());
        assertTrue(GradeFilterPolicy.personalGradeYears(
                Collections.singletonList("2026-2027-1"), null).isEmpty());
    }
}
