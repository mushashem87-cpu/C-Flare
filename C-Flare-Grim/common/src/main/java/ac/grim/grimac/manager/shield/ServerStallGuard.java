package ac.grim.grimac.manager.shield;

/**
 * Detects stalls of the Bukkit/Paper tick thread. This complements Grim's ServerStall,
 * which detects whole-process pauses; the two clocks cover different failure modes.
 * All timestamps are monotonic milliseconds derived from System.nanoTime().
 */
public final class ServerStallGuard {
    private static final long STALL_GAP_MS = 1_000L;
    private static final long QUARANTINE_MS = 8_000L;
    private static volatile long lastBeat;
    private static volatile boolean hasBeat;
    private static volatile long stallEndedAt;
    private static volatile boolean hasStall;

    private ServerStallGuard() { }

    public static void beat(long now) {
        long previous = lastBeat;
        if (hasBeat && now >= previous && now - previous > STALL_GAP_MS) {
            stallEndedAt = now;
            hasStall = true;
        }
        lastBeat = now;
        hasBeat = true;
    }

    public static void reset() {
        lastBeat = 0L;
        hasBeat = false;
        stallEndedAt = 0L;
        hasStall = false;
    }

    public static boolean stalledRecently(long now) {
        if (!hasBeat) return false;
        long beat = lastBeat;
        if (now >= beat && now - beat > STALL_GAP_MS) return true;
        if (!hasStall) return false;
        long ended = stallEndedAt;
        return now < ended || now - ended < QUARANTINE_MS;
    }
}
