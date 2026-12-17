package ac.grim.grimac.checks.impl.aim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AimCombatTest {
    @Test
    void wrapsAcrossTheYawSeam() {
        assertEquals(2.0f, AimCombat.wrapDegrees(361.0f - 359.0f), 1.0E-4f);
        assertEquals(2.0f, AimCombat.wrapDegrees(-358.0f), 1.0E-4f);
        assertEquals(-2.0f, AimCombat.wrapDegrees(358.0f), 1.0E-4f);
    }

    @Test
    void keepsNormalDeltasUntouched() {
        assertEquals(15.5f, AimCombat.wrapDegrees(15.5f), 1.0E-6f);
        assertEquals(-90.0f, AimCombat.wrapDegrees(-90.0f), 1.0E-6f);
    }
}
