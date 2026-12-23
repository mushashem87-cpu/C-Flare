package ac.grim.grimac.checks.impl.aim;

/**
 * Mouse step ("sensitivity lattice") statistics (pure math, no Minecraft imports).
 * <p>
 * A vanilla mouse produces rotation deltas that are integer multiples of ONE step for both axes
 * ({@code step = (0.6 * s + 0.2)^3 * 8 * 0.15} degrees). Touch / controller / emulated input has no lattice, so the
 * checks built on this class judge a player only AFTER his own non-combat movement proved that a clean lattice exists
 * (baseline), and then compare what happens during combat against that baseline:
 * <ul>
 *     <li>{@link AlignWindow}: share of deltas that sit on the lattice (human input: ~100 %, rotation added by a
 *     cheat that is not quantised to the player's step: far below);</li>
 *     <li>{@link #stepsConflict}: yaw and pitch steps of one vanilla mouse are identical, a mismatch that is not an
 *     integer ratio (estimator artefact) means synthetic rotations;</li>
 *     <li>{@link #clusterShare}: share of the two most frequent quantised deltas (smoothing / replayed rotations).</li>
 * </ul>
 */
public final class AimQuantMath {
    /** A delta is "aligned" when delta / step is within this distance of an integer. */
    public static final double ALIGN_TOL = 0.12;
    /** Steps below this are not usable estimates. */
    public static final double MIN_STEP = 1.0E-3;

    private AimQuantMath() {
    }

    public static boolean aligned(double delta, double step) {
        if (step < MIN_STEP) return true; // no information: never counts as anomalous
        double dots = Math.abs(delta) / step;
        return Math.abs(dots - Math.rint(dots)) <= ALIGN_TOL;
    }

    /** Rolling share of aligned samples. */
    public static final class AlignWindow {
        private final boolean[] ring;
        private int head;
        private int size;
        private int alignedCount;

        public AlignWindow(int capacity) {
            this.ring = new boolean[Math.max(1, capacity)];
        }

        public void add(boolean isAligned) {
            if (size == ring.length) {
                if (ring[head]) alignedCount--;
            } else {
                size++;
            }
            ring[head] = isAligned;
            if (isAligned) alignedCount++;
            head = (head + 1) % ring.length;
        }

        public int size() {
            return size;
        }

        public double fraction() {
            return size == 0 ? 1.0 : (double) alignedCount / size;
        }

        public void clear() {
            head = 0;
            size = 0;
            alignedCount = 0;
        }
    }

    /**
     * True when two lattice steps that must be equal on a vanilla mouse differ by more than 2 % and the ratio is not
     * an integer (a GCD estimator that locks onto a sub-multiple or multiple of the real step is an artefact, not a cheat).
     */
    public static boolean stepsConflict(double stepYaw, double stepPitch) {
        if (stepYaw < MIN_STEP || stepPitch < MIN_STEP) return false;
        double hi = Math.max(stepYaw, stepPitch);
        double lo = Math.min(stepYaw, stepPitch);
        double ratio = hi / lo;
        double nearest = Math.rint(ratio);
        if (nearest >= 2.0 && Math.abs(ratio - nearest) < 0.01 * nearest) return false;
        return (hi - lo) / hi > 0.02;
    }

    /**
     * Share of the n deltas taken by the two most frequent quantised values (|delta| / step rounded), together with
     * how many distinct values were seen. Only deltas of at least {@code minDots} dots are used.
     *
     * @return {share, distinct, used}
     */
    public static double[] clusterShare(double[] deltas, int n, double step, int minDots) {
        if (step < MIN_STEP) return new double[]{0.0, 0.0, 0.0};
        int[] hist = new int[512];
        int used = 0;
        for (int i = 0; i < n; i++) {
            int dots = (int) Math.rint(Math.abs(deltas[i]) / step);
            if (dots < minDots) continue;
            hist[Math.min(dots, 511)]++;
            used++;
        }
        if (used == 0) return new double[]{0.0, 0.0, 0.0};
        int first = 0;
        int second = 0;
        int distinct = 0;
        for (int c : hist) {
            if (c <= 0) continue;
            distinct++;
            if (c > first) {
                second = first;
                first = c;
            } else if (c > second) {
                second = c;
            }
        }
        return new double[]{(double) (first + second) / used, distinct, used};
    }
}
