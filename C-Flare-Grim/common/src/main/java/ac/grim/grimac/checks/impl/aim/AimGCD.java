package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.impl.aim.processor.AimProcessor;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;
import ac.grim.grimac.utils.math.GrimMath;

/**
 * Sensitivity / GCD consistency (the classic method used by Kauri, Vulcan and similar anticheats).
 * A real mouse moves the camera in whole "dots" of one fixed step (derived from the sensitivity setting).
 * Aim assist adds arbitrary offsets, so the pitch delta stops being a multiple of that step.
 *
 * Grim's {@link AimProcessor} estimates the step with +-1e-3 degree precision, so only SMALL deltas are
 * judged (where that precision gives an error well below the tolerance). Experimental: it is disabled unless
 * "experimental-checks: true" is set in config.yml. Smooth-camera mods (cinematic camera, zoom) can trigger it.
 */
@CheckData(name = "AimGCD", stableKey = "cflare.aim.gcd",
        description = "Rotation does not match the client's mouse sensitivity",
        experimental = true, decay = 0.02)
public class AimGCD extends Check implements RotationListener {
    private static final double TOLERANCE = 0.2;      // allowed distance from a whole number of dots
    private static final double MAX_PRECISION_ERROR = 50.0; // dp <= 50 * mode^2 keeps the estimate error < ~0.05 dots
    private static final double BUFFER_LIMIT = 12.0;
    private static final double BUFFER_AFTER_FLAG = 6.0;

    private double buffer;      // pitch
    private double yawBuffer;   // yaw

    public AimGCD(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (AimExempt.isExempt(player)) {
            return;
        }

        AimProcessor processor = player.checkManager.get(AimProcessor.class);

        // ---- pitch ----
        double modePitch = processor.modePitch;
        float deltaPitch = rotationUpdate.deltaPitchABS();
        // Skip clamped pitch (near +-90) and deltas that are too large for the estimated step to be trusted
        if (modePitch > GrimMath.MINIMUM_DIVISOR
                && Math.abs(rotationUpdate.newPitch()) < 89.9f
                && deltaPitch >= modePitch * 0.5
                && deltaPitch <= MAX_PRECISION_ERROR * modePitch * modePitch) {
            double dots = deltaPitch / modePitch;
            double error = Math.abs(dots - Math.rint(dots));
            if (error > TOLERANCE) {
                buffer += 1.0;
                if (buffer > BUFFER_LIMIT) {
                    flag("pitch dots=" + round(dots) + " error=" + round(error) + " step=" + round(modePitch));
                    buffer = BUFFER_AFTER_FLAG;
                }
            } else {
                buffer = Math.max(0.0, buffer - 0.25);
            }
        }

        // ---- yaw (same method, wrapped delta) ----
        double modeYaw = processor.modeYaw;
        float deltaYaw = Math.abs(AimCombat.wrapDegrees(rotationUpdate.deltaYaw()));
        if (modeYaw > GrimMath.MINIMUM_DIVISOR
                && deltaYaw >= modeYaw * 0.5
                && deltaYaw <= MAX_PRECISION_ERROR * modeYaw * modeYaw) {
            double dots = deltaYaw / modeYaw;
            double error = Math.abs(dots - Math.rint(dots));
            if (error > TOLERANCE) {
                yawBuffer += 1.0;
                if (yawBuffer > BUFFER_LIMIT) {
                    flag("yaw dots=" + round(dots) + " error=" + round(error) + " step=" + round(modeYaw));
                    yawBuffer = BUFFER_AFTER_FLAG;
                }
            } else {
                yawBuffer = Math.max(0.0, yawBuffer - 0.25);
            }
        }
    }

    private static String round(double value) {
        return String.valueOf(Math.round(value * 1000.0) / 1000.0);
    }
}
