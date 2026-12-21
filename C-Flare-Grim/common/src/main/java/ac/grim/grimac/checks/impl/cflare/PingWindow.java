package ac.grim.grimac.checks.impl.cflare;

/**
 * Maximum of a measurement over a long rolling window, built from fixed time buckets (pure, no Minecraft classes).
 * <p>
 * Used by PingSpoof: the server's KeepAlive ping is a SMOOTHED value (Paper decays it by 3/4 every 15 s), so after
 * one old lag spike it stays high for minutes while the instantaneous transaction ping is already back to normal.
 * Comparing the smoothed value with the current instantaneous value therefore accuses every player who had ONE spike.
 * Comparing it with the largest transaction ping seen over the same time span cannot.
 */
public final class PingWindow {
    private final int buckets;
    private final long bucketMs;
    private final int[] max;
    private final long[] index;

    public PingWindow(int buckets, long bucketMs) {
        this.buckets = Math.max(2, buckets);
        this.bucketMs = Math.max(1L, bucketMs);
        this.max = new int[this.buckets];
        this.index = new long[this.buckets];
        java.util.Arrays.fill(this.index, Long.MIN_VALUE);
    }

    public void add(long nowMs, int ping) {
        long idx = nowMs / bucketMs;
        int slot = (int) Math.floorMod(idx, (long) buckets);
        if (index[slot] != idx) {
            index[slot] = idx;
            max[slot] = ping;
        } else if (ping > max[slot]) {
            max[slot] = ping;
        }
    }

    /** Largest value added inside the window, or 0 when the window is empty. */
    public int max(long nowMs) {
        long idx = nowMs / bucketMs;
        int best = 0;
        for (int i = 0; i < buckets; i++) {
            if (index[i] != Long.MIN_VALUE && idx - index[i] < buckets && max[i] > best) best = max[i];
        }
        return best;
    }

    /** Number of buckets that hold data inside the window (a measure of how long the window has been filled). */
    public int filledBuckets(long nowMs) {
        long idx = nowMs / bucketMs;
        int c = 0;
        for (int i = 0; i < buckets; i++) {
            if (index[i] != Long.MIN_VALUE && idx - index[i] < buckets) c++;
        }
        return c;
    }
}
