package cn.ztu.campus.data;

import org.junit.Test;

import cn.ztu.campus.ui.LiquidGlassPhysics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class LiquidGlassPhysicsTest {
    private static final float EPSILON = 0.0001f;

    @Test public void clampKeepsShaderInputInUnitRange() {
        assertEquals(0f, LiquidGlassPhysics.clamp01(-1f), EPSILON);
        assertEquals(0.35f, LiquidGlassPhysics.clamp01(0.35f), EPSILON);
        assertEquals(1f, LiquidGlassPhysics.clamp01(2f), EPSILON);
    }

    @Test public void smoothStepHasStableEndpoints() {
        assertEquals(0f, LiquidGlassPhysics.smoothStep(0f, 1f, -1f), EPSILON);
        assertEquals(0.5f, LiquidGlassPhysics.smoothStep(0f, 1f, 0.5f), EPSILON);
        assertEquals(1f, LiquidGlassPhysics.smoothStep(0f, 1f, 2f), EPSILON);
    }

    @Test public void smoothStepSupportsReversedEdges() {
        assertEquals(0f, LiquidGlassPhysics.smoothStep(0.8f, 0f, 0.8f), EPSILON);
        assertEquals(1f, LiquidGlassPhysics.smoothStep(0.8f, 0f, 0f), EPSILON);
    }

    @Test public void zeroSizeHasNoRefractionBand() {
        assertEquals(0f, LiquidGlassPhysics.edgeWidth(0f, 100f, 20f, 2f), EPSILON);
    }

    @Test public void edgeBandNeverConsumesCenter() {
        float edge = LiquidGlassPhysics.edgeWidth(300f, 120f, 36f, 3f);
        assertTrue(edge > 0f);
        assertTrue(edge <= 120f * 0.22f);
    }

    @Test public void smallControlsRemainReadable() {
        float edge = LiquidGlassPhysics.edgeWidth(48f, 32f, 16f, 4f);
        assertEquals(32f * 0.14f, edge, EPSILON);
    }

    @Test public void pressFeedbackReturnsToRestingScale() {
        assertEquals(0.96f, LiquidGlassPhysics.pressScale(true), EPSILON);
        assertEquals(1f, LiquidGlassPhysics.pressScale(false), EPSILON);
    }
}
