package ac.grim.grimac.checks.impl.aim;

import java.util.HashMap;
import java.util.Map;

/** Pure statistical helpers for combat rotation entropy / consistency analysis (no Minecraft deps). */
public final class AimStats {
    private AimStats() {
    }

    /** Shannon entropy (bits) of quantized rotation deltas using the given bin size (degrees). */
    public static double shannonEntropy(float[] samples, float binSize) {
        if (samples == null || samples.length == 0 || binSize <= 0.0f) return 0.0;
        Map<Integer, Integer> counts = new HashMap<>();
        for (float s : samples) {
            int bin = Math.round(s / binSize);
            counts.merge(bin, 1, Integer::sum);
        }
        double n = samples.length;
        double h = 0.0;
        for (int c : counts.values()) {
            double p = c / n;
            h -= p * (Math.log(p) / Math.log(2.0));
        }
        return h;
    }

    /** Fraction of samples where |sample| <= epsilon. */
    public static double zeroFraction(float[] samples, float epsilon) {
        if (samples == null || samples.length == 0) return 0.0;
        int zeros = 0;
        for (float s : samples) {
            if (Math.abs(s) <= epsilon) zeros++;
        }
        return (double) zeros / samples.length;
    }

    /** Population standard deviation of absolute sample magnitudes. */
    public static double stdDevAbs(float[] samples) {
        if (samples == null || samples.length == 0) return 0.0;
        double mean = 0.0;
        for (float s : samples) mean += Math.abs(s);
        mean /= samples.length;
        double var = 0.0;
        for (float s : samples) {
            double d = Math.abs(s) - mean;
            var += d * d;
        }
        return Math.sqrt(var / samples.length);
    }

    /** Fraction of consecutive pairs sharing the exact same rounded delta (within 1e-4). */
    public static double duplicateRatio(float[] samples) {
        if (samples == null || samples.length < 2) return 0.0;
        int dupes = 0;
        for (int i = 1; i < samples.length; i++) {
            if (Math.abs(samples[i] - samples[i - 1]) < 1.0E-4f) dupes++;
        }
        return (double) dupes / (samples.length - 1);
    }
}
