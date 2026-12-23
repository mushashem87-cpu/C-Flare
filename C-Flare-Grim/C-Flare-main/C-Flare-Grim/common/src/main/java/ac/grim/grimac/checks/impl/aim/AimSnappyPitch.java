package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

import java.util.ArrayDeque;

/**
 * Vertical twin of AimSnappy: a sudden large PITCH rotation (>= 14 deg) that freezes dead (< 0.12 deg)
 * right on an attack tick. Yaw-only lock-on detectors miss aim assists / auras that also correct the pitch.
 */
@CheckData(name = "AimSnappyPitch", stableKey = "cflare.aim.snappy_pitch",
        description = "Snapped pitch sharply and froze dead on a combat target", decay = 0.0)
public class AimSnappyPitch extends Check implements RotationListener {
    private static final float SNAP_DEG = 14.0f;
    private static final float FREEZE_DEG = 0.12f;
    private static final long ATTACK_WINDOW_MS = 450L;
    private static final long WINDOW_MS = 18_000L;
    private static final int EVENTS_TO_FLAG = 3;

    private float prevDeltaPitch = 0.0f;
    private final ArrayDeque<Long> events = new ArrayDeque<>();

    public AimSnappyPitch(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (AimExempt.isExempt(player)) {
            prevDeltaPitch = 0.0f;
            return;
        }
        float dp = Math.abs(rotationUpdate.deltaPitch());
        if (prevDeltaPitch >= SNAP_DEG && dp <= FREEZE_DEG
                && player.checkManager.get(AimCombat.class).attackedWithin(ATTACK_WINDOW_MS)) {
            long now = System.currentTimeMillis();
            events.addLast(now);
            while (!events.isEmpty() && now - events.peekFirst() > WINDOW_MS) events.pollFirst();
            if (events.size() >= EVENTS_TO_FLAG) {
                flag("snapPitch=" + Math.round(prevDeltaPitch) + "->0 x" + events.size());
                events.clear();
            }
        }
        prevDeltaPitch = dp;
    }
}
