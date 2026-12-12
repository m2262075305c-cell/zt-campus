package cn.ztu.campus.data;

import cn.ztu.campus.ui.GlassComponentPhysics;
import org.junit.Test;
import static org.junit.Assert.*;

public class GlassComponentPhysicsTest {

    @Test
    public void lensRectCentersOnTab() {
        float[] r = GlassComponentPhysics.lensRect(500f, 60f, 5, 2f, 4f);
        // 第 3 个 tab 中心 = 250, 透镜宽 = 100-8=92
        assertEquals(250f - 46f, r[0], 0.1f);
        assertEquals(4f, r[1], 0.1f);
        assertEquals(92f, r[2], 0.1f);
        assertEquals(52f, r[3], 0.1f);
    }

    @Test
    public void lensRectClampsPosition() {
        float[] first = GlassComponentPhysics.lensRect(500f, 60f, 5, -1f, 4f);
        float[] last = GlassComponentPhysics.lensRect(500f, 60f, 5, 99f, 4f);
        assertTrue(first[0] >= 0);
        assertTrue(last[0] + last[2] <= 500f);
    }

    @Test
    public void lensRectEdgeCases() {
        assertEquals(4, GlassComponentPhysics.lensRect(0, 60, 5, 0, 4).length);
        assertEquals(4, GlassComponentPhysics.lensRect(500, 60, 0, 0, 4).length);
    }

    @Test
    public void sweepFrontXSweepsAcross() {
        float start = GlassComponentPhysics.sweepFrontX(0f, 1080f, 100f);
        float end = GlassComponentPhysics.sweepFrontX(1f, 1080f, 100f);
        assertTrue(start < 0);
        assertTrue(end > 1080f);
    }

    @Test
    public void waveOffsetIsSinusoidal() {
        // sin(0.5π * 3) = sin(1.5π) = -1 → 满幅
        float mid = GlassComponentPhysics.waveOffset(500f, 1000f, 30f, 3);
        assertEquals(-30f, mid, 0.1f);
        // sin(0) = 0
        float zero = GlassComponentPhysics.waveOffset(0f, 1000f, 30f, 3);
        assertEquals(0f, zero, 0.001f);
        // 任意点不超过振幅
        float any = GlassComponentPhysics.waveOffset(333f, 1000f, 30f, 3);
        assertTrue(Math.abs(any) <= 30f);
    }

    @Test
    public void sweepCoversDetectsFullCover() {
        assertTrue(GlassComponentPhysics.sweepCovers(1200f, 1080f, 100f));
        assertFalse(GlassComponentPhysics.sweepCovers(500f, 1080f, 100f));
    }

    @Test
    public void slideConfirmedRespectsThreshold() {
        assertTrue(GlassComponentPhysics.slideConfirmed(0.85f, 0.8f));
        assertFalse(GlassComponentPhysics.slideConfirmed(0.7f, 0.8f));
        // 阈值本身被钳制到 0.5..1
        assertTrue(GlassComponentPhysics.slideConfirmed(0.6f, 0.1f));
    }

    @Test
    public void badgeScrollLoops() {
        float t0 = GlassComponentPhysics.badgeScroll(0f, 0.4f);
        float t1 = GlassComponentPhysics.badgeScroll(2500f, 0.4f); // 1 整周期
        assertEquals(0f, t0, 0.001f);
        assertEquals(0f, t1, 0.01f);
        float half = GlassComponentPhysics.badgeScroll(1250f, 0.4f);
        assertEquals(0.5f, half, 0.01f);
    }

    @Test
    public void sliderValueMapsCorrectly() {
        assertEquals(50f, GlassComponentPhysics.sliderValue(50f, 0f, 100f, 0f, 100f), 0.1f);
        assertEquals(0f, GlassComponentPhysics.sliderValue(0f, 0f, 100f, 0f, 100f), 0.1f);
        assertEquals(100f, GlassComponentPhysics.sliderValue(100f, 0f, 100f, 0f, 100f), 0.1f);
    }

    @Test
    public void sliderRatioClamps() {
        assertEquals(0.5f, GlassComponentPhysics.sliderRatio(50f, 0f, 100f), 0.01f);
        assertEquals(0f, GlassComponentPhysics.sliderRatio(-10f, 0f, 100f), 0.01f);
        assertEquals(1f, GlassComponentPhysics.sliderRatio(200f, 0f, 100f), 0.01f);
    }
}
