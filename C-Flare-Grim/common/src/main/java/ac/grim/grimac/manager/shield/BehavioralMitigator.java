package ac.grim.grimac.manager.shield;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;

/**
 * Diagnostic behavioral mitigation & buffer telemetry engine for C-Flare Shield (update 35).
 * <p>
 * Combines three proven anti-cheat architectural ideas in one pure-Java, zero-dependency module:
 * <ul>
 *   <li><b>Vulcan-style fractional buffer & decay:</b> per-check smooth violation buffer that ignores
 *       isolated one-off spikes while accumulating sustained anomalies cleanly.</li>
 *   <li><b>Polar-style adaptive mitigation profile:</b> recommends graduated mitigation levels
 *       ({@link MitigationLevel}) and advisory hit-trust scale instead of blind instant bans.</li>
 *   <li><b>Grim-style lag-burst freeze & cadence profiling:</b> pauses non-hard buffer growth during
 *       transient lag bursts and tracks inter-flag interval coefficient of variation (CV) over a
 *       bounded 16-sample ring buffer to flag metronomic/robotic burst patterns.</li>
 * </ul>
 * This engine is strictly <b>diagnostic / advisory</b>: it never directly kicks, bans, or cancels
 * combat packets. All live punishment decisions stay governed by {@code ThreatShield} and
 * {@code punishments/en.yml}. Safe to construct before {@code onReload} (Rule #6 compliant).
 */
public final class BehavioralMitigator {
    private static final int MAX_TRACKED_BUFFERS = 128;
    private static final int INTERVAL_RING_SIZE = 16;
    private static final long MIN_INTERVAL_MS = 20L;
    private static final long MAX_INTERVAL_MS = 10_000L;
    private static final long LAG_BURST_FREEZE_MS = 6_000L;
    private static final long BUFFER_HALF_LIFE_MS = 45_000L;
    private static final double BUFFER_CAP = 12.0;
    private static final double BUFFER_EPSILON = 0.02;

    /** Graduated advisory mitigation tiers (diagnostic only). */
    public enum MitigationLevel {
        NONE(1.00),
        OBSERVE(1.00),
        SHADOW_RECORD(0.95),
        SOFT_MITIGATE(0.75),
        HARD_MITIGATE(0.35);

        private final double advisoryDamageScale;

        MitigationLevel(double advisoryDamageScale) {
            this.advisoryDamageScale = advisoryDamageScale;
        }

        /** Suggested combat damage/trust multiplier if future live mitigation is enabled. */
        public double advisoryDamageScale() {
            return advisoryDamageScale;
        }
    }

    private static final class CheckBuffer {
        double value;
        boolean hard;
        CheckTaxonomy.Family family;
        long lastSeenMs;
        long lastFlagMs;
        final long[] intervalsMs = new long[INTERVAL_RING_SIZE];
        int intervalCount;
        int intervalCursor;

        CheckBuffer(CheckTaxonomy.Family family, boolean hard, long nowMs) {
            this.family = family;
            this.hard = hard;
            this.lastSeenMs = nowMs;
        }
    }

    private final Map<String, CheckBuffer> buffers = new HashMap<>();
    private long lastDecayMs = 0L;
    private long lagBurstUntilMs = 0L;
    private double emaPingMs = 0.0;
    private double emaPingVarMs = 0.0;
    private boolean hasPing = false;

    /** Marks a transient Blink/Timer lag burst; non-hard buffer growth pauses for 6 seconds. */
    public synchronized void markLagBurst(long nowMs) {
        if (nowMs <= 0L) return;
        lagBurstUntilMs = Math.max(lagBurstUntilMs, nowMs + LAG_BURST_FREEZE_MS);
    }

    /** Returns {@code true} if the engine is currently inside a lag-burst freeze window. */
    public synchronized boolean isInLagBurstFreeze(long nowMs) {
        return nowMs < lagBurstUntilMs;
    }

