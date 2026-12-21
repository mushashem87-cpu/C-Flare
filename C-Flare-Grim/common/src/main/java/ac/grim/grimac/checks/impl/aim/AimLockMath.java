package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.utils.math.StatMath;

/**
 * Target-relative aim "convergence" statistics (pure math, no Minecraft imports).
 * <p>
 * Model: with {@code e = targetBearing - viewAngle} (what the camera still has to travel) a smoothing aim assist is a
 * proportional controller, {@code d(t) = a * e(t - lag)} with a constant gain a in (0, 1]. That has three measurable
 * consequences that do NOT depend on the exact (latency compensated) target position, because a constant offset or a
 * constant time shift only moves the fitted intercept / lag:
 * <ol>
 *     <li>the linear fit of the camera step d on the error e is almost perfect (high R^2), a human scatters around it
 *     (bell shaped velocity profile, reaction delay, corrective sub-movements, tremor);</li>
 *     <li>the camera never moves AWAY from the target ("overshoot absence"): the sign of d equals the sign of e on
 *     (nearly) every responsive tick, a human moves the wrong way during corrections;</li>
 *     <li>the camera answers on every tick in which the error is meaningful.</li>
 * </ol>
 * Every number is in degrees / degrees per tick. Arrays are oldest first and tick aligned (ticks without a rotation
 * packet repeat the previous angle).
 */
public final class AimLockMath {
    /** Errors below this are inside the noise floor of the server side target position. */
    public static final double ACTIVE_ERR_DEG = 0.6;
    /** Camera steps below this count as "did not move". */
    public static final double RESP_MIN_DEG = 0.05;
    public static final int MIN_ACTIVE = 24;
    /** The error must have swept at least this range, otherwise the regression has nothing to explain. */
    public static final double MIN_ERR_RANGE_DEG = 3.0;

    private AimLockMath() {
    }

    public static final class Result {
        public boolean enough;
        public int lag;
        public int activeYaw;
        public double r2Yaw;
        public double gainYaw;
        /** Fraction of active ticks on which the camera moved at all. */
        public double respYaw;
        /** Fraction of responsive ticks on which the camera moved AWAY from the target. */
        public double wrongYaw;
        public double errRangeYaw;
        public boolean pitchValid;
        public double r2Pitch;
        public double gainPitch;
    }

    public static Result evaluate(double[] viewYaw, double[] viewPitch, double[] tgtYaw, double[] tgtPitch, int n, int maxLag) {
        Result res = new Result();
        if (n < MIN_ACTIVE + maxLag + 2) return res;

        double[] eY = new double[n];
        double[] eP = new double[n];
        double[] dY = new double[n];
        double[] dP = new double[n];
        for (int i = 0; i < n; i++) {
            eY[i] = StatMath.wrap180(tgtYaw[i] - viewYaw[i]);
            eP[i] = tgtPitch[i] - viewPitch[i];
            if (i > 0) {
                dY[i] = StatMath.wrap180(viewYaw[i] - viewYaw[i - 1]);
                dP[i] = viewPitch[i] - viewPitch[i - 1];
            }
        }

        double[] x = new double[n];
        double[] y = new double[n];
        double bestR2 = -1.0;
        int bestLag = 1;
        for (int lag = 1; lag <= maxLag; lag++) {
            int k = 0;
            for (int i = lag; i < n; i++) {
                double e = eY[i - lag];
                if (Math.abs(e) < ACTIVE_ERR_DEG) continue;
                x[k] = e;
                y[k] = dY[i];
                k++;
            }
            if (k < MIN_ACTIVE) continue;
            StatMath.Fit fit = StatMath.linearFit(x, y, k);
            if (fit.r2 > bestR2) {
                bestR2 = fit.r2;
                bestLag = lag;
            }
        }
        if (bestR2 < 0.0) return res;

        // Recompute everything for the chosen lag
        int k = 0;
        int responsive = 0;
        int wrong = 0;
        double minE = Double.MAX_VALUE;
        double maxE = -Double.MAX_VALUE;
        for (int i = bestLag; i < n; i++) {
            double e = eY[i - bestLag];
            if (Math.abs(e) < ACTIVE_ERR_DEG) continue;
            x[k] = e;
            y[k] = dY[i];
            k++;
            minE = Math.min(minE, e);
            maxE = Math.max(maxE, e);
            if (Math.abs(dY[i]) >= RESP_MIN_DEG) {
                responsive++;
                if ((dY[i] > 0.0) != (e > 0.0)) wrong++;
            }
        }
        StatMath.Fit fitYaw = StatMath.linearFit(x, y, k);
        res.lag = bestLag;
        res.activeYaw = k;
        res.r2Yaw = fitYaw.r2;
        res.gainYaw = fitYaw.slope;
        res.respYaw = k == 0 ? 0.0 : (double) responsive / k;
        res.wrongYaw = responsive == 0 ? 1.0 : (double) wrong / responsive;
        res.errRangeYaw = maxE - minE;
        res.enough = k >= MIN_ACTIVE && res.errRangeYaw >= MIN_ERR_RANGE_DEG;

        int kp = 0;
        double minP = Double.MAX_VALUE;
        double maxP = -Double.MAX_VALUE;
        for (int i = bestLag; i < n; i++) {
            double e = eP[i - bestLag];
            if (Math.abs(e) < ACTIVE_ERR_DEG) continue;
            x[kp] = e;
            y[kp] = dP[i];
            kp++;
            minP = Math.min(minP, e);
            maxP = Math.max(maxP, e);
        }
        if (kp >= 12 && maxP - minP >= 1.5) {
            StatMath.Fit fitPitch = StatMath.linearFit(x, y, kp);
            res.pitchValid = true;
            res.r2Pitch = fitPitch.r2;
            res.gainPitch = fitPitch.slope;
        }
        return res;
    }

    /**
     * @param maxLag   largest camera reaction lag (ticks) a lock may have; a human's visuo-motor delay is longer
     * @param minR2    required R^2 of the yaw fit (pitch needs minR2 - 0.15 when it is measurable)
     * @param maxWrong largest tolerated share of "moved away from the target" ticks
     */
    public static boolean looksLocked(Result r, int maxLag, double minR2, double maxWrong, double minResp) {
        if (r == null || !r.enough) return false;
        if (r.lag > maxLag) return false;
        if (r.gainYaw < 0.04 || r.gainYaw > 1.2) return false;
        if (r.r2Yaw < minR2 || r.wrongYaw > maxWrong || r.respYaw < minResp) return false;
        return !r.pitchValid || (r.gainPitch > 0.0 && r.r2Pitch >= minR2 - 0.15);
    }
}
