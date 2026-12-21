package ac.grim.grimac.utils.math;

/**
 * Small allocation-free statistics helpers for the C-Flare statistical checks.
 * <p>
 * No Minecraft / PacketEvents imports on purpose: the exact same class is compiled and simulated with plain javac,
 * so the numbers in IDEA.md come from the code that really ships.
 */
public final class StatMath {
    private StatMath() {
    }

    public static double mean(double[] a, int n) {
        if (n <= 0) return 0.0;
        double sum = 0.0;
        for (int i = 0; i < n; i++) sum += a[i];
        return sum / n;
    }

    /** Population variance. */
    public static double variance(double[] a, int n) {
        if (n <= 0) return 0.0;
        double m = mean(a, n);
        double sum = 0.0;
        for (int i = 0; i < n; i++) {
            double d = a[i] - m;
            sum += d * d;
        }
        return sum / n;
    }

    public static double std(double[] a, int n) {
        return Math.sqrt(variance(a, n));
    }

    /** Coefficient of variation, 0 when the mean is ~0. */
    public static double cv(double[] a, int n) {
        double m = mean(a, n);
        return Math.abs(m) < 1.0E-12 ? 0.0 : std(a, n) / Math.abs(m);
    }

    /** Pearson correlation of the first n pairs; 0 when either series is constant. */
    public static double pearson(double[] x, double[] y, int n) {
        if (n < 3) return 0.0;
        double mx = mean(x, n);
        double my = mean(y, n);
        double sxx = 0.0;
        double syy = 0.0;
        double sxy = 0.0;
        for (int i = 0; i < n; i++) {
            double dx = x[i] - mx;
            double dy = y[i] - my;
            sxx += dx * dx;
            syy += dy * dy;
            sxy += dx * dy;
        }
        if (sxx < 1.0E-12 || syy < 1.0E-12) return 0.0;
        return sxy / Math.sqrt(sxx * syy);
    }

    public static double median(double[] a, int n) {
        return percentile(a, n, 0.5);
    }

    /** Linear-interpolated percentile (p in 0..1) of the first n values. The input array is not modified. */
    public static double percentile(double[] a, int n, double p) {
        if (n <= 0) return 0.0;
        double[] copy = new double[n];
        System.arraycopy(a, 0, copy, 0, n);
        java.util.Arrays.sort(copy);
        double pos = Math.max(0.0, Math.min(1.0, p)) * (n - 1);
        int lo = (int) Math.floor(pos);
        int hi = Math.min(n - 1, lo + 1);
        double frac = pos - lo;
        return copy[lo] * (1.0 - frac) + copy[hi] * frac;
    }

    /** Wraps degrees to [-180, 180). */
    public static double wrap180(double degrees) {
        double d = degrees % 360.0;
        if (d >= 180.0) d -= 360.0;
        if (d < -180.0) d += 360.0;
        return d;
    }

    public static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    /** Ordinary least squares result of y = slope * x + intercept. r2 is 0 when either series is constant. */
    public static final class Fit {
        public double slope;
        public double intercept;
        public double r2;
        public int n;
    }

    public static Fit linearFit(double[] x, double[] y, int n) {
        Fit fit = new Fit();
        fit.n = n;
        if (n < 3) return fit;
        double mx = mean(x, n);
        double my = mean(y, n);
        double sxx = 0.0;
        double syy = 0.0;
        double sxy = 0.0;
        for (int i = 0; i < n; i++) {
            double dx = x[i] - mx;
            double dy = y[i] - my;
            sxx += dx * dx;
            syy += dy * dy;
            sxy += dx * dy;
        }
        if (sxx < 1.0E-12 || syy < 1.0E-12) return fit;
        fit.slope = sxy / sxx;
        fit.intercept = my - fit.slope * mx;
        fit.r2 = (sxy * sxy) / (sxx * syy);
        return fit;
    }

    /** Fixed capacity ring of doubles; index 0 is the OLDEST sample. */
    public static final class DoubleRing {
        private final double[] buf;
        private int head;
        private int size;

        public DoubleRing(int capacity) {
            this.buf = new double[Math.max(1, capacity)];
        }

        public void add(double v) {
            buf[head] = v;
            head = (head + 1) % buf.length;
            if (size < buf.length) size++;
        }

        public int size() {
            return size;
        }

        public int capacity() {
            return buf.length;
        }

        public boolean isFull() {
            return size == buf.length;
        }

        public double get(int i) {
            int start = (head - size + buf.length) % buf.length;
            return buf[(start + i) % buf.length];
        }

        public double newest() {
            return size == 0 ? 0.0 : buf[(head - 1 + buf.length) % buf.length];
        }

        public void clear() {
            head = 0;
            size = 0;
        }

        /** Copies oldest to newest into out and returns the number of copied values. */
        public int copyTo(double[] out) {
            int n = Math.min(size, out.length);
            int skip = size - n;
            for (int i = 0; i < n; i++) out[i] = get(skip + i);
            return n;
        }
    }
}
