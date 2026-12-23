package ac.grim.grimac.manager.shield;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure-Java forensic confidence engine for C-Flare Shield (update 35).
 * <p>
 * Tracks rolling per-player diagnostic evidence across canonical {@link CheckTaxonomy.Family}
 * buckets with:
 * <ul>
 *   <li>Exponential time decay (default 90 s half-life, lazy evaluation, zero background threads).</li>
 *   <li>Smooth sampled-ping / ping-variation fairness dampening ({@link #networkTrustFactor(int, double)}).
 *       Samples are observed when flags arrive; this is not a true packet-level jitter measurement.</li>
 *   <li>Cross-family correlation multipliers (1.00x single, 1.25x two families, 1.45x three or more).</li>
 *   <li>Explainable 0-100 confidence score, tier classification, and compact forensic reports.</li>
 *   <li>Bounded global shadow-report registry (plain HashMap guarded by static synchronized methods,
 *       auto-evicts oldest entries past 512 UUIDs).</li>
 * </ul>
 * Strictly diagnostic/advisory; does not independently authorize bans.
 * Safe to construct before {@code onReload} (Rule #6 compliant).
 */
public final class ConfidenceEngine {
    public static final long DEFAULT_HALF_LIFE_MS = 90_000L;
    private static final double SCORE_SCALE = 36.0;
    private static final double SINGLE_CHECK_CAP = 28.0;
    private static final double EPSILON = 0.01;
    private static final int MAX_SHADOW_REPORTS = 512;
    private static final int MAX_TRACKED_CHECKS = 128;

    /** Normalized 0-100 confidence tier. */
    public enum Tier {
        CLEAN,
        WATCH,
        SUSPICIOUS,
        HIGH,
        CONFIRMED
    }

    private static final class CheckEvidence {
        double decayedWeight;
        int flagCount;
        boolean hard;
        CheckTaxonomy.Family family;
        long lastSeenMs;

        CheckEvidence(CheckTaxonomy.Family family, boolean hard, long nowMs) {
            this.family = family;
            this.hard = hard;
            this.lastSeenMs = nowMs;
        }
    }

    private static final class ShadowEntry {
        final String report;
        final long updatedMs;

        ShadowEntry(String report, long updatedMs) {
            this.report = report;
            this.updatedMs = updatedMs;
        }
    }

    // All accesses go through static synchronized methods, so plain HashMap avoids redundant locking.
    private static final Map<UUID, ShadowEntry> SHADOW_REPORTS = new HashMap<>();

    private final long halfLifeMs;
    private final Map<String, CheckEvidence> checks = new HashMap<>();
    private final Set<String> hardChecks = new HashSet<>();

    private long lastDecayMs = 0L;
    private double emaPingMs = 0.0;
    private double emaJitterMs = 0.0;
    private int lastPingMs = 0;
    private boolean hasPingSample = false;

    public ConfidenceEngine() {
        this(DEFAULT_HALF_LIFE_MS);
    }

    public ConfidenceEngine(long halfLifeMs) {
        this.halfLifeMs = Math.max(5_000L, halfLifeMs);
    }

    /** Records a raw (pre-dampened) flag event with sampled-ping fairness compensation. */
    public synchronized void recordFlag(String checkName, double baseWeight, boolean hard, int pingMs, long nowMs) {
        if (checkName == null || checkName.isBlank() || !Double.isFinite(baseWeight) || baseWeight <= 0.0) {
            return;
        }
        decayInternal(nowMs);
        recordPingInternal(pingMs);

        CheckTaxonomy.Family family = CheckTaxonomy.classify(checkName);
        double trust = hard ? 1.0 : networkTrustFactor((int) Math.round(emaPingMs), emaJitterMs);
        double adjusted = baseWeight * trust;

        CheckEvidence ev = checks.get(checkName);
        if (ev == null) {
            trimChecksIfNeeded();
            ev = new CheckEvidence(family, hard, nowMs);
            checks.put(checkName, ev);
        } else {
            ev.lastSeenMs = nowMs;
            ev.hard = ev.hard || hard;
        }
        ev.flagCount++;

        if (hard) {
            // One detector cannot manufacture unlimited confidence by repeating the same hard flag.
            // Distinct hard checks remain separately represented in hardChecks.
            ev.decayedWeight = Math.min(SINGLE_CHECK_CAP,
                    ev.decayedWeight + Math.max(baseWeight, 18.0));
            hardChecks.add(checkName);
        } else if (family == CheckTaxonomy.Family.SPAM) {
            ev.decayedWeight = Math.min(8.0, ev.decayedWeight + adjusted * 0.20);
        } else {
            ev.decayedWeight = Math.min(SINGLE_CHECK_CAP, ev.decayedWeight + adjusted);
        }
    }

    /** Updates rolling EMA ping and sampled ping-variation metrics without adding a flag. */
    public synchronized void recordPing(int pingMs) {
        recordPingInternal(pingMs);
    }

    /** Returns a 0-100 confidence score evaluated at {@code nowMs}. */
    public synchronized double confidenceScore(long nowMs) {
        decayInternal(nowMs);
        return computeScoreLocked();
    }

    /** Returns the confidence tier evaluated at {@code nowMs}. */
    public synchronized Tier tier(long nowMs) {
        return tierOf(confidenceScore(nowMs));
    }

    /** Returns a compact single-line forensic summary suitable for Shield logs. */
    public synchronized String compactTag(long nowMs) {
        decayInternal(nowMs);
        double score = computeScoreLocked();
        Tier tier = tierOf(score);
        int activeFamilies = countActiveCheatFamiliesLocked();
        double corr = correlationMultiplier(activeFamilies);
        double trust = networkTrustFactor((int) Math.round(emaPingMs), emaJitterMs);
        return String.format(
                Locale.ROOT,
                "conf=%.0f%%[%s] fams=%d(x%.2f) ping=%dms(avg=%d) sampleVar~%.0fms trust=%.2f",
                score,
                tier.name(),
                activeFamilies,
                corr,
                lastPingMs,
                (int) Math.round(emaPingMs),
                emaJitterMs,
                trust
        );
    }

    /** Returns a detailed multi-line explainable forensic report for staff / shadow inspection. */
    public synchronized String formatReport(String playerName, long nowMs) {
        decayInternal(nowMs);
        double score = computeScoreLocked();
        Tier tier = tierOf(score);
        int activeFamilies = countActiveCheatFamiliesLocked();
        double corr = correlationMultiplier(activeFamilies);
        double trust = networkTrustFactor((int) Math.round(emaPingMs), emaJitterMs);

        StringBuilder sb = new StringBuilder();
        sb.append("C-Flare Confidence Report | player=").append(playerName != null ? playerName : "unknown")
                .append(String.format(Locale.ROOT, " | score=%.1f%% [%s]", score, tier.name()))
                .append(String.format(Locale.ROOT, " | families=%d (x%.2f)", activeFamilies, corr))
                .append(String.format(Locale.ROOT,
                        " | net=%dms (avg~%dms, sample-variation~%.1fms, trust=%.2f)",
                        lastPingMs, (int) Math.round(emaPingMs), emaJitterMs, trust))
                .append(" | hard=").append(hardChecks.size()).append('\n');

        Map<CheckTaxonomy.Family, Double> familyTotals = new EnumMap<>(CheckTaxonomy.Family.class);
        List<Map.Entry<String, CheckEvidence>> sorted = new ArrayList<>(checks.entrySet());
        sorted.sort((a, b) -> Double.compare(b.getValue().decayedWeight, a.getValue().decayedWeight));

        for (Map.Entry<String, CheckEvidence> entry : sorted) {
            CheckEvidence ev = entry.getValue();
            familyTotals.merge(ev.family, ev.decayedWeight, Double::sum);
        }

        sb.append("Families:");
        if (familyTotals.isEmpty()) {
            sb.append(" none");
        } else {
            for (Map.Entry<CheckTaxonomy.Family, Double> entry : familyTotals.entrySet()) {
                sb.append(String.format(Locale.ROOT, " %s=%.1f", entry.getKey().name(), entry.getValue()));
            }
        }
        sb.append('\n');

        sb.append("TopChecks:");
        int limit = Math.min(5, sorted.size());
        if (limit == 0) {
            sb.append(" none");
        } else {
            for (int i = 0; i < limit; i++) {
                Map.Entry<String, CheckEvidence> entry = sorted.get(i);
                CheckEvidence ev = entry.getValue();
                sb.append(String.format(
                        Locale.ROOT,
                        " %s(w=%.1f,n=%d%s)",
                        entry.getKey(),
                        ev.decayedWeight,
                        ev.flagCount,
                        ev.hard ? ",HARD" : ""
                ));
            }
        }
        return sb.toString();
    }

    /** Clears all rolling evidence for this player while keeping ping baseline fresh. */
    public synchronized void reset() {
        checks.clear();
        hardChecks.clear();
        lastDecayMs = 0L;
    }

    /**
     * Smooth sampled-ping / ping-variation trust multiplier in {@code [0.35, 1.00]}.
     * Low ping/variation stays at 1.00; severe latency or variation smoothly lowers heuristic trust.
     */
    public static double networkTrustFactor(int pingMs, double variationMs) {
        int clampedPing = Math.max(0, pingMs);
        double clampedVar = Double.isFinite(variationMs) ? Math.max(0.0, variationMs) : 0.0;

        double pingPenalty = 0.0;
        if (clampedPing > 80) {
            pingPenalty = Math.min(0.45, (clampedPing - 80.0) / 320.0 * 0.45);
        }
        double varPenalty = 0.0;
        if (clampedVar > 20.0) {
            varPenalty = Math.min(0.25, (clampedVar - 20.0) / 100.0 * 0.25);
        }
        return Math.max(0.35, Math.min(1.0, 1.0 - pingPenalty - varPenalty));
    }

    /** Cross-family correlation multiplier: 1.00x (1), 1.25x (2), 1.45x (3+). */
    public static double correlationMultiplier(int activeCheatFamilies) {
        if (activeCheatFamilies >= 3) return 1.45;
        if (activeCheatFamilies == 2) return 1.25;
        return 1.00;
    }

    /** Maps a normalized 0-100 score to a human-readable confidence tier. */
    public static Tier tierOf(double score) {
        if (score >= 90.0) return Tier.CONFIRMED;
        if (score >= 75.0) return Tier.HIGH;
        if (score >= 50.0) return Tier.SUSPICIOUS;
        if (score >= 25.0) return Tier.WATCH;
        return Tier.CLEAN;
    }

    /** Delegates canonical check classification to {@link CheckTaxonomy}. */
    public static CheckTaxonomy.Family classifyFamily(String name) {
        return CheckTaxonomy.classify(name);
    }

    /** Stores a player's latest forensic report in the bounded shadow registry (evicts oldest at 512). */
    public static synchronized void putShadowReport(UUID playerId, String report) {
        if (playerId == null || report == null) return;
        long now = System.currentTimeMillis();
        SHADOW_REPORTS.put(playerId, new ShadowEntry(report, now));
        if (SHADOW_REPORTS.size() > MAX_SHADOW_REPORTS) {
            UUID oldestId = null;
            long oldestMs = Long.MAX_VALUE;
            for (Map.Entry<UUID, ShadowEntry> entry : SHADOW_REPORTS.entrySet()) {
                if (entry.getValue().updatedMs < oldestMs) {
                    oldestMs = entry.getValue().updatedMs;
                    oldestId = entry.getKey();
                }
            }
            if (oldestId != null) {
                SHADOW_REPORTS.remove(oldestId);
            }
        }
    }

    /** Fetches the latest stored shadow forensic report for a player, or {@code null} if absent. */
    public static synchronized String getShadowReport(UUID playerId) {
        if (playerId == null) return null;
        ShadowEntry entry = SHADOW_REPORTS.get(playerId);
        return entry != null ? entry.report : null;
    }

    /** Removes a player's stored shadow forensic report. */
    public static synchronized void removeShadowReport(UUID playerId) {
        if (playerId != null) {
            SHADOW_REPORTS.remove(playerId);
        }
    }

    /**
     * Keeps per-player evidence bounded even if a future check/plugin supplies dynamic names.
     * The weakest current entry is evicted first; hard-evidence bookkeeping follows it.
     */
    private void trimChecksIfNeeded() {
        if (checks.size() < MAX_TRACKED_CHECKS) {
            return;
        }
        String weakestName = null;
        double weakestWeight = Double.POSITIVE_INFINITY;
        for (Map.Entry<String, CheckEvidence> entry : checks.entrySet()) {
            double candidate = entry.getValue().decayedWeight;
            if (candidate < weakestWeight) {
                weakestWeight = candidate;
                weakestName = entry.getKey();
            }
        }
        if (weakestName != null) {
            checks.remove(weakestName);
            hardChecks.remove(weakestName);
        }
    }

    private void recordPingInternal(int pingMs) {
        int clamped = Math.max(0, pingMs);
        if (!hasPingSample) {
            emaPingMs = clamped;
            emaJitterMs = 0.0;
            hasPingSample = true;
        } else {
            double delta = Math.abs(clamped - emaPingMs);
            emaPingMs = emaPingMs * 0.80 + clamped * 0.20;
            emaJitterMs = emaJitterMs * 0.75 + delta * 0.25;
        }
        lastPingMs = clamped;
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
        double factor = Math.pow(0.5, (double) dt / (double) halfLifeMs);
        Iterator<Map.Entry<String, CheckEvidence>> it = checks.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, CheckEvidence> entry = it.next();
            CheckEvidence ev = entry.getValue();
            ev.decayedWeight *= factor;
            if (ev.decayedWeight < EPSILON) {
                hardChecks.remove(entry.getKey());
                it.remove();
            }
        }
    }

    private int countActiveCheatFamiliesLocked() {
        Set<CheckTaxonomy.Family> active = new HashSet<>();
        for (CheckEvidence ev : checks.values()) {
            if (CheckTaxonomy.isCorroborating(ev.family) && ev.decayedWeight >= 1.5) {
                active.add(ev.family);
            }
        }
        return active.size();
    }

    private double computeScoreLocked() {
        double rawSum = 0.0;
        for (CheckEvidence ev : checks.values()) {
            if (ev.family == CheckTaxonomy.Family.SPAM) {
                rawSum += Math.min(2.0, ev.decayedWeight * 0.25);
            } else {
                rawSum += ev.decayedWeight;
            }
        }
        int activeFamilies = countActiveCheatFamiliesLocked();
        double effective = rawSum * correlationMultiplier(activeFamilies);
        double score = 100.0 * (1.0 - Math.exp(-effective / SCORE_SCALE));

        if (hardChecks.size() >= 2) {
            score = Math.max(score, 88.0);
        } else if (hardChecks.size() == 1) {
            score = Math.max(score, 52.0);
        }
        return Math.max(0.0, Math.min(100.0, score));
    }
}
