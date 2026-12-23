package ac.grim.grimac.checks.impl.aim;

/** Pure math helpers for smooth/predictive AimAssist detection (no Minecraft dependencies). */
public final class AimPredictMath {
    private AimPredictMath() {
    }

    /** Fraction of consecutive step pairs with monotonically decreasing magnitude (smooth easing deceleration). */
    public static double monotonicDecreaseRatio(float[] absDeltas) {
        if (absDeltas == null || absDeltas.length < 3) return 0.0;
        int dec = 0;
        for (int i = 1; i < absDeltas.length; i++) {
            if (absDeltas[i] <= absDeltas[i - 1] && absDeltas[i] > 0.05f) dec++;
        }
        return (double) dec / (absDeltas.length - 1);
    }

    /** Mean absolute jerk (third derivative proxy: |delta[i] - 2*delta[i-1] + delta[i-2]|). */
    public static double meanAbsJerk(float[] absDeltas) {
        if (absDeltas == null || absDeltas.length < 3) return 0.0;
        double sum = 0.0;
        int n = absDeltas.length - 2;
        for (int i = 2; i < absDeltas.length; i++) {
            sum += Math.abs(absDeltas[i] - 2.0 * absDeltas[i - 1] + absDeltas[i - 2]);
        }
        return sum / n;
    }

    /** Standard deviation of inter-attack intervals in milliseconds. */
    public static double intervalStdDev(long[] intervalsMs) {
        if (intervalsMs == null || intervalsMs.length < 2) return 9999.0;
        double mean = 0.0;
        for (long v : intervalsMs) mean += v;
        mean /= intervalsMs.length;
        double var = 0.0;
        for (long v : intervalsMs) {
            double d = v - mean;
            var += d * d;
        }
        return Math.sqrt(var / intervalsMs.length);
    }

    /** Mean of inter-attack intervals in milliseconds. */
    public static double intervalMean(long[] intervalsMs) {
        if (intervalsMs == null || intervalsMs.length == 0) return 0.0;
        double sum = 0.0;
        for (long v : intervalsMs) sum += v;
        return sum / intervalsMs.length;
    }
}
