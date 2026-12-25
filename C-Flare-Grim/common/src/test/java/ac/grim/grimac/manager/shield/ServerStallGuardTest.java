package ac.grim.grimac.manager.shield;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ServerStallGuardTest {
    @AfterEach void reset() { ServerStallGuard.reset(); }

    @Test void normalTickCadenceIsNotAStall() {
        ServerStallGuard.beat(-1_000L);
        ServerStallGuard.beat(-950L);
        assertFalse(ServerStallGuard.stalledRecently(-950L));
    }

    @Test void detectsTickThreadGapAndRecoveryWindow() {
        ServerStallGuard.beat(1_000L);
        ServerStallGuard.beat(2_100L);
        assertTrue(ServerStallGuard.stalledRecently(2_100L));
        ServerStallGuard.beat(2_150L);
        assertTrue(ServerStallGuard.stalledRecently(2_150L));
        for (long tick = 2_250L; tick <= 9_250L; tick += 1_000L) {
            ServerStallGuard.beat(tick);
        }
        assertFalse(ServerStallGuard.stalledRecently(10_151L));
    }

    @Test void detectsAnOngoingMissingHeartbeat() {
        ServerStallGuard.beat(5_000L);
        assertTrue(ServerStallGuard.stalledRecently(6_001L));
    }
}
