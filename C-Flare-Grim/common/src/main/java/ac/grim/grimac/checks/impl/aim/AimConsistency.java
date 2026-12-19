package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

import java.util.Locale;

/**
 * Polar / Intave style yaw-vs-pitch decoupling check.
 * <p>
 * Catches smooth AimAssist / KillAura modules that smoothly rotate yaw toward a strafing target
 * while locking pitch flat (or moving yaw in unnaturally uniform increments without human vertical micro-drift)
 * during active combat. Skips known mobile / touch launcher brands where horizontal-only thumb drags are normal.
 */
@CheckData(name = "AimConsistency", stableKey = "cflare.aim.consistency",
        description = "Unnatural horizontal tracking with zero vertical drift during active combat", decay = 0.02)
public class AimConsistency extends Check implements RotationListener {
    private static final long ATTACK_WINDOW_MS = 1200L;
    private static final float MIN_YAW_DELTA = 1.8f;
    private static final float MAX_YAW_DELTA = 35.0f;
    private static final int STREAK_TO_FLAG = 22;

    private int flatYawStreak = 0;
    private double buffer = 0.0;

    public AimConsistency(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (AimExempt.isExempt(player) || isMobileOrLauncherBrand()) {
            flatYawStreak = 0;
            return;
        }
        if (!player.checkManager.get(AimCombat.class).attackedWithin(ATTACK_WINDOW_MS)) {
            flatYawStreak = 0;
            return;
        }

        float dyAbs = rotationUpdate.deltaYawABS();
        float dpAbs = rotationUpdate.deltaPitchABS();

        if (dyAbs >= MIN_YAW_DELTA && dyAbs <= MAX_YAW_DELTA && dpAbs == 0.0f) {
            flatYawStreak++;
            if (flatYawStreak >= STREAK_TO_FLAG) {
                buffer += 1.0;
                if (buffer >= 2.0) {
                    flag("flat-yaw-streak=" + flatYawStreak + " dy=" + Math.round(dyAbs * 10.0) / 10.0);
                    buffer = 0.75;
                }
                flatYawStreak = STREAK_TO_FLAG / 2;
            }
        } else if (dpAbs > 0.05f || dyAbs < 0.25f) {
            flatYawStreak = Math.max(0, flatYawStreak - 2);
            buffer = Math.max(0.0, buffer - 0.03);
        }
    }

    private boolean isMobileOrLauncherBrand() {
        try {
            String brand = player.getBrand();
            if (brand == null) return false;
            String b = brand.toLowerCase(Locale.ROOT);
            return b.contains("geyser") || b.contains("bedrock") || b.contains("pojav")
                    || b.contains("zalith") || b.contains("foldcraft") || b.contains("amethyst")
                    || b.contains("fcl") || b.contains("mcinabox");
        } catch (Throwable ignored) {
            return false;
        }
    }
}
