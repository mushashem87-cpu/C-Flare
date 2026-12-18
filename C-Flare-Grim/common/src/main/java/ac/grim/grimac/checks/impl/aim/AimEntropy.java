package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

/**
 * Polar-style statistical combat rotation analysis.
 * <p>
 * Even when an aimbot / automace mod rounds its angles to the player's exact mouse sensitivity GCD,
 * it leaves unnatural statistical signatures over a sliding window of fast combat turns:
 * - Abnormally high fraction of exact-zero pitch deltas while turning yaw quickly (horizontal lock)
 * - Unnaturally low Shannon entropy in pitch deltas during active combat tracking
 * <p>
 * Alert-only by default (low ThreatShield weight) so it reinforces other checks rather than punishing alone.
 */
@CheckData(name = "AimEntropy", stableKey = "cflare.aim.entropy",
        description = "Combat rotation shows unnatural statistical uniformity or pitch lock", decay = 0.03)
public class AimEntropy extends Check implements RotationListener {
    private static final int WINDOW = 28;
    private static final float MIN_YAW_TURN = 3.0f;
    private static final long ATTACK_WINDOW_MS = 1200L;

    private final float[] pitchWindow = new float[WINDOW];
    private final float[] yawWindow = new float[WINDOW];
    private int count = 0;
    private int cursor = 0;
    private double buffer = 0.0;

    public AimEntropy(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (AimExempt.isExempt(player)) return;
        if (!player.checkManager.get(AimCombat.class).attackedWithin(ATTACK_WINDOW_MS)) return;

        float dy = Math.abs(rotationUpdate.deltaYaw());
        float dp = Math.abs(rotationUpdate.deltaPitch());
        if (dy < MIN_YAW_TURN) return;

        yawWindow[cursor] = dy;
        pitchWindow[cursor] = dp;
        cursor = (cursor + 1) % WINDOW;
        if (count < WINDOW) count++;

        if (count < WINDOW) return;
        // Evaluate every 7 samples to avoid redundant work and duplicate spam
        if (cursor % 7 != 0) return;

        double zeroPitch = AimStats.zeroFraction(pitchWindow, 1.0E-4f);
        double pitchEntropy = AimStats.shannonEntropy(pitchWindow, 0.25f);
        double yawDup = AimStats.duplicateRatio(yawWindow);

        boolean suspicious = (zeroPitch >= 0.85 && pitchEntropy <= 0.65)
                || (pitchEntropy <= 0.35 && yawDup >= 0.35);

        if (suspicious) {
            buffer += 1.0;
            if (buffer >= 3.0) {
                flag("zPitch=" + Math.round(zeroPitch * 100) + "% H=" + Math.round(pitchEntropy * 100.0) / 100.0
                        + " dup=" + Math.round(yawDup * 100) + "%");
                buffer = 1.0;
            }
        } else {
            buffer = Math.max(0.0, buffer - 0.5);
        }
    }
}
