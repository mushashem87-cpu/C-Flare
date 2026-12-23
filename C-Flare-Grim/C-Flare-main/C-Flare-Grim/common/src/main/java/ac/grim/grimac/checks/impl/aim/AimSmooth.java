package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

/**
 * Constant ratio (exponential smoothing): aim assist that moves a fixed fraction of the remaining angle every tick
 * produces yaw deltas where delta[n] / delta[n-1] is the same number again and again. Human deltas never keep the
 * same ratio for several ticks in a row. Ratio 1 (equal deltas) is AimRepeat's job and is skipped here.
 */
@CheckData(name = "AimSmooth", stableKey = "cflare.aim.smooth",
        description = "Rotation shrinks/grows by a constant ratio every tick",
        decay = 0.02)
public class AimSmooth extends Check implements RotationListener {
    private static final float MIN_DELTA = 1.0f;
    private static final double RATIO_EPSILON = 5.0E-4;
    private static final double NOT_ONE = 0.01;          // |ratio - 1| must be bigger than this
    private static final int REQUIRED = 5;               // equal ratios in a row
    private static final long ATTACK_WINDOW_MS = 1500L;

    private float last1;
    private double lastRatio;
    private int streak;

    public AimSmooth(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (AimExempt.isExempt(player)) {
            streak = 0;
            return;
        }

        float delta = AimCombat.wrapDegrees(rotationUpdate.deltaYaw());
        boolean usable = Math.abs(delta) >= MIN_DELTA && Math.abs(last1) >= MIN_DELTA
                && Math.signum(delta) == Math.signum(last1);

        if (usable) {
            double ratio = delta / (double) last1;
            if (Math.abs(ratio - 1.0) > NOT_ONE && Math.abs(ratio - lastRatio) < RATIO_EPSILON) {
                streak++;
            } else {
                streak = 0;
            }
            lastRatio = ratio;
        } else {
            streak = 0;
            lastRatio = 0.0;
        }
        last1 = delta;

        if (streak >= REQUIRED && player.checkManager.get(AimCombat.class).attackedWithin(ATTACK_WINDOW_MS)) {
            flag("streak=" + streak + " ratio=" + Math.round(lastRatio * 10000.0) / 10000.0);
            streak = REQUIRED / 2;
        }
    }
}
