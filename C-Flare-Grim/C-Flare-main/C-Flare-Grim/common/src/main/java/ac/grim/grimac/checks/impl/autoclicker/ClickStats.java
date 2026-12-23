package ac.grim.grimac.checks.impl.autoclicker;

/** Pure statistics for the auto clicker checks (no Minecraft classes, unit tested on their own). */
public final class ClickStats {
    private ClickStats() {
    }

    public static double mean(int[] values, int length) {
        if (length <= 0) return 0.0;
        double sum = 0.0;
        for (int i = 0; i < length; i++) sum += values[i];
        return sum / length;
    }

    /** Population standard deviation. */
    public static double standardDeviation(int[] values, int length) {
        if (length <= 1) return 0.0;
        double mean = mean(values, length);
        double sum = 0.0;
        for (int i = 0; i < length; i++) {
            double d = values[i] - mean;
            sum += d * d;
        }
        return Math.sqrt(sum / length);
    }

    /** Number of distinct values (delays are small ints, so a tiny scan is enough). */
    public static int distinct(int[] values, int length) {
        int count = 0;
        for (int i = 0; i < length; i++) {
            boolean seen = false;
            for (int j = 0; j < i; j++) {
                if (values[j] == values[i]) {
                    seen = true;
                    break;
                }
            }
            if (!seen) count++;
        }
        return count;
    }

    /** Clicks per second from a number of clicks in a number of ticks (20 ticks = 1 second). */
    public static double cps(int clicks, int ticks) {
        return ticks <= 0 ? 0.0 : clicks * 20.0 / ticks;
    }
}
