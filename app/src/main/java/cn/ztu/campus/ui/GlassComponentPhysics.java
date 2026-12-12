package cn.ztu.campus.ui;

/** 玻璃组件的纯计算逻辑（无 Android 依赖，JVM 可测）。 */
public final class GlassComponentPhysics {
    private GlassComponentPhysics() { }

    /** 底部导航透镜指示器的位置和尺寸。[left, top, width, height] */
    public static float[] lensRect(float barWidth, float barHeight, int tabCount,
                                   float position, float insetPx) {
        if (tabCount <= 0 || barWidth <= 0 || barHeight <= 0) return new float[4];
        float tabWidth = barWidth / tabCount;
        float clamped = Math.max(0f, Math.min(tabCount - 1f, position));
        float centerX = (clamped + 0.5f) * tabWidth;
        float w = tabWidth - insetPx * 2f;
        float h = barHeight - insetPx * 2f;
        return new float[]{centerX - w / 2f, insetPx, w, h};
    }

    /** 扫幕波面前沿 x 坐标。progress 0→1 扫过整个屏幕（含波宽余量）。 */
    public static float sweepFrontX(float progress, float width, float waveWidth) {
        float p = LiquidGlassPhysics.clamp01(progress);
        return -waveWidth + p * (width + waveWidth * 2f);
    }

    /** 波面在 y 处的 x 偏移（正弦波）。 */
    public static float waveOffset(float y, float height, float amplitude, int waves) {
        if (height <= 0) return 0f;
        return amplitude * (float) Math.sin(y / height * Math.PI * waves);
    }

    /** 扫幕覆盖判定：波面是否完全遮住屏幕。 */
    public static boolean sweepCovers(float frontX, float width, float waveWidth) {
        return frontX - waveWidth >= width;
    }

    /** 滑动确认：滑块位置是否超过确认阈值。 */
    public static boolean slideConfirmed(float thumbPosition, float threshold) {
        return thumbPosition >= Math.max(0.5f, Math.min(1f, threshold));
    }

    /** 徽标文字滚动偏移（0..1 循环）。 */
    public static float badgeScroll(float elapsedMs, float cyclesPerSecond) {
        if (cyclesPerSecond <= 0) return 0f;
        float cycle = elapsedMs / 1000f * cyclesPerSecond;
        return cycle - (float) Math.floor(cycle);
    }

    /** 滑杆值映射：像素位置 → 值。 */
    public static float sliderValue(float thumbX, float trackLeft, float trackWidth,
                                    float min, float max) {
        if (trackWidth <= 0) return min;
        float t = LiquidGlassPhysics.clamp01((thumbX - trackLeft) / trackWidth);
        return min + t * (max - min);
    }

    /** 滑杆值映射：值 → 像素位置比例。 */
    public static float sliderRatio(float value, float min, float max) {
        if (max <= min) return 0f;
        return LiquidGlassPhysics.clamp01((value - min) / (max - min));
    }
}
