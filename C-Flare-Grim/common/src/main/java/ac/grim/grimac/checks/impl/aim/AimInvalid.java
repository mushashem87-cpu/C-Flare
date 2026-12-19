package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

/**
 * Hard guard against non-finite or impossible pitch/yaw rotations (|pitch| > 90, NaN, Infinity).
 */
@CheckData(name = "AimInvalid", stableKey = "cflare.aim.invalid",
        description = "Sent impossible or non-finite rotation values", decay = 0.0)
public class AimInvalid extends Check implements RotationListener {
    public AimInvalid(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (player.disableGrim) return;
        float yaw = rotationUpdate.getTo().getYaw();
        float pitch = rotationUpdate.getTo().getPitch();
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch) || Math.abs(pitch) > 90.0001f) {
            flag("yaw=" + yaw + " pitch=" + pitch);
        }
    }
}
