package cn.ztu.campus.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 成绩概览卡「有数据 / 无数据」区分：钉死「无记录不报 0.0」这条铁律。
 *
 * <p>回归点：1.9.15 之前学期无成绩时概览卡照常渲染，加权平均分 / GPA / 学分全是 0.0，
 * 看上去像一个真的 0 分学期，与页面其余「暂无」文案自相矛盾。</p>
 */
public class GradeSummaryPolicyTest {

    @Test
    public void noRecordsIsNotZero() {
        assertFalse(GradeSummaryPolicy.hasRecords(0));
        // 没记录时标题不能叫「学业概览」，那暗示已有统计结果。
        assertEquals("本学期暂无成绩", GradeSummaryPolicy.title(false));
        assertTrue(GradeSummaryPolicy.caption(0, 0).contains("还没有成绩记录"));
    }

    @Test
    public void withRecordsUsesOverviewTitle() {
        assertTrue(GradeSummaryPolicy.hasRecords(1));
        assertEquals("本学期学业概览", GradeSummaryPolicy.title(true));
        assertEquals("有数值成绩时不需要额外说明", "", GradeSummaryPolicy.caption(3, 3));
    }

    @Test
    public void allGradeOnlySemesterExplainsMissingAverage() {
        // 全是等级制（优/良/合格）：加权平均分算不出来，但确实有记录。
        assertTrue(GradeSummaryPolicy.hasRecords(4));
        assertFalse(GradeSummaryPolicy.computable(0));
        String caption = GradeSummaryPolicy.caption(4, 0);
        assertTrue("必须说明为什么没有平均分", caption.contains("等级制"));
        assertEquals("不可计算时显示占位符而不是 0.0",
                GradeSummaryPolicy.PLACEHOLDER, GradeSummaryPolicy.metric(false, "0.0"));
    }

    @Test
    public void computableMetricPassesThrough() {
        assertTrue(GradeSummaryPolicy.computable(12));
        assertEquals("87.5", GradeSummaryPolicy.metric(true, "87.5"));
        assertEquals("3.42", GradeSummaryPolicy.metric(true, "3.42"));
    }

    @Test
    public void placeholderIsNotNumericText() {
        // 占位符不能是 0 / 0.0 / --，否则仍会被读成数值或「无意义」。
        assertFalse(GradeSummaryPolicy.PLACEHOLDER.matches(".*\\d.*"));
        assertEquals("—", GradeSummaryPolicy.PLACEHOLDER);
    }

    @Test
    public void passCaptionHidesZeroOverZero() {
        // 没记录时不显示「已通过 0/0 门」。
        assertEquals("2026-2027学年 秋季学期",
                GradeSummaryPolicy.passCaption("2026-2027学年 秋季学期", 0, 0, 0));
        assertEquals("2026-2027学年 秋季学期 · 已通过 19/21 门 · 2 门等级制",
                GradeSummaryPolicy.passCaption("2026-2027学年 秋季学期", 19, 21, 19));
        assertEquals("2026-2027学年 秋季学期 · 已通过 3/3 门",
                GradeSummaryPolicy.passCaption("2026-2027学年 秋季学期", 3, 3, 3));
    }
}