    /** Records an accepted Shield flag into the fractional buffer and cadence profiler. */
    public synchronized void recordFlag(String checkName, double acceptedWeight, boolean hard, int pingMs, long nowMs) {
        if (checkName == null || checkName.isBlank() || !Double.isFinite(acceptedWeight) || acceptedWeight <= 0.0) {
            return;
        }
        decayInternal(nowMs);
        CheckTaxonomy.Family family = CheckTaxonomy.classify(checkName);
        if (family == CheckTaxonomy.Family.SPAM || family == CheckTaxonomy.Family.UNKNOWN) {
            return;
        }
        recordPingInternal(pingMs);

        // Grim-inspired discipline: do not grow non-hard heuristic buffers during a lag burst.
        boolean frozen = !hard && isInLagBurstFreeze(nowMs);
        if (!frozen) {
            CheckBuffer buf = buffers.get(checkName);
            if (buf == null) {
                trimBuffersIfNeeded();
                buf = new CheckBuffer(family, hard, nowMs);
                buffers.put(checkName, buf);
            } else {
                buf.lastSeenMs = nowMs;
                buf.hard = buf.hard || hard;
            }
            recordIntervalInternal(buf, nowMs);
            double inc = hard ? 3.5 : Math.min(2.5, Math.max(0.25, acceptedWeight / 6.0));
            buf.value = Math.min(BUFFER_CAP, buf.value + inc);
        }
    }

    /**
     * Returns the inter-flag interval coefficient of variation ({@code std / mean}),
     * or {@code -1.0} if fewer than 5 usable intervals have been sampled.
     * Lower values (e.g. {@code < 0.25}) indicate metronomic / robotic burst cadence.
     */
    public synchronized double rhythmCv() {
        double best = Double.POSITIVE_INFINITY;
        for (CheckBuffer buf : buffers.values()) {
            if (buf.intervalCount < 5) continue;
            double sum = 0.0;
            for (int i = 0; i < buf.intervalCount; i++) sum += buf.intervalsMs[i];
            double mean = sum / buf.intervalCount;
            if (mean <= 0.0) continue;
            double sq = 0.0;
            for (int i = 0; i < buf.intervalCount; i++) {
                double d = buf.intervalsMs[i] - mean;
                sq += d * d;
            }
            best = Math.min(best, Math.sqrt(sq / buf.intervalCount) / mean);
        }
        return Double.isFinite(best) ? best : -1.0;
    }

    /** Returns true only when one detector's own cadence is unusually regular. */
    public synchronized boolean isRoboticCadence() {
        for (CheckBuffer buf : buffers.values()) {
            if (buf.intervalCount >= 6 && coefficientOfVariation(buf) >= 0.0
                    && coefficientOfVariation(buf) < 0.25) return true;
        }
        return false;
    }

    private static double coefficientOfVariation(CheckBuffer buf) {
        if (buf.intervalCount < 5) return -1.0;
        double sum = 0.0;
        for (int i = 0; i < buf.intervalCount; i++) sum += buf.intervalsMs[i];
        double mean = sum / buf.intervalCount;
        if (mean <= 0.0) return -1.0;
        double sq = 0.0;
        for (int i = 0; i < buf.intervalCount; i++) {
            double d = buf.intervalsMs[i] - mean;
            sq += d * d;
        }
        return Math.sqrt(sq / buf.intervalCount) / mean;
    }

    /**
     * Connection stability score in {@code [0.0, 1.0]} derived from sampled ping variation
     * and active lag-burst freeze state.
     */
    public synchronized double stabilityScore(long nowMs) {
        if (!hasPing) {
            return 1.0;
        }
        double pingPenalty = Math.max(0.0, (emaPingMs - 100.0) / 300.0 * 0.40);
        double varPenalty = Math.max(0.0, (emaPingVarMs - 20.0) / 100.0 * 0.35);
        double freezePenalty = isInLagBurstFreeze(nowMs) ? 0.25 : 0.0;
        return Math.max(0.0, Math.min(1.0, 1.0 - Math.min(0.40, pingPenalty) - Math.min(0.35, varPenalty) - freezePenalty));
    }

