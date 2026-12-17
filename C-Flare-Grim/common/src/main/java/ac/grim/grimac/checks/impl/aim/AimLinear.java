package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

/**
 * Constant acceleration: every tick the yaw delta grows (or shrinks) by exactly the same amount, for many ticks.
 * A mouse is noisy (whole "dots" of the sensitivity step, uneven hand speed), a script that rotates with a
 * linear ramp is not. AimRepeat covers the "acceleration = 0" case, this covers "acceleration = constant".
 */
@CheckData(name = "AimLinear", stableKey = "cflare.aim.linear",
        description = "Rotation changes with a perfectly constant acceleration",
        decay = 0.02)
public class AimLinear extends Check implements RotationListener {
    private static final float MIN_DELTA = 1.0f;          // ignore tiny deltas (float noise)
    private static final float MIN_ACCEL = 0.05f;        // acceleration 0 is AimRepeat's job
    private static final float EPSILON = 2.0E-4f;        // difference between two accelerations
    private static final int REQUIRED = 7;               // equal accelerations in a row
    private static final long ATTACK_WINDOW_MS = 1500L;

    private float last1;      // delta one tick ago
    private float lastAccel;  // acceleration one tick ago
    private int streak;

    public AimLinear(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (AimExempt.isExempt(player)) {
            streak = 0;
            return;
        }

        float delta = AimCombat.wrapDegrees(rotationUpdate.deltaYaw());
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

        if (streak >= REQUIRED && player.checkManager.get(AimCombat.class).attackedWithin(ATTACK_WINDOW_MS)) {
            flag("streak=" + streak + " accel=" + Math.round(accel * 10000.0f) / 10000.0f);
            streak = REQUIRED / 2;
        }
    }
}
