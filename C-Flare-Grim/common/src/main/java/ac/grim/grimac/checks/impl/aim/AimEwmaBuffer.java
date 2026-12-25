package ac.grim.grimac.checks.impl.aim;

/**
 * Combined anti-false-positive scorer inspired by:
 * - MLSAC 2.1.7 BufferFormula (proportional growth & proportional decay)
 * - FlameAC 1.2.1 EWMA smoothing (alpha=0.35) + consecutive high-confidence streak gating
 */
public final class AimEwmaBuffer {
    private final double alpha;
    private final double alertThreshold;
    private final double decayThreshold;
    private final double growthMultiplier;
    private final double decayAmount;
    private final int requiredStreak;

    private double ewma = 0.0;
    private double buffer = 0.0;
    private int streak = 0;

    public AimEwmaBuffer(double alpha, double alertThreshold, double decayThreshold,
                         double growthMultiplier, double decayAmount, int requiredStreak) {
        this.alpha = alpha;
        this.alertThreshold = alertThreshold;
        this.decayThreshold = decayThreshold;
        this.growthMultiplier = growthMultiplier;
        this.decayAmount = decayAmount;
        this.requiredStreak = Math.max(1, requiredStreak);
    }

    /**
     * Feeds a normalized sample score in [0.0, 1.0].
     * @return true only when EWMA, proportional buffer, AND consecutive streak all agree.
     */
    public boolean push(double rawScore) {
        double p = Math.max(0.0, Math.min(1.0, rawScore));
        ewma = alpha * p + (1.0 - alpha) * ewma;

        if (p > alertThreshold) {
            buffer += (p - alertThreshold) * growthMultiplier;
            streak++;
        } else if (p < decayThreshold) {
            double ratio = decayThreshold <= 0.0 ? 1.0
                    : (decayThreshold - Math.min(decayThreshold, p)) / decayThreshold;
            buffer = Math.max(0.0, buffer - decayAmount * ratio);
            streak = Math.max(0, streak - 1);
        }

        if (ewma >= alertThreshold && streak >= requiredStreak && buffer >= 1.0) {
            buffer = Math.max(0.0, buffer - 0.85);
            streak = Math.max(0, requiredStreak - 1);
            return true;
        }
        return false;
    }

    public double ewma() {
        return ewma;
    }

    public double buffer() {
        return buffer;
    }

    public int streak() {
        return streak;
    }

    public void reset() {
        ewma = 0.0;
        buffer = 0.0;
        streak = 0;
    }
}
