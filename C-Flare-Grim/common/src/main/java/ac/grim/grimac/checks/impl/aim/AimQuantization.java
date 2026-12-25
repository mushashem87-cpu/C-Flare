package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

import java.util.Locale;

/**
 * Combat-only pitch GCD / quantization consistency check inspired by PrismaAC's AimQuantizationCheck
 * and MLSAC's RotationGcd.
 *
 * Legitimate mouse input always moves pitch in discrete multiples of the player's sensitivity step.
 * Smooth float-interpolated AimAssist/KillAura produces repeated sub-step remainders that break the GCD.
 * Uses AimEwmaBuffer to eliminate lag/sensitivity-change spikes. Marked experimental (alert-only).
 */
@CheckData(name = "AimQuantization", stableKey = "cflare.aim.quantization",
        description = "Non-quantized combat pitch steps violating mouse sensitivity GCD",
        experimental = true, decay = 0.025)
public class AimQuantization extends Check implements RotationListener {
    private static final double MIN_GCD = 0.004;
    private static final double MAX_GCD = 1.5;

    private final AimEwmaBuffer scorer = new AimEwmaBuffer(0.32, 0.78, 0.25, 1.85, 0.28, 4);
    private double lastDeltaPitch = 0.0;
    private double stableGcd = 0.0;
    private int stableCount = 0;
    private int exemptTicks = 0;

    public AimQuantization(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (player.packetStateData.lastPacketWasTeleport
                || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate
                || player.compensatedEntities.self.getRiding() != null) {
            exemptTicks = 5;
            lastDeltaPitch = 0.0;
            stableCount = 0;
            return;
        }
        if (exemptTicks > 0) {
            exemptTicks--;
            return;
        }

        double pitch = rotationUpdate.newPitch();
        double dp = Math.abs(pitch - rotationUpdate.oldPitch());
        double dy = Math.abs(AimCombat.wrapDegrees(rotationUpdate.newYaw() - rotationUpdate.oldYaw()));

        if (dp < 0.12 || dp > 28.0 || dy < 0.10 || Math.abs(pitch) >= 89.5) {
            return;
        }

        AimCombat combat = player.checkManager.get(AimCombat.class);
        if (combat == null || !combat.attackedWithin(1500L)) {
            scorer.push(0.0);
            lastDeltaPitch = dp;
            return;
        }

        if (lastDeltaPitch > 0.12) {
            double g = gcd(dp, lastDeltaPitch);
            if (g >= MIN_GCD && g <= MAX_GCD) {
                if (stableGcd > 0.0 && Math.abs(g - stableGcd) <= Math.max(0.0025, stableGcd * 0.08)) {
                    stableCount = Math.min(20, stableCount + 1);
                    stableGcd = stableGcd * 0.7 + g * 0.3;
                } else {
                    // Check if current step breaks the established sensitivity GCD
                    if (stableCount >= 4 && stableGcd >= MIN_GCD) {
                        double rem = Math.abs(dp - Math.round(dp / stableGcd) * stableGcd);
                        double ratio = rem / stableGcd;
                        boolean bad = ratio > 0.22 && ratio < 0.78 && rem > 0.003;
                        if (scorer.push(bad ? 0.90 : 0.05) && bad) {
                            flag(String.format(Locale.US, "gcd=%.4f dp=%.4f rem=%.4f ewma=%.2f",
                                    stableGcd, dp, rem, scorer.ewma()));
                        }
                    } else {
                        stableGcd = g;
                        stableCount = 1;
                    }
                }
            } else if (stableCount >= 4 && stableGcd >= MIN_GCD) {
                // Collapsed GCD during active combat (classic float interpolation signature)
                if (scorer.push(0.86)) {
                    flag(String.format(Locale.US, "collapse gcd=%.5f base=%.4f dp=%.4f ewma=%.2f",
                            g, stableGcd, dp, scorer.ewma()));
                }
            } else {
                scorer.push(0.05);
            }
        }
        lastDeltaPitch = dp;
    }

    private static double gcd(double a, double b) {
        double x = Math.max(a, b);
        double y = Math.min(a, b);
        if (y < 1.0e-5) return 0.0;
        for (int i = 0; i < 24 && y > 1.0e-4; i++) {
            double r = x % y;
            x = y;
            y = r;
        }
        return x;
    }
}
