package ac.grim.grimac.checks.impl.aim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AimPredictMathTest {
    @Test
    void detectsSmoothLowJerkCurve() {
        float[] smooth = {8.0f, 7.0f, 6.0f, 5.0f, 4.0f, 3.0f, 2.0f};
        assertEquals(0.0, AimPredictMath.meanAbsJerk(smooth), 1e-6);
        assertEquals(1.0, AimPredictMath.monotonicDecreaseRatio(smooth), 1e-6);
    }

    @Test
    void intervalStatsMatchExpected() {
        long[] tight = {500, 502, 499, 501, 500};
        assertTrue(AimPredictMath.intervalStdDev(tight) < 2.0);
        assertEquals(500.4, AimPredictMath.intervalMean(tight), 0.1);
    }
}
