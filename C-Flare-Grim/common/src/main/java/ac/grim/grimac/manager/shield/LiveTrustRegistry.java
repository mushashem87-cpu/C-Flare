package ac.grim.grimac.manager.shield;

import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Staff-only live suspicion telemetry buffer for the C-Flare Debug Hologram.
 * Stores a small rolling window of recent flag confidence percentages (0-100) per player.
 * Pure read/write memory state: never affects punishments, bans, or setbacks.
 */
public final class LiveTrustRegistry {
    private static final int WINDOW_SIZE = 6;
    private static final long DEFAULT_EXPIRE_MS = 12_000L;
    private static final Map<UUID, Entry> ENTRIES = new ConcurrentHashMap<>();

    private LiveTrustRegistry() {}

    public static void record(UUID playerId, String checkName, int percent, boolean hardEvidence, long nowMs) {
        if (playerId == null || checkName == null || checkName.isBlank()) return;
        int clamped = Math.max(1, Math.min(100, percent));
        ENTRIES.compute(playerId, (id, existing) -> {
            Entry e = (existing == null || nowMs - existing.lastMs > DEFAULT_EXPIRE_MS) ? new Entry() : existing;
            e.push(clamped, checkName, hardEvidence, nowMs);
            return e;
        });
    }

    public static Snapshot snapshot(UUID playerId, long nowMs, long expireMs) {
        if (playerId == null) return null;
        Entry e = ENTRIES.get(playerId);
        if (e == null) return null;
        long ttl = expireMs > 0L ? expireMs : DEFAULT_EXPIRE_MS;
        synchronized (e) {
            if (e.count == 0 || nowMs - e.lastMs > ttl) {
                ENTRIES.remove(playerId, e);
                return null;
            }
            int[] copy = Arrays.copyOf(e.samples, e.count);
            int sum = 0;
            for (int v : copy) sum += v;
            int avg = Math.round((float) sum / copy.length);
            return new Snapshot(avg, copy, e.lastCheck, e.hard, e.lastMs);
        }
    }

    public static void remove(UUID playerId) {
        if (playerId != null) {
            ENTRIES.remove(playerId);
        }
    }

    public static void clearAll() {
        ENTRIES.clear();
    }

    public static int estimatePercent(double currentScore, double threshold, double weight, boolean hard, boolean shadow) {
        if (hard) return 99;
        double safeThreshold = Math.max(10.0, threshold);
        double scoreRatio = Math.max(0.0, Math.min(1.0, currentScore / safeThreshold));
        double weightFactor = Math.max(0.0, Math.min(1.0, weight / 18.0));
        if (shadow) {
            // Experimental/shadow checks still show useful signal (50-96%) without escalating bans.
            double raw = 0.45 + 0.50 * Math.max(weightFactor, scoreRatio);
            return Math.max(45, Math.min(96, (int) Math.round(raw * 100.0)));
        }
        double combined = Math.max(scoreRatio, weightFactor * 0.75);
        return Math.max(15, Math.min(100, (int) Math.round(combined * 100.0)));
    }

    private static final class Entry {
        private final int[] samples = new int[WINDOW_SIZE];
        private int count = 0;
        private String lastCheck = "";
        private boolean hard = false;
        private long lastMs = 0L;

        private void push(int pct, String check, boolean isHard, long nowMs) {
            if (count < WINDOW_SIZE) {
                samples[count++] = pct;
            } else {
                System.arraycopy(samples, 1, samples, 0, WINDOW_SIZE - 1);
                samples[WINDOW_SIZE - 1] = pct;
            }
            this.lastCheck = check;
            this.hard = isHard;
            this.lastMs = nowMs;
        }
    }

    public static final class Snapshot {
        public final int average;
        public final int[] samples;
        public final String lastCheck;
        public final boolean hard;
        public final long lastMs;

        private Snapshot(int average, int[] samples, String lastCheck, boolean hard, long lastMs) {
            this.average = average;
            this.samples = samples;
            this.lastCheck = lastCheck;
            this.hard = hard;
            this.lastMs = lastMs;
        }
    }
}
