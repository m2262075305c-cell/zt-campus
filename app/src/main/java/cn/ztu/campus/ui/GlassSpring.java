package cn.ztu.campus.ui;

/**
 * 阻尼弹簧物理模型（纯 JVM，无 Android 依赖，便于单元测试）。
 *
 * 移植自 LiquidGlass-Vue 组件的弹簧交互语义：开关滑块、按压回弹、
 * 标签指示器滑动都使用同一套弹簧，保证手感一致。
 * 采用半隐式欧拉积分，帧率无关，欠阻尼时自然产生过冲（回弹）。
 */
public final class GlassSpring {
    /** 弹簧刚度：越大响应越快。 */
    public final float stiffness;
    /** 阻尼系数：越小过冲越明显。 */
    public final float damping;
    public float position;
    public float velocity;

    public GlassSpring(float stiffness, float damping) {
        this.stiffness = Math.max(1f, stiffness);
        this.damping = Math.max(0f, damping);
    }

    /** 组件库默认手感：轻微过冲，约 300ms 收敛。 */
    public static GlassSpring standard() {
        return new GlassSpring(340f, 22f);
    }

    /** 临界阻尼：快速到位但不过冲（指示器滑动用）。 */
    public static GlassSpring criticallyDamped() {
        return new GlassSpring(300f, 2f * (float) Math.sqrt(300f));
    }

    /** 单步积分；dt 超过 64ms 会被钳制，避免跳帧导致数值爆炸。 */
    public void step(float target, float dtSeconds) {
        if (dtSeconds <= 0f) return;
        float dt = Math.min(dtSeconds, 0.064f);
        // 阻尼走半隐式（除以 1+c·dt）：显式阻尼在 c·dt>1 时速度会翻号发散
        float nextVelocity = (velocity - stiffness * (position - target) * dt) / (1f + damping * dt);
        position += nextVelocity * dt;
        velocity = nextVelocity;
    }

    /** 是否已停在目标附近（动画可结束）。 */
    public boolean atRest(float target) {
        return Math.abs(position - target) < 0.0015f && Math.abs(velocity) < 0.01f;
    }

    /** 阻尼比：<1 欠阻尼（会过冲），=1 临界，>1 过阻尼。 */
    public float dampingRatio() {
        return (float) (damping / (2f * Math.sqrt(stiffness)));
    }

    public void snapTo(float value) {
        position = value;
        velocity = 0f;
    }
}
