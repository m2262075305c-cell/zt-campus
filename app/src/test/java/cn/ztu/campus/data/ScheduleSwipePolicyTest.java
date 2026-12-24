package cn.ztu.campus.data;

import org.junit.Test;
import static org.junit.Assert.*;

public class ScheduleSwipePolicyTest {

    @Test
    public void decideAxisDistinguishesTapHorizontalAndVertical() {
        assertEquals(ScheduleSwipePolicy.AXIS_NONE, ScheduleSwipePolicy.decideAxis(6f, 4f, 12f));
        assertEquals(ScheduleSwipePolicy.AXIS_HORIZONTAL, ScheduleSwipePolicy.decideAxis(28f, 10f, 12f));
        assertEquals(ScheduleSwipePolicy.AXIS_HORIZONTAL, ScheduleSwipePolicy.decideAxis(-30f, -15f, 12f));
        assertEquals(ScheduleSwipePolicy.AXIS_VERTICAL, ScheduleSwipePolicy.decideAxis(14f, 22f, 12f));
        assertEquals(ScheduleSwipePolicy.AXIS_VERTICAL, ScheduleSwipePolicy.decideAxis(18f, 18f, 12f));
    }

    @Test
    public void shouldInterceptOnlyWhenAtTargetEdge() {
        // 5 天模式或宽屏：左右都不可继续滚，双向都能拦截翻周
        assertTrue(ScheduleSwipePolicy.shouldInterceptHorizontal(20f, false, false));
        assertTrue(ScheduleSwipePolicy.shouldInterceptHorizontal(-20f, false, false));
        // 7 天模式停在最左端：向右拖拦截（上一周），向左拖让给 HorizontalScrollView 看周六日
        assertTrue(ScheduleSwipePolicy.shouldInterceptHorizontal(20f, false, true));
        assertFalse(ScheduleSwipePolicy.shouldInterceptHorizontal(-20f, false, true));
        // 7 天模式滑到最右端：向左拖拦截（下一周），向右拖让给 HorizontalScrollView 滑回周一
        assertFalse(ScheduleSwipePolicy.shouldInterceptHorizontal(20f, true, false));
        assertTrue(ScheduleSwipePolicy.shouldInterceptHorizontal(-20f, true, false));
        // 停在中间：不拦截
        assertFalse(ScheduleSwipePolicy.shouldInterceptHorizontal(20f, true, true));
        assertFalse(ScheduleSwipePolicy.shouldInterceptHorizontal(-20f, true, true));
    }

    @Test
    public void dragOffsetAppliesRubberBandAndClamps() {
        assertEquals(35f, ScheduleSwipePolicy.dragOffset(100f, false, true, 64f), 0.01f);
        assertEquals(64f, ScheduleSwipePolicy.dragOffset(400f, false, true, 64f), 0.01f);
        assertEquals(-64f, ScheduleSwipePolicy.dragOffset(-400f, true, false, 64f), 0.01f);
        assertEquals(0f, ScheduleSwipePolicy.dragOffset(-100f, false, true, 64f), 0.01f);
    }

    @Test
    public void decideWeekDeltaSupportsDistanceAndFling() {
        // 距离达到阈值
        assertEquals(-1, ScheduleSwipePolicy.decideWeekDelta(90f, 50f, true, false, 80f, 400f));
        assertEquals(1, ScheduleSwipePolicy.decideWeekDelta(-90f, -50f, false, true, 80f, 400f));
        // 快速轻扫（距离超过 35% 且速度够快）
        assertEquals(-1, ScheduleSwipePolicy.decideWeekDelta(35f, 600f, true, false, 80f, 400f));
        assertEquals(1, ScheduleSwipePolicy.decideWeekDelta(-35f, -600f, false, true, 80f, 400f));
        // 距离与速度都不足：回弹
        assertEquals(0, ScheduleSwipePolicy.decideWeekDelta(30f, 200f, true, false, 80f, 400f));
        // 不在边界：不翻周
        assertEquals(0, ScheduleSwipePolicy.decideWeekDelta(120f, 800f, false, false, 80f, 400f));
    }

    @Test
    public void boundaryBlockedChecksFirstAndLastWeek() {
        assertTrue(ScheduleSwipePolicy.isBoundaryBlocked(1, -1, 20));
        assertFalse(ScheduleSwipePolicy.isBoundaryBlocked(2, -1, 20));
        assertTrue(ScheduleSwipePolicy.isBoundaryBlocked(20, 1, 20));
        assertFalse(ScheduleSwipePolicy.isBoundaryBlocked(19, 1, 20));
    }
}
