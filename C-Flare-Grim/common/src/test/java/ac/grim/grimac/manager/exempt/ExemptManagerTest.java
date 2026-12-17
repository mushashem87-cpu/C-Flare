package ac.grim.grimac.manager.exempt;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExemptManagerTest {
    private static ExemptManager.Entry entry(long expiresAt) {
        return new ExemptManager.Entry(UUID.randomUUID(), "Steve", expiresAt, "test", "console", System.currentTimeMillis());
    }

    @Test
    void permanentEntryNeverExpires() {
        ExemptManager.Entry e = entry(ExemptManager.PERMANENT);
        assertTrue(e.isPermanent());
        assertFalse(e.isExpired());
        assertEquals(ExemptManager.PERMANENT, e.remainingMillis());
    }

    @Test
    void timedEntryExpires() {
        ExemptManager.Entry past = entry(System.currentTimeMillis() - 1_000L);
        assertTrue(past.isExpired());
        assertEquals(0L, past.remainingMillis());

        ExemptManager.Entry future = entry(System.currentTimeMillis() + 60_000L);
        assertFalse(future.isExpired());
        assertTrue(future.remainingMillis() > 0L);
    }
}
