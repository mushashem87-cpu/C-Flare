package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.utils.math.StatMath;

/**
 * Yaw / pitch coupling statistics (pure math, no Minecraft imports).
 * <p>
 * A hand moves a mouse in two noisy, only loosely coupled channels: over a few dozen combat ticks the pairs
 * (dYaw, dPitch) scatter. A controller that feeds both axes from ONE error vector with fixed gains produces pairs that
 * lie on a straight line through the origin: Pearson correlation ~ 1 and a constant dPitch / dYaw ratio.
 * One straight diagonal sweep also does that, so the verdict is only meaningful over a window that is longer than any
 * single sweep (the check uses 40 qualifying ticks) and it is only applied to players with a proven mouse lattice.
 */
public final class AimCorrMath {
    private AimCorrMath() {
    }

    public static final class Coupling {
        public int n;
        /** Pearson correlation of signed (dYaw, dPitch). */
        public double rho;
        /** Coefficient of variation of dPitch / dYaw. */
        public double ratioCv;
        /** Share of pairs whose signs agree with the dominant sign of the ratio. */
        public double signShare;
    }

    /** Uses the first n pairs; the caller only passes ticks where both axes moved meaningfully. */
    public static Coupling coupling(double[] dYaw, double[] dPitch, int n) {
        Coupling c = new Coupling();
        c.n = n;
        if (n < 8) return c;
        c.rho = StatMath.pearson(dYaw, dPitch, n);
        double[] ratio = new double[n];
        int pos = 0;
        for (int i = 0; i < n; i++) {
            ratio[i] = dYaw[i] == 0.0 ? 0.0 : dPitch[i] / dYaw[i];
            if (ratio[i] > 0.0) pos++;
        }
        c.ratioCv = StatMath.cv(ratio, n);
        c.signShare = (double) Math.max(pos, n - pos) / n;
        return c;
    }

    public static boolean perfectlyCoupled(Coupling c, double minAbsRho, double maxRatioCv) {
        return c != null && c.n >= 8 && Math.abs(c.rho) >= minAbsRho && c.ratioCv <= maxRatioCv && c.signShare >= 0.97;
    }
}
