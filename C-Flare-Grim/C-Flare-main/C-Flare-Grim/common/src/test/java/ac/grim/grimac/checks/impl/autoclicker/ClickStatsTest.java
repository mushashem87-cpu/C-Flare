package ac.grim.grimac.checks.impl.autoclicker;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClickStatsTest {
    @Test
    void constantDelaysHaveZeroDeviation() {
        int[] delays = new int[70];
        java.util.Arrays.fill(delays, 2);
        assertEquals(0.0, ClickStats.standardDeviation(delays, delays.length), 1.0E-9);
        assertEquals(2.0, ClickStats.mean(delays, delays.length), 1.0E-9);
        assertEquals(1, ClickStats.distinct(delays, delays.length));
    }

    @Test
    void humanLikeDelaysAreFarAboveTheThreshold() {
        int[] delays = {2, 3, 2, 4, 3, 2, 5, 3, 2, 3, 4, 2, 3, 3, 2, 4, 3, 5, 2, 3};
        assertTrue(ClickStats.standardDeviation(delays, delays.length) > 0.28);
        assertTrue(ClickStats.distinct(delays, delays.length) > 2);
    }

    @Test
    void knownStandardDeviation() {
        int[] delays = {2, 4, 4, 4, 5, 5, 7, 9}; // classic example: mean 5, population std 2
        assertEquals(5.0, ClickStats.mean(delays, delays.length), 1.0E-9);
        assertEquals(2.0, ClickStats.standardDeviation(delays, delays.length), 1.0E-9);
    }

    @Test
    void cpsFromTicks() {
        assertEquals(10.0, ClickStats.cps(30, 60), 1.0E-9);
        assertEquals(0.0, ClickStats.cps(5, 0), 1.0E-9);
    }

    @Test
    void emptyInputIsSafe() {
        assertEquals(0.0, ClickStats.mean(new int[0], 0), 1.0E-9);
        assertEquals(0.0, ClickStats.standardDeviation(new int[1], 1), 1.0E-9);
        assertEquals(0, ClickStats.distinct(new int[0], 0));
    }
}
