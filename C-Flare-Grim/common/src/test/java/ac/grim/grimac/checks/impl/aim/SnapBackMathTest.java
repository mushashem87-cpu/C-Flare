package ac.grim.grimac.checks.impl.aim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SnapBackMathTest {
    @Test
    void detectsThereAndBack() {
        assertTrue(SnapBackMath.isThereAndBack(45.0f, -45.0f, 15.0f, 1.5f));
        assertTrue(SnapBackMath.isThereAndBack(-22.0f, 21.5f, 15.0f, 1.5f));
        assertFalse(SnapBackMath.isThereAndBack(10.0f, -10.0f, 15.0f, 1.5f));
        assertFalse(SnapBackMath.isThereAndBack(30.0f, -10.0f, 15.0f, 1.5f));
    }

    @Test
    void detectsMultiTickPlateauReturn() {
        // 2-tick plateau: +30, +0.5, -30.5 (span 3)
        assertTrue(SnapBackMath.isMultiTickReturn(new float[]{0f, 30f, 0.5f, -30.5f}, 3, 18f, 4f, 2.5f));
        // 3-tick plateau: -40, 1.0, -0.5, +39.5 (span 4)
        assertTrue(SnapBackMath.isMultiTickReturn(new float[]{-40f, 1.0f, -0.5f, 39.5f}, 4, 18f, 4f, 2.5f));
        // Rejected when middle movement is large (legit turning)
        assertFalse(SnapBackMath.isMultiTickReturn(new float[]{0f, 30f, 12f, -30f}, 3, 18f, 4f, 2.5f));
        // Rejected when same direction
        assertFalse(SnapBackMath.isMultiTickReturn(new float[]{0f, 30f, 0f, 30f}, 3, 18f, 4f, 2.5f));
    }

    @Test
    void angularDistanceWrapsYawCorrectly() {
        assertEquals(2.0, SnapBackMath.angularDistance(359.0f, 0.0f, 1.0f, 0.0f), 0.001);
        assertEquals(5.0, SnapBackMath.angularDistance(0.0f, 3.0f, 4.0f, 0.0f), 0.001);
    }
}
