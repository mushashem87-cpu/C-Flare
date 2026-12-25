package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

import java.util.Locale;

/**
 * 3-tick triplet rotation analysis inspired by PrismaAC's AimFactorCheck.
 * Catches two patterns human hands rarely produce during combat:
 *   Shape A: small -> HUGE -> small   (single-tick snap & immediate stop/return)
 *   Shape B: HUGE  -> still -> HUGE   (snap onto target, hit, snap back)
 *
 * Uses AimEwmaBuffer (MLSAC proportional buffer + FlameAC EWMA/streak) to eliminate lag spikes.
 * Marked experimental (alert-only) so legitimate high-sensitivity/mobile players are never auto-banned.
 */
@CheckData(name = "AimFactor", stableKey = "cflare.aim.factor",
        description = "3-tick combat snap/revert triplet pattern",
        experimental = true, decay = 0.03)
public class AimFactor extends Check implements RotationListener {
    private static final double SMALL_MAX = 2.0;
    private static final double STILL_MAX = 1.25;
    private static final double HUGE_MIN = 32.0;

    private final AimEwmaBuffer scorer = new AimEwmaBuffer(0.35, 0.72, 0.30, 1.85, 0.30, 3);
    private double first = 0.0;
    private double second = 0.0;
    private int filled = 0;
    private int exemptTicks = 0;

    public AimFactor(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (player.packetStateData.lastPacketWasTeleport
                || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate
                || player.compensatedEntities.self.getRiding() != null) {
            exemptTicks = 4;
            filled = 0;
            return;
        }
        if (exemptTicks > 0) {
            exemptTicks--;
            return;
        }

        double deltaYaw = Math.abs(AimCombat.wrapDegrees(rotationUpdate.newYaw() - rotationUpdate.oldYaw()));
        double deltaPitch = Math.abs(rotationUpdate.newPitch() - rotationUpdate.oldPitch());
        double delta = Math.hypot(deltaYaw, deltaPitch);

        if (filled < 2) {
            if (filled == 0) first = delta;
            else second = delta;
            filled++;
            return;
        }

        double a = first;
        double b = second;
        double c = delta;
        first = second;
        second = delta;

        AimCombat combat = player.checkManager.getPrePredictionCheck(AimCombat.class);
        if (combat == null || !combat.attackedWithin(1500L)) {
            scorer.push(0.0);
            return;
        }

        boolean shapeA = a <= SMALL_MAX && b >= HUGE_MIN && c <= SMALL_MAX;
        boolean shapeB = a >= HUGE_MIN && b <= STILL_MAX && c >= HUGE_MIN;

        double score = 0.0;
        String shape = "";
        if (shapeA) {
            score = Math.min(1.0, (b - HUGE_MIN) / 70.0 + 0.74);
            shape = "A";
        } else if (shapeB) {
            double peak = Math.max(a, c);
            score = Math.min(1.0, (peak - HUGE_MIN) / 65.0 + 0.78);
            shape = "B";
        }

        if (scorer.push(score) && !shape.isEmpty()) {
            flagAndAlert(String.format(Locale.US, "shape=%s d=%.1f/%.1f/%.1f ewma=%.2f",
                    shape, a, b, c, scorer.ewma()));
        }
    }
}
