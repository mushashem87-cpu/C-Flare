package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

import java.util.Locale;

/**
 * Smart combat-only rounded-rotation flaw detector inspired by PrismaAC's AimRoundingCheck.
 * Unlike naive "pitch % 0.01 == 0" checks (which false-flag 100% sensitivity, teleports, and ±90 clamps),
 * this check requires:
 *   - Active combat window (AimCombat within 1500ms)
 *   - Non-clamped pitch strictly inside (-89.5, 89.5) and not exactly 0.0
 *   - Pitch delta not matching the common 100% sensitivity quantum (0.15 deg)
 *   - Sustained streak via AimEwmaBuffer (EWMA + proportional buffer)
 * Marked experimental (alert-only).
 */
@CheckData(name = "AimRounding", stableKey = "cflare.aim.rounding",
        description = "Sustained rounded cheat pitch values during combat",
        experimental = true, decay = 0.025)
public class AimRounding extends Check implements RotationListener {
    private static final double EPS = 1.0e-4;
    private static final double DEFAULT_100_QUANTUM = 0.15;

    private final AimEwmaBuffer scorer = new AimEwmaBuffer(0.30, 0.78, 0.35, 1.5, 0.25, 4);
    private int exemptTicks = 0;

    public AimRounding(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (player.packetStateData.lastPacketWasTeleport
                || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate
                || player.compensatedEntities.self.getRiding() != null) {
            exemptTicks = 5;
            return;
        }
        if (exemptTicks > 0) {
            exemptTicks--;
            return;
        }

        double pitch = rotationUpdate.newPitch();
        double dp = Math.abs(pitch - rotationUpdate.oldPitch());
        double dy = Math.abs(AimCombat.wrapDegrees(rotationUpdate.newYaw() - rotationUpdate.oldYaw()));

        if (dp < 0.25 || dy < 0.25 || Math.abs(pitch) >= 89.5 || Math.abs(pitch) < 0.05) {
            return;
        }

        AimCombat combat = player.checkManager.getPrePredictionCheck(AimCombat.class);
        if (combat == null || !combat.attackedWithin(1500L)) {
            scorer.push(0.0);
            return;
        }

        // Ignore multiples of 0.15 deg (standard 100% mouse sensitivity produces clean 2-decimal steps).
        if (isMultiple(dp, DEFAULT_100_QUANTUM, 0.002)) {
            scorer.push(0.15);
            return;
        }

        boolean roundedPitch = isMultiple(Math.abs(pitch), 0.01, EPS);
        boolean roundedDelta = isMultiple(dp, 0.01, EPS);
        double score = (roundedPitch && roundedDelta) ? 0.90 : 0.05;

        if (scorer.push(score)) {
            flagAndAlert(String.format(Locale.US, "pitch=%.4f dp=%.4f ewma=%.2f",
                    pitch, dp, scorer.ewma()));
        }
    }

    private static boolean isMultiple(double value, double step, double tol) {
        double rem = Math.abs(value - Math.round(value / step) * step);
        return rem <= tol;
    }
}
