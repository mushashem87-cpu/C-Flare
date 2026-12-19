package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

import java.util.ArrayDeque;

/**
 * Snap-to-stop lock-on detector (KillAura / DoomsDay AimAssist).
 * Detects sudden large rotations (>= 18 deg) that immediately freeze to near-zero (< 0.25 deg)
 * right on an attack tick, without needing to snap back to origin like AimSilent.
 */
@CheckData(name = "AimSnappy", stableKey = "cflare.aim.snappy_lock",
        description = "Snapped rotation sharply and froze dead on a combat target", decay = 0.0)
public class AimSnappy extends Check implements RotationListener {
    private static final float SNAP_DEG = 18.0f;
    private static final float FREEZE_DEG = 0.25f;
    private static final long ATTACK_WINDOW_MS = 450L;
    private static final long WINDOW_MS = 18_000L;
    private static final int EVENTS_TO_FLAG = 3;

    private float prevDeltaYaw = 0.0f;
    private final ArrayDeque<Long> events = new ArrayDeque<>();

    public AimSnappy(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (AimExempt.isExempt(player)) {
            prevDeltaYaw = 0.0f;
            return;
        }
        float dy = Math.abs(rotationUpdate.deltaYaw());
        if (prevDeltaYaw >= SNAP_DEG && dy <= FREEZE_DEG
                && player.checkManager.get(AimCombat.class).attackedWithin(ATTACK_WINDOW_MS)) {
            long now = System.currentTimeMillis();
            events.addLast(now);
            while (!events.isEmpty() && now - events.peekFirst() > WINDOW_MS) events.pollFirst();
            if (events.size() >= EVENTS_TO_FLAG) {
                flag("snap=" + Math.round(prevDeltaYaw) + "->0 x" + events.size());
                events.clear();
            }
        }
        prevDeltaYaw = dy;
    }
}
