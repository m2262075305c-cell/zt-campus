package cn.ztu.campus.data;

import cn.ztu.campus.ui.GlassSpring;
import org.junit.Test;
import static org.junit.Assert.*;

/** GlassSpring 弹簧物理：收敛、过冲与钳制行为。 */
public class GlassSpringTest {

    private static float[] simulate(GlassSpring spring, float target, float seconds) {
        float max = Float.NEGATIVE_INFINITY;
        float dt = 1f / 120f;
        int steps = (int) (seconds / dt);
        for (int i = 0; i < steps; i++) {
            spring.step(target, dt);
            if (spring.position > max) max = spring.position;
        }
        return new float[]{spring.position, max};
    }

    @Test
    public void standardSpringConvergesToTarget() {
        GlassSpring spring = GlassSpring.standard();
        float[] result = simulate(spring, 1f, 2f);
        assertEquals(1f, result[0], 0.01f);
        assertTrue(spring.atRest(1f));
    }

    @Test
    public void standardSpringIsUnderdampedAndOvershoots() {
        GlassSpring spring = GlassSpring.standard();
        assertTrue("默认弹簧应为欠阻尼", spring.dampingRatio() < 1f);
        float[] result = simulate(spring, 1f, 2f);
        assertTrue("欠阻尼应产生过冲，max=" + result[1], result[1] > 1.01f);
    }

    @Test
    public void criticallyDampedSpringDoesNotOvershoot() {
        GlassSpring spring = GlassSpring.criticallyDamped();
        assertEquals(1f, spring.dampingRatio(), 0.001f);
        float[] result = simulate(spring, 1f, 2f);
        assertEquals(1f, result[0], 0.01f);
        assertTrue("临界阻尼不应明显过冲，max=" + result[1], result[1] <= 1.001f);
    }

    @Test
    public void zeroDtIsNoOp() {
        GlassSpring spring = GlassSpring.standard();
        spring.step(1f, 0f);
        assertEquals(0f, spring.position, 0f);
        assertEquals(0f, spring.velocity, 0f);
    }

    @Test
    public void hugeDtIsClampedAndStable() {
        GlassSpring spring = GlassSpring.standard();
        for (int i = 0; i < 100; i++) spring.step(1f, 10f);
        assertTrue("大 dt 钳制后必须稳定", Float.isFinite(spring.position));
        assertEquals(1f, spring.position, 0.05f);
    }

    @Test
    public void snapToSetsPositionAndStops() {
        GlassSpring spring = GlassSpring.standard();
        spring.snapTo(0.7f);
        assertEquals(0.7f, spring.position, 0f);
        assertEquals(0f, spring.velocity, 0f);
        assertTrue(spring.atRest(0.7f));
    }

    @Test
    public void invalidParametersAreClamped() {
        GlassSpring spring = new GlassSpring(0f, -5f);
        assertEquals(1f, spring.stiffness, 0f);
        assertEquals(0f, spring.damping, 0f);
    }
}