    /** Evaluates the highest active fractional buffer and returns the advisory mitigation tier. */
    public synchronized MitigationLevel mitigationLevel(long nowMs) {
        decayInternal(nowMs);
        double maxBuf = 0.0;
        Set<CheckTaxonomy.Family> corroboratingFamilies = new HashSet<>();
        boolean anyHard = false;

        for (CheckBuffer buf : buffers.values()) {
            if (buf.value >= 2.0 && CheckTaxonomy.isCorroborating(buf.family)) {
                corroboratingFamilies.add(buf.family);
            }
            if (buf.value > maxBuf) {
                maxBuf = buf.value;
            }
            if (buf.hard && buf.value >= 3.0) {
                anyHard = true;
            }
        }

        if (anyHard && (maxBuf >= 6.0 || corroboratingFamilies.size() >= 2)) {
            return MitigationLevel.HARD_MITIGATE;
        }
        if (maxBuf >= 6.0 && corroboratingFamilies.size() >= 2) {
            return MitigationLevel.SOFT_MITIGATE;
        }
        if (maxBuf >= 4.0 || (isRoboticCadence() && maxBuf >= 2.5)) {
            return MitigationLevel.SHADOW_RECORD;
        }
        if (maxBuf >= 1.5) {
            return MitigationLevel.OBSERVE;
        }
        return MitigationLevel.NONE;
    }

    /** Single-line telemetry tag suitable for Shield escalation logs. */
    public synchronized String compactTag(long nowMs) {
        decayInternal(nowMs);
        MitigationLevel level = mitigationLevel(nowMs);
        double maxBuf = maxBufferLocked();
        double cv = rhythmCv();
        String cvText = cv >= 0.0 ? String.format(Locale.ROOT, "%.2f", cv) : "n/a";
        return String.format(
                Locale.ROOT,
                "mit=%s(buf=%.1f,cv=%s,stab=%.2f%s)",
                level.name(),
                maxBuf,
                cvText,
                stabilityScore(nowMs),
                isInLagBurstFreeze(nowMs) ? ",LAG_FREEZE" : ""
        );
    }

    /** Clears all rolling buffer and cadence state for this player. */
    public synchronized void reset() {
        buffers.clear();
        lastDecayMs = 0L;
        lagBurstUntilMs = 0L;
        emaPingMs = 0.0;
        emaPingVarMs = 0.0;
        hasPing = false;
    }

    private double maxBufferLocked() {
        double max = 0.0;
        for (CheckBuffer buf : buffers.values()) {
            if (buf.value > max) {
                max = buf.value;
            }
        }
        return max;
    }

    private void recordIntervalInternal(CheckBuffer buf, long nowMs) {
        if (buf.lastFlagMs > 0L) {
            long dt = nowMs - buf.lastFlagMs;
            if (dt >= MIN_INTERVAL_MS && dt <= MAX_INTERVAL_MS) {
                buf.intervalsMs[buf.intervalCursor] = dt;
                buf.intervalCursor = (buf.intervalCursor + 1) % INTERVAL_RING_SIZE;
                if (buf.intervalCount < INTERVAL_RING_SIZE) buf.intervalCount++;
            }
        }
        buf.lastFlagMs = nowMs;
    }

    private void recordPingInternal(int pingMs) {
        int clamped = Math.max(0, pingMs);
        if (!hasPing) {
            emaPingMs = clamped;
            emaPingVarMs = 0.0;
            hasPing = true;
        } else {
            double delta = Math.abs(clamped - emaPingMs);
            emaPingMs = emaPingMs * 0.80 + clamped * 0.20;
            emaPingVarMs = emaPingVarMs * 0.75 + delta * 0.25;
        }
    }

    private void decayInternal(long nowMs) {
        if (lastDecayMs == 0L) {
            lastDecayMs = nowMs;
            return;
        }
        long dt = nowMs - lastDecayMs;
        if (dt <= 0L) {
            return;
        }
        lastDecayMs = nowMs;
        double factor = Math.pow(0.5, (double) dt / (double) BUFFER_HALF_LIFE_MS);
        buffers.entrySet().removeIf(entry -> {
            CheckBuffer buf = entry.getValue();
            buf.value *= factor;
            return buf.value < BUFFER_EPSILON;
        });
    }

    private void trimBuffersIfNeeded() {
        if (buffers.size() < MAX_TRACKED_BUFFERS) {
            return;
        }
        String weakest = null;
        double weakestVal = Double.POSITIVE_INFINITY;
        for (Map.Entry<String, CheckBuffer> entry : buffers.entrySet()) {
            if (entry.getValue().value < weakestVal) {
                weakestVal = entry.getValue().value;
                weakest = entry.getKey();
            }
        }
        if (weakest != null) {
            buffers.remove(weakest);
        }
    }
}
