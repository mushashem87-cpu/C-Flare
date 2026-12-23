package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

/**
 * Back-and-forth aim jitter: visible killauras that rotate to the target and straight back every tick
 * produce large yaw deltas that alternate in sign (+a, -a, +a, -a ...). A human hand cannot reverse a
 * 12+ degree turn on five consecutive ticks while fighting.
 * (If this Grim build reports deltaYaw as an absolute value the check simply never fires.)
 */
@CheckData(name = "AimJitter", stableKey = "cflare.aim.jitter",
        description = "Rotation flips direction by large angles every tick during combat", decay = 0.02)
public class AimJitter extends Check implements RotationListener {
    private static final float MIN_DELTA = 12.0f;
    private static final int FLIPS_TO_FLAG = 5;
    private static final long ATTACK_WINDOW_MS = 1500L;

    private float prevDeltaYaw = 0.0f;
    private int flips = 0;
    private double buffer = 0.0;

    public AimJitter(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (AimExempt.isExempt(player)) {
            reset();
            return;
        }
        float dy = rotationUpdate.deltaYaw();
        boolean big = Math.abs(dy) >= MIN_DELTA;
        boolean flipped = big && Math.abs(prevDeltaYaw) >= MIN_DELTA && Math.signum(dy) == -Math.signum(prevDeltaYaw);

        if (flipped) {
            flips++;
        } else {
            flips = 0;
        }
        prevDeltaYaw = dy;

        if (flips >= FLIPS_TO_FLAG
                && player.checkManager.get(AimCombat.class).attackedWithin(ATTACK_WINDOW_MS)) {
            buffer += 1.0;
            if (buffer >= 2.0) {
                flag("flips=" + flips + " lastDelta=" + Math.round(dy));
                buffer = 0.75;
            }
            flips = 0;
        } else if (!flipped) {
            buffer = Math.max(0.0, buffer - 0.02);
        }
    }

    private void reset() {
        prevDeltaYaw = 0.0f;
        flips = 0;
    }
}
