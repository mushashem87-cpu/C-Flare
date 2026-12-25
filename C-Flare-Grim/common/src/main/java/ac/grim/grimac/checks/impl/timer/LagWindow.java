package ac.grim.grimac.checks.impl.timer;

/**
 * Bounded per-player grace for genuine packet/tick gaps.
 * Uses monotonic milliseconds supplied by System.nanoTime(), never wall-clock time.
 */
public final class LagWindow {
    private static final long FREEZE_MS = 300L;
    private static final long SPIKE_MS = 200L;
    private static final long WINDOW_MS = 2_500L;
    private static final long PERIOD_MS = 60_000L;
    private static final long MAX_WINDOW_PER_PERIOD_MS = 10_000L;
    private static final int MAX_CATCH_UP = 20;
    private static final int MAX_CREDITS_PER_PERIOD = 100;

    private long lastTick;
    private boolean hasLastTick;
    private double averagePing = -1.0;
    private long periodStart;
    private boolean hasPeriodStart;
    private long windowUsed;
    private int creditsUsed;
    private long until;
    private boolean windowOpen;
    private long creditsUntil;
    private boolean creditsOpen;
    private int credits;

    /** Call once for each movement/tick packet. Time must be monotonic milliseconds. */
    public synchronized void onTick(long now, int ping, boolean serverStalled) {
        if (hasLastTick && now < lastTick) return;
        if (!hasPeriodStart) {
            periodStart = now;
            hasPeriodStart = true;
        } else if (now - periodStart >= PERIOD_MS) {
            periodStart = now;
            windowUsed = 0L;
            creditsUsed = 0;
            credits = 0;
            creditsOpen = false;
        }

        long lost = 0L;
        if (hasLastTick && now - lastTick >= FREEZE_MS) lost = now - lastTick;
        int safePing = Math.max(0, ping);
        if (averagePing >= 0.0 && safePing - averagePing >= SPIKE_MS) {
            lost = Math.max(lost, (long) (safePing - averagePing));
        }
        if (serverStalled) lost = Math.max(lost, FREEZE_MS);

        lastTick = now;
        hasLastTick = true;
        averagePing = averagePing < 0.0 ? safePing : averagePing * 0.95 + safePing * 0.05;
        if (lost > 0L) open(now, lost);
    }

    private void open(long now, long lost) {
        long end = now + WINDOW_MS;
        long extensionBase = Math.max(until, now);
        long availableWindow = Math.max(0L, MAX_WINDOW_PER_PERIOD_MS - windowUsed);
        long extension = Math.min(Math.max(0L, end - extensionBase), availableWindow);
        if (extension > 0L) {
            until = extensionBase + extension;
            windowOpen = true;
            windowUsed += extension;
        }
        int wanted = (int) Math.min(MAX_CATCH_UP, lost / 50L);
        int current = creditsOpen && now < creditsUntil ? credits : 0;
        int availableCredits = Math.max(0, MAX_CREDITS_PER_PERIOD - creditsUsed);
        int grant = Math.min(Math.max(0, wanted - current), availableCredits);
        credits = current + grant;
        creditsUsed += grant;
        creditsUntil = end;
        creditsOpen = credits > 0;
    }

    public synchronized boolean isLagging(long now) {
        return windowOpen && now < until;
    }

    /** Consume exactly one bounded catch-up credit for one timer overage. */
    public synchronized boolean forgiveTick(long now) {
        if (!creditsOpen || now >= creditsUntil || credits <= 0) return false;
        credits--;
        return true;
    }
}
