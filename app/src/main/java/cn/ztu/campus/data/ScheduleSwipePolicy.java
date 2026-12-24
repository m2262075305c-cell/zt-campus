package cn.ztu.campus.data;

/**
 * 课表横向手势翻周策略（纯逻辑，不依赖 Android Touch API，供单元测试直接验证）。
 *
 * <p>核心原则：
 * <ul>
 *   <li>明确区分横向与纵向手势，避免纵向滚动课表或点击课程块时误翻周。</li>
 *   <li>网格可横向滚动时（例如窄屏 7 天模式），优先把滚动交还给网格；
 *       只有触及左边界还往右滑、或触及右边界还往左滑，才触发翻周。</li>
 *   <li>5 天模式或宽屏下左右边界同时满足，任意方向一次轻扫即可翻周。</li>
 * </ul>
 */
public final class ScheduleSwipePolicy {
    public static final int AXIS_NONE = 0;
    public static final int AXIS_HORIZONTAL = 1;
    public static final int AXIS_VERTICAL = 2;

    private ScheduleSwipePolicy() { }

    /** 判定当前滑动锁定轴向：横向位移明显大于纵向且超过 touchSlop 时才锁横向。 */
    public static int decideAxis(float dx, float dy, float touchSlop) {
        float ax = Math.abs(dx);
        float ay = Math.abs(dy);
        float slop = Math.max(1f, touchSlop);
        if (ax <= slop && ay <= slop) return AXIS_NONE;
        if (ax > slop && ax > ay * 1.25f) return AXIS_HORIZONTAL;
        if (ay > slop && ay >= ax) return AXIS_VERTICAL;
        return AXIS_NONE;
    }

    /**
     * 在锁定横向后，判断是否应当拦截手势用于翻周：
     * 手指向右拖（dx &gt; 0，想看上一周）需已在左边界（!canScrollLeft）；
     * 手指向左拖（dx &lt; 0，想看下一周）需已在右边界（!canScrollRight）。
     */
    public static boolean shouldInterceptHorizontal(float dx, boolean canScrollLeft, boolean canScrollRight) {
        if (dx > 0f) return !canScrollLeft;
        if (dx < 0f) return !canScrollRight;
        return false;
    }

    /** 跟手阻尼位移：只在不允许继续横向滚动的方向上给出轻柔弹性偏移。 */
    public static float dragOffset(float dx, boolean canScrollLeft, boolean canScrollRight, float maxDragPx) {
        if (maxDragPx <= 0f) return 0f;
        if (dx > 0f && !canScrollLeft) {
            return Math.min(maxDragPx, dx * 0.35f);
        }
        if (dx < 0f && !canScrollRight) {
            return Math.max(-maxDragPx, dx * 0.35f);
        }
        return 0f;
    }

    /**
     * 松手判定翻周方向：
     * <ul>
     *   <li>返回 -1：上一周（手指向右滑）</li>
     *   <li>返回 +1：下一周（手指向左滑）</li>
     *   <li>返回 0：回弹不翻周</li>
     * </ul>
     */
    public static int decideWeekDelta(float dx, float velocityX,
                                      boolean atLeftEdge, boolean atRightEdge,
                                      float thresholdPx, float minFlingVelocity) {
        float threshold = Math.max(1f, thresholdPx);
        float minFling = Math.max(1f, minFlingVelocity);
        if (atLeftEdge && (dx >= threshold || (dx > threshold * 0.35f && velocityX >= minFling))) {
            return -1;
        }
        if (atRightEdge && (dx <= -threshold || (dx < -threshold * 0.35f && velocityX <= -minFling))) {
            return 1;
        }
        return 0;
    }

    /** 目标周是否越界（第 1 周再往左、或最后一周再往右）。 */
    public static boolean isBoundaryBlocked(int currentWeek, int delta, int maxWeeks) {
        int limit = Math.max(1, maxWeeks);
        if (delta < 0) return currentWeek <= 1;
        if (delta > 0) return currentWeek >= limit;
        return false;
    }
}
