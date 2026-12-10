package cn.ztu.campus.ui;

/**
 * 折射玻璃的无平台计算，便于 JVM 验证边界与按压反馈。
 * 视觉规则参考 liquid-glass-react（MIT），实现为独立 Java 代码。
 */
public final class LiquidGlassPhysics {
    private LiquidGlassPhysics() { }

    public static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    /** 与参考项目 shader 相同的 smoothstep 曲线。 */
    public static float smoothStep(float from, float to, float value) {
        if (from == to) return value < from ? 0f : 1f;
        float t = clamp01((value - from) / (to - from));
        return t * t * (3f - 2f * t);
    }

    /** 只有边缘发生形变，中心保持清晰；小控件不会因边缘过厚而糊成一片。 */
    public static float edgeWidth(float width, float height, float radius, float strokeWidth) {
        float shortest = Math.max(0f, Math.min(width, height));
        if (shortest == 0f) return 0f;
        float desired = Math.max(Math.max(1f, strokeWidth) * 2f,
                Math.min(Math.max(0f, radius) * 0.16f, shortest * 0.055f));
        return Math.min(desired, shortest * 0.14f);
    }

    /** 与参考项目 active scale(0.96) 一致。 */
    public static float pressScale(boolean pressed) {
        return pressed ? 0.96f : 1f;
    }
}
