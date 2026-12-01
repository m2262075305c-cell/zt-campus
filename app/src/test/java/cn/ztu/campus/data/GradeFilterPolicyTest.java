package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** 成绩页年级过滤在身份/学期变化时清空，并在 UI 明示（B-5）。 */
public class GradeFilterPolicyTest {

    @Test
    public void 身份或学期任一变化都要重置() {
        String c1 = GradeFilterPolicy.context("202500000001", "教务", true, "2026-2027-1");
        String c2 = GradeFilterPolicy.context("202500000001", "教务", true, "2025-2026-1");
        String c3 = GradeFilterPolicy.context("202500000001", "教务", false, "2026-2027-1");
        String c4 = GradeFilterPolicy.context("202500000001", "移动平台", true, "2026-2027-1");

        assertTrue(GradeFilterPolicy.shouldReset(c1, c2, "2026"));  // 切学期
        assertTrue(GradeFilterPolicy.shouldReset(c1, c3, "2026"));  // 教务会话失效
        assertTrue(GradeFilterPolicy.shouldReset(c1, c4, "2026"));  // 身份来源变化
        assertFalse(GradeFilterPolicy.shouldReset(c1, c1, "2026")); // 上下文没变保留
    }

    @Test
    public void 没有过滤时永远不重置() {
        assertFalse(GradeFilterPolicy.shouldReset("a", "b", ""));
        assertFalse(GradeFilterPolicy.shouldReset("a", "b", null));
    }

    @Test
    public void UI说明带年级名并在无过滤时返回空串() {
        assertEquals("已按「大一」筛选 · 选「全部」清除",
                GradeFilterPolicy.caption("大一", "2026"));
        assertEquals("已按「2026」筛选 · 选「全部」清除",
                GradeFilterPolicy.caption("", "2026"));
        assertEquals("", GradeFilterPolicy.caption("大一", ""));
    }

    @Test
    public void 上下文参数为空时按空串处理不抛异常() {
        String c = GradeFilterPolicy.context(null, null, false, null);
        assertFalse(c.isEmpty());
        assertFalse(GradeFilterPolicy.shouldReset(c, c, "2026"));
    }
}
