package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

/**
 * Constant acceleration + yaw/pitch coupling detector (wired with AimCorrMath in update 30).
 * Keeps the linear-acceleration streak check and adds a 24-sample Spearman rank correlation check
 * between yaw and pitch deltas during combat (alert-only under Combat in punishments/en.yml).
 */
@CheckData(name = "AimLinear", stableKey = "cflare.aim.linear",
        description = "Rotation changes with constant acceleration or perfectly coupled yaw/pitch",
        decay = 0.02)
public class AimLinear extends Check implements RotationListener {
    private static final float MIN_DELTA = 1.0f;          // ignore tiny deltas (float noise)
    private static final float MIN_ACCEL = 0.05f;        // acceleration 0 is AimRepeat's job
    private static final float EPSILON = 2.0E-4f;        // difference between two accelerations
    private static final int REQUIRED = 7;               // equal accelerations in a row
    private static final long ATTACK_WINDOW_MS = 1500L;

    private static final int COUPLING_WINDOW = 24;
    private static final double MIN_ABS_RHO = 0.992;
    private static final double MAX_RATIO_CV = 0.08;

    private float last1;      // delta one tick ago
    private float lastAccel;  // acceleration one tick ago
    private int streak;

    private final double[] dYawHist = new double[COUPLING_WINDOW];
    private final double[] dPitchHist = new double[COUPLING_WINDOW];
    private int histCount = 0;
    private int histCursor = 0;

    public AimLinear(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (AimExempt.isExempt(player)) {
            streak = 0;
            histCount = 0;
            histCursor = 0;
            return;
        }

        float delta = AimCombat.wrapDegrees(rotationUpdate.deltaYaw());
        float deltaPitch = rotationUpdate.deltaPitch();
        float accel = delta - last1;

        boolean valid = Math.abs(delta) >= MIN_DELTA && Math.abs(last1) >= MIN_DELTA
                && Math.abs(accel) >= MIN_ACCEL
                && Math.abs(accel - lastAccel) < EPSILON;

        if (valid) {
            streak++;
        } else {
            streak = 0;
        }

        last1 = delta;
        lastAccel = accel;

        boolean inCombat = player.checkManager.get(AimCombat.class).attackedWithin(ATTACK_WINDOW_MS);
        if (streak >= REQUIRED && inCombat) {
            flag("streak=" + streak + " accel=" + Math.round(accel * 10000.0f) / 10000.0f);
            streak = REQUIRED / 2;
        }

        if (inCombat && Math.abs(delta) >= 0.05f && Math.abs(deltaPitch) >= 0.05f) {
            dYawHist[histCursor] = delta;
            dPitchHist[histCursor] = deltaPitch;
            histCursor = (histCursor + 1) % COUPLING_WINDOW;
            if (histCount < COUPLING_WINDOW) histCount++;

            if (histCount == COUPLING_WINDOW && histCursor % 6 == 0) {
                AimCorrMath.Coupling c = AimCorrMath.coupling(dYawHist, dPitchHist, COUPLING_WINDOW);
                if (AimCorrMath.perfectlyCoupled(c, MIN_ABS_RHO, MAX_RATIO_CV)) {
                    flag("coupling rho=" + Math.round(c.rho * 1000.0) / 1000.0
                            + " cv=" + Math.round(c.ratioCv * 1000.0) / 1000.0
                            + " n=" + c.n);
                    histCount = COUPLING_WINDOW / 2;
                }
            }
        }
    }
}
