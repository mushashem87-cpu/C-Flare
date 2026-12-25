package ac.grim.grimac.checks.impl.timer;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LagWindowTest {
    @Test void normalCadenceDoesNotReceiveGrace() {
        LagWindow window = new LagWindow();
        window.onTick(1_000L, 50, false);
        window.onTick(1_050L, 50, false);
        window.onTick(1_100L, 50, false);
        assertFalse(window.isLagging(1_100L));
        assertFalse(window.forgiveTick(1_100L));
    }

    @Test void genuineFreezeReceivesOnlyGapSizedCatchup() {
        LagWindow window = new LagWindow();
        window.onTick(1_000L, 50, false);
        window.onTick(1_400L, 50, false);
        assertTrue(window.isLagging(1_400L));
        for (int i = 0; i < 8; i++) assertTrue(window.forgiveTick(1_400L));
        assertFalse(window.forgiveTick(1_400L));
    }

    @Test void pingSpikeCannotExceedCatchupLimit() {
        LagWindow window = new LagWindow();
        window.onTick(1_000L, 50, false);
        window.onTick(1_050L, 2_000, false);
        int credits = 0;
        while (window.forgiveTick(1_050L)) credits++;
        assertEquals(20, credits);
    }

    @Test void serverStallGetsBoundedCredits() {
        LagWindow window = new LagWindow();
        window.onTick(1_000L, 50, false);
        window.onTick(1_050L, 50, true);
        int credits = 0;
        while (window.forgiveTick(1_050L)) credits++;
        assertEquals(6, credits);
    }

    @Test void minuteBudgetCapsRepeatedGaps() {
        LagWindow window = new LagWindow();
        window.onTick(1_000L, 50, false);
        int total = 0;
        for (int i = 1; i <= 6; i++) {
            long now = 1_000L + i * 1_000L;
            window.onTick(now, 50, false);
            while (window.forgiveTick(now)) total++;
        }
        assertEquals(100, total);
    }

    @Test void negativeMonotonicOriginIsValid() {
        LagWindow window = new LagWindow();
        window.onTick(-1_000L, 50, false);
        window.onTick(-600L, 50, false);
        int credits = 0;
        while (window.forgiveTick(-600L)) credits++;
        assertEquals(8, credits);
    }

    @Test void staleOrBackwardsSamplesCannotCreateCredits() {
        LagWindow window = new LagWindow();
        window.onTick(2_000L, 50, false);
        window.onTick(1_000L, 2_000, false);
        assertFalse(window.forgiveTick(2_000L));
    }
}
