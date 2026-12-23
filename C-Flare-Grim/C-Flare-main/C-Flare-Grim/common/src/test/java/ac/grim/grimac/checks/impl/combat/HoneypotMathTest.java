package ac.grim.grimac.checks.impl.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HoneypotMathTest {
    @Test
    void lookingStraightAtThePointIsZeroDegrees() {
        // yaw 0 looks towards +Z, target 3 blocks ahead at eye height
        assertEquals(0.0, HoneypotMath.angleToPoint(0, 1.62, 0, 0f, 0f, 0, 1.62, 3), 1.0E-6);
        // yaw 90 looks towards -X
        assertEquals(0.0, HoneypotMath.angleToPoint(0, 1.62, 0, 90f, 0f, -3, 1.62, 0), 1.0E-6);
    }

    @Test
    void lookingAwayIsOneHundredEightyDegrees() {
        assertEquals(180.0, HoneypotMath.angleToPoint(0, 1.62, 0, 0f, 0f, 0, 1.62, -3), 1.0E-6);
    }

    @Test
    void sideTargetIsNinetyDegrees() {
        assertEquals(90.0, HoneypotMath.angleToPoint(0, 1.62, 0, 0f, 0f, 3, 1.62, 0), 1.0E-6);
    }

    @Test
    void pitchTiltsTheLookVector() {
        // looking straight down at a point right below the eyes
        assertEquals(0.0, HoneypotMath.angleToPoint(0, 2, 0, 0f, 90f, 0, 0, 0), 1.0E-6);
    }

    @Test
    void forwardVectorMatchesMinecraft() {
        assertEquals(0.0, HoneypotMath.forwardX(0f), 1.0E-9);
        assertEquals(1.0, HoneypotMath.forwardZ(0f), 1.0E-9);
        assertEquals(-1.0, HoneypotMath.forwardX(90f), 1.0E-9);
        assertEquals(0.0, HoneypotMath.forwardZ(90f), 1.0E-9);
    }

    @Test
    void botBehindTheViewIsFarOutsideAnyLegitAimCone() {
        // bot placed like HoneypotBot does it: yaw + 180 (+- 25 sway), 3 blocks away
        for (float sway = -25f; sway <= 25f; sway += 5f) {
            float yaw = 40f;
            double bx = HoneypotMath.forwardX(yaw + 180f + sway) * 3.0;
            double bz = HoneypotMath.forwardZ(yaw + 180f + sway) * 3.0;
            double angle = HoneypotMath.angleToPoint(0, 1.62, 0, yaw, 0f, bx, 0.9, bz);
            assertTrue(angle > 150.0, "angle was " + angle);
        }
    }

    @Test
    void minAngleTakesTheBestPairing() {
        double[][] eyes = {{0, 1.62, 0}, {0, 1.62, 0}};
        float[][] rots = {{0f, 0f}, {180f, 0f}};
        double[][] targets = {{0, 1.62, 3}};
        assertEquals(0.0, HoneypotMath.minAngle(eyes, rots, targets), 1.0E-6);
    }
}
