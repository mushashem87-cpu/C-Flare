package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

/**
 * Robotic rotation: a human mouse cannot produce the exact same large yaw delta many ticks in a row.
 * Experimental: disabled unless "experimental-checks: true" is set in config.yml.
 */
@CheckData(name = "AimRepeat", stableKey = "cflare.aim.repeat",
        description = "Repeated identical large rotation deltas",
        experimental = true, decay = 0.02)
public class AimRepeat extends Check implements RotationListener {
    private static final float MIN_DELTA = 3.0f;      // degrees per rotation packet
    private static final float EPSILON = 1.0E-6f;
    private static final int REQUIRED_REPEATS = 6;

    private float lastDeltaYaw;
    private int repeats;

    public AimRepeat(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (AimExempt.isExempt(player)) {
            repeats = 0;
            lastDeltaYaw = 0.0f;
            return;
        }

        float deltaYaw = rotationUpdate.deltaYaw();

        if (Math.abs(deltaYaw) > MIN_DELTA && Math.abs(deltaYaw - lastDeltaYaw) < EPSILON) {
            repeats++;
        } else {
            repeats = 0;
        }
        lastDeltaYaw = deltaYaw;

        if (repeats >= REQUIRED_REPEATS) {
            flag("repeats=" + repeats + " delta=" + Math.round(deltaYaw * 1000.0f) / 1000.0f);
            repeats = REQUIRED_REPEATS / 2;
        }
    }
}
