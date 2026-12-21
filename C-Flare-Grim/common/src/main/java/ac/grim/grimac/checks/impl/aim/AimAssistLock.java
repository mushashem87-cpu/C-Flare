package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

import java.util.Locale;

/**
 * C-Flare AimAssistLock v2 (update 25).
 * <p>
 * Complements {@link ac.grim.grimac.checks.impl.combat.HoneypotBot} and {@link AimAssistTracker}.
 * Watches active combat rotations ({@code attackedWithin(1000 ms)}) for:
 * <ol>
 *   <li><b>Pull-and-Clamp</b>: a medium/large yaw turn that immediately settles into near-zero delta
 *       without human overshoot or rebound across repeated combat ticks.</li>
 *   <li><b>Low-Variance Magnet Tracking</b>: sustained combat yaw deltas with abnormally low coefficient
 *       of variation (constant-speed aim-assist pull) across a sliding window.</li>
 * </ol>
 * Includes touch/mobile launcher safety (Pojav, Zalith, FoldCraft, Amethyst, FCL, Geyser/Bedrock):
 * horizontal-only thumb drags never trigger the zero-pitch bonus rule, and buffer threshold is slightly higher.
 */
@CheckData(name = "AimAssistLock", stableKey = "cflare.aim.assist_lock",
        description = "Combat aim shows sticky pull-and-clamp or low-variance magnet tracking", decay = 0.02)
public class AimAssistLock extends Check implements RotationListener {
    private static final long ATTACK_WINDOW_MS = 1000L;
    private static final int WINDOW = 12;

    // Pull-and-clamp (snap then flat dead-stop with zero overshoot)
    private static final float PULL_MIN_YAW = 4.0f;
    private static final float PULL_MAX_YAW = 45.0f;
    private static final float CLAMP_MAX_YAW = 0.35f;

    // Low-variance magnet tracking
    private static final float MAGNET_MIN_MEAN = 2.0f;
    private static final float MAGNET_MAX_MEAN = 24.0f;
    private static final double MAGNET_MAX_CV = 0.24;

    private final float[] yawHist = new float[WINDOW];
    private final float[] pitchHist = new float[WINDOW];
    private int count = 0;
    private int cursor = 0;
    private float prevYaw = 0.0f;
    private float prevYawSigned = 0.0f;
    private int clampEvents = 0;
    private long lastClampMs = 0L;
    private double buffer = 0.0;

    public AimAssistLock(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (AimExempt.isExempt(player)) {
            buffer = Math.max(0.0, buffer - 0.3);
            clampEvents = 0;
            return;
        }
        if (!player.checkManager.get(AimCombat.class).attackedWithin(ATTACK_WINDOW_MS)) {
            clampEvents = 0;
            prevYaw = 0.0f;
            return;
        }

        boolean touchLauncher = isMobileOrLauncherBrand();
        double reqBuffer = touchLauncher ? 2.5 : 2.0;

        float signedDy = AimCombat.wrapDegrees(rotationUpdate.deltaYaw());
        float dy = Math.abs(signedDy);
        float dp = Math.abs(rotationUpdate.deltaPitch());

        // Rule 1: Pull-and-clamp (strong turn -> immediate zero-overshoot stop)
        long now = System.currentTimeMillis();
        if (now - lastClampMs > 12_000L) {
            clampEvents = 0;
        }
        boolean pulled = prevYaw >= PULL_MIN_YAW && prevYaw <= PULL_MAX_YAW;
        boolean clamped = dy <= CLAMP_MAX_YAW && dp <= 0.5f;
        boolean sameOrStopped = Math.signum(signedDy) == Math.signum(prevYawSigned) || dy < 0.05f;
        if (pulled && clamped && sameOrStopped) {
            clampEvents++;
            lastClampMs = now;
            if (clampEvents >= (touchLauncher ? 5 : 4)) {
                buffer += 1.0;
                clampEvents = 2;
                if (buffer >= reqBuffer) {
                    flag("pull-clamp prev=" + Math.round(prevYaw * 10.0f) / 10.0f
                            + "->0." + Math.round(dy * 100.0f) + (touchLauncher ? " [touch]" : ""));
                    buffer = 0.6;
                }
            }
        }

        prevYaw = dy;
        prevYawSigned = signedDy;

        // Rule 2: Low-variance magnet tracking
        if (dy < 0.9f || dy > 35.0f) return;

        yawHist[cursor] = dy;
        pitchHist[cursor] = dp;
        cursor = (cursor + 1) % WINDOW;
        if (count < WINDOW) count++;
        if (count < WINDOW || cursor % 3 != 0) return;

        double sum = 0.0;
        double sumSq = 0.0;
        int zeroPitchCount = 0;
        for (int i = 0; i < WINDOW; i++) {
            double v = yawHist[i];
            sum += v;
            sumSq += v * v;
            if (pitchHist[i] <= 0.05f) zeroPitchCount++;
        }
        double mean = sum / WINDOW;
        if (mean < MAGNET_MIN_MEAN || mean > MAGNET_MAX_MEAN) return;

        double variance = Math.max(0.0, (sumSq / WINDOW) - (mean * mean));
        double cv = Math.sqrt(variance) / mean;
        double zPitch = zeroPitchCount / (double) WINDOW;

        boolean strictMagnet = cv <= MAGNET_MAX_CV;
        boolean flatPitchMagnet = !touchLauncher && cv <= 0.34 && zPitch >= 0.72;

        if (strictMagnet || flatPitchMagnet) {
            buffer += 1.0;
            if (buffer >= reqBuffer) {
                flag("magnet-track mean=" + Math.round(mean * 10.0) / 10.0
                        + " cv=" + Math.round(cv * 100.0) / 100.0
                        + " zP=" + Math.round(zPitch * 100.0) + "%"
                        + (touchLauncher ? " [touch]" : ""));
                buffer = 0.65;
            }
        } else {
            buffer = Math.max(0.0, buffer - 0.35);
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
