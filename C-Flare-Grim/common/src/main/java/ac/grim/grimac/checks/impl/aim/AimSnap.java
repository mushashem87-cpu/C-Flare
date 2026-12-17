package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

import java.util.ArrayDeque;

/**
 * Snap-and-lock: the camera is still, jumps a huge angle in ONE tick right next to an attack, and is still again.
 * A human hand cannot go from a standstill to 25+ degrees in 50 ms (the mouse needs several ticks to accelerate and
 * to slow down), aim assist / aimbots can. Needs several snaps inside a time window before flagging.
 */
@CheckData(name = "AimSnap", stableKey = "cflare.aim.snap",
        description = "Camera snapped to a target in a single tick and stopped",
        decay = 0.02)
public class AimSnap extends Check implements RotationListener {
    private static final float SPIKE_MIN = 25.0f;          // degrees in one tick
    private static final float STILL_MAX = 1.0f;           // "not moving" before and after the spike
    private static final long ATTACK_WINDOW_MS = 600L;     // spike must be this close to an attack
    private static final long WINDOW_MS = 30_000L;         // snaps counted inside this window
    private static final int SNAPS_TO_FLAG = 3;

    private float prev2 = 0.0f;   // delta two ticks ago (normalized, abs)
    private float prev1 = 0.0f;   // delta one tick ago (the candidate spike)
    private boolean spikePending = false;
    private long spikeTime = 0L;
    private final ArrayDeque<Long> snaps = new ArrayDeque<>();

    public AimSnap(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (AimExempt.isExempt(player)) {
            reset();
            return;
        }

        float delta = Math.abs(AimCombat.wrapDegrees(rotationUpdate.deltaYaw()));
        long now = System.currentTimeMillis();

        // prev1 was the spike candidate, `delta` is the tick after it
        if (spikePending) {
            spikePending = false;
            if (delta <= STILL_MAX) {
                snaps.addLast(spikeTime);
                while (!snaps.isEmpty() && now - snaps.peekFirst() > WINDOW_MS) snaps.pollFirst();
                if (snaps.size() >= SNAPS_TO_FLAG) {
                    flag("snaps=" + snaps.size() + " spike=" + Math.round(prev1 * 10.0f) / 10.0f + "deg");
                    snaps.clear();
                }
            }
        }

        // is the CURRENT tick a spike that started from a standstill and happened during combat?
        if (delta >= SPIKE_MIN && prev1 <= STILL_MAX
                && player.checkManager.get(AimCombat.class).attackedWithin(ATTACK_WINDOW_MS)) {
            spikePending = true;
            spikeTime = now;
        }

        prev2 = prev1;
        prev1 = delta;
    }

    private void reset() {
        prev1 = 0.0f;
        prev2 = 0.0f;
        spikePending = false;
    }
}
