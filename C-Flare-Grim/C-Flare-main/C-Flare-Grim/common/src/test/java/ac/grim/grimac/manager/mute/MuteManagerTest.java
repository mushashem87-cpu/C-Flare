package ac.grim.grimac.manager.mute;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MuteManagerTest {
    @Test
    void parsesSimpleDurations() {
        assertEquals(30_000L, MuteManager.parseDuration("30s"));
        assertEquals(600_000L, MuteManager.parseDuration("10m"));
        assertEquals(7_200_000L, MuteManager.parseDuration("2h"));
        assertEquals(86_400_000L, MuteManager.parseDuration("1d"));
        assertEquals(604_800_000L, MuteManager.parseDuration("1w"));
    }

    @Test
    void parsesCombinedDurations() {
        assertEquals(86_400_000L + 12 * 3_600_000L, MuteManager.parseDuration("1d12h"));
    }

    @Test
    void parsesPermanent() {
        assertEquals(MuteManager.PERMANENT, MuteManager.parseDuration("perm"));
        assertEquals(MuteManager.PERMANENT, MuteManager.parseDuration("Permanent"));
    }

    @Test
    void rejectsInvalidDurations() {
        assertEquals(MuteManager.INVALID, MuteManager.parseDuration(""));
        assertEquals(MuteManager.INVALID, MuteManager.parseDuration("abc"));
        assertEquals(MuteManager.INVALID, MuteManager.parseDuration("10"));
        assertEquals(MuteManager.INVALID, MuteManager.parseDuration("0m"));
        assertEquals(MuteManager.INVALID, MuteManager.parseDuration("10x"));
        assertEquals(MuteManager.INVALID, MuteManager.parseDuration("5m junk"));
    }

    @Test
    void formatsDurations() {
        assertEquals("permanent", MuteManager.formatDuration(MuteManager.PERMANENT));
        assertEquals("1h 30m", MuteManager.formatDuration(5_400_000L));
    }
}
