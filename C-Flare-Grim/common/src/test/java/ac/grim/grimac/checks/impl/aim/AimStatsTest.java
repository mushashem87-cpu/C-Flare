package ac.grim.grimac.checks.impl.aim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AimStatsTest {
    @Test
    void uniformSamplesHaveZeroEntropy() {
        float[] flat = {0f, 0f, 0f, 0f, 0f, 0f};
        assertEquals(0.0, AimStats.shannonEntropy(flat, 0.25f), 1e-6);
        assertEquals(1.0, AimStats.zeroFraction(flat, 1e-4f), 1e-6);
        assertEquals(1.0, AimStats.duplicateRatio(flat), 1e-6);
    }

    @Test
    void variedSamplesHaveHigherEntropy() {
        float[] varied = {0.2f, 1.1f, -0.7f, 2.3f, -1.8f, 0.6f, 3.0f, -2.5f};
        assertTrue(AimStats.shannonEntropy(varied, 0.25f) > 2.5);
        assertEquals(0.0, AimStats.zeroFraction(varied, 1e-4f), 1e-6);
        assertEquals(0.0, AimStats.duplicateRatio(varied), 1e-6);
    }

    @Test
    void stdDevAbsMatchesKnownValues() {
        float[] samples = {2f, -2f, 4f, -4f};
        assertEquals(1.0, AimStats.stdDevAbs(samples), 1e-6);
    }
}
