package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

/**
 * Polar/Intave-style detector for smooth & predictive AimAssist (e.g. DoomsDay AimAssist Prediction/Sensitivity).
 * <p>
 * Unlike blatant snap killaura, smooth AimAssist pulls the crosshair cleanly toward the target every tick.
 * This leaves two unnatural signatures during active combat turns:
 * 1) Abnormally low jerk (smooth robotic curve lacking human hand tremor/micro-correction)
 * 2) Sustained monotonic deceleration / easing ratios while tracking a moving target.
 * <p>
 * update 25: this is a rotation-only heuristic, so it cannot tell a smooth assist from a smooth thumb drag. The
 * zero-pitch clause (a horizontal-only drag is the normal touch gesture) was removed, the window now only holds
 * CONSECUTIVE ticks (it is cleared out of combat, when a tick leaves the 1.2..25 deg band and when more than 80 ms
 * pass between two samples), and the punishment config keeps it alert-only (it still feeds ThreatShield).
 * The target-relative AimAssistLock v2 is the check that is allowed to ban.
 */
@CheckData(name = "AimAssistTracker", stableKey = "cflare.aim.smooth_assist",
        description = "Combat rotation shows smooth predictive easing / low-jerk tracking", decay = 0.02)
public class AimAssistTracker extends Check implements RotationListener {
    private static final int WINDOW = 14;
    private static final float MIN_YAW = 1.2f;
    private static final float MAX_YAW = 25.0f;
    private static final long ATTACK_WINDOW_MS = 1000L;
    /** Two consecutive client ticks are ~50 ms apart; a skipped tick (no rotation) shows up as ~100 ms. */
    private static final long MAX_SAMPLE_GAP_MS = 80L;

    private final float[] yawWindow = new float[WINDOW];
    private int count = 0;
    private int cursor = 0;
    private long lastSampleMs = 0L;
    private double buffer = 0.0;

    public AimAssistTracker(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (AimExempt.isExempt(player)) {
            buffer = Math.max(0.0, buffer - 0.25);
            resetWindow();
            return;
        }
        if (!player.checkManager.get(AimCombat.class).attackedWithin(ATTACK_WINDOW_MS)) {
            resetWindow();
            return;
        }

        float dy = Math.abs(rotationUpdate.deltaYaw());
        if (dy < MIN_YAW || dy > MAX_YAW) {
            resetWindow();
            return;
        }
        long now = System.currentTimeMillis();
        if (lastSampleMs != 0L && now - lastSampleMs > MAX_SAMPLE_GAP_MS) {
            resetWindow();
        }
        lastSampleMs = now;

        yawWindow[cursor] = dy;
        cursor = (cursor + 1) % WINDOW;
        if (count < WINDOW) count++;

        if (count < WINDOW || cursor % 4 != 0) return;

        // Reorder oldest -> newest for derivative/jerk accuracy
        float[] orderedYaw = new float[WINDOW];
        for (int i = 0; i < WINDOW; i++) {
            orderedYaw[i] = yawWindow[(cursor + i) % WINDOW];
        }

        double jerk = AimPredictMath.meanAbsJerk(orderedYaw);
        double decel = AimPredictMath.monotonicDecreaseRatio(orderedYaw);

        boolean smoothAssist = jerk <= 0.78 && decel >= 0.48;

        if (smoothAssist) {
            buffer += 1.0;
            if (buffer >= 2.0) {
                flag("jerk=" + Math.round(jerk * 100.0) / 100.0
                        + " decel=" + Math.round(decel * 100) + "%");
                buffer = 0.6;
            }
        } else {
            buffer = Math.max(0.0, buffer - 0.35);
        }
    }

    private void resetWindow() {
        count = 0;
        cursor = 0;
    }
}
