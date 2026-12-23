package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

import java.util.ArrayDeque;

/**
 * Silent rotation (the "rotate for 1-3 ticks, act, restore the camera" trick of killaura / auto mace / async-locator mods).
 * <p>
 * Detects:
 * 1) 1-tick there-and-back: turn of 15+ degrees followed in the next packet by the opposite turn back within 1.5 deg.
 * 2) 2-3 tick plateau-and-return: snap away 18+ deg, barely move while acting, snap right back within 2.5 deg of origin.
 * Both are evaluated around a recent attack so normal camera movement can never flag.
 */
@CheckData(name = "AimSilent", stableKey = "cflare.aim.silent_rotation",
        description = "Rotation jumped away and returned to the exact same angle around an attack", decay = 0.0)
public class AimSilent extends Check implements RotationListener {
    private static final float MIN_SPIKE_1T = 15.0f;
    private static final float TOL_1T = 1.5f;
    private static final float MIN_SPIKE_MT = 18.0f;
    private static final float MAX_HOLD_MT = 4.0f;
    private static final float TOL_MT = 2.5f;
    private static final long ATTACK_WINDOW_MS = 900L;
    private static final long WINDOW_MS = 25_000L;
    private static final int EVENTS_TO_FLAG = 2;
    private static final long MAX_RETURN_MS = 500L;

    // 4-sample sliding windows (index 3 is newest)
    private final float[] yawHist = new float[4];
    private final float[] pitchHist = new float[4];
    private final long[] timeHist = new long[4];
    private final ArrayDeque<Long> events = new ArrayDeque<>();

    public AimSilent(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (AimExempt.isExempt(player)) {
            resetHistory();
            return;
        }

        float yawDelta = rotationUpdate.deltaYaw();
        float pitchDelta = rotationUpdate.deltaPitch();

        push(yawHist, yawDelta);
        push(pitchHist, pitchDelta);
        long time = System.currentTimeMillis();
        System.arraycopy(timeHist, 1, timeHist, 0, timeHist.length - 1);
        timeHist[timeHist.length - 1] = time;

        // Rotation updates only arrive when the camera moves, so also require the return to be quick.
        String kind = null;
        if (time - timeHist[2] <= MAX_RETURN_MS
                && SnapBackMath.isVectorReturn(yawHist, pitchHist, 2, MIN_SPIKE_1T, 0.0f, TOL_1T)) {
            kind = "1t-snap";
        } else if (time - timeHist[1] <= MAX_RETURN_MS
                && SnapBackMath.isVectorReturn(yawHist, pitchHist, 3, MIN_SPIKE_MT, MAX_HOLD_MT, TOL_MT)) {
            kind = "2t-plateau";
        } else if (time - timeHist[0] <= MAX_RETURN_MS
                && SnapBackMath.isVectorReturn(yawHist, pitchHist, 4, MIN_SPIKE_MT, MAX_HOLD_MT, TOL_MT)) {
            kind = "3t-plateau";
        }

        if (kind != null && player.checkManager.get(AimCombat.class).attackedWithin(ATTACK_WINDOW_MS)) {
            long now = System.currentTimeMillis();
            events.addLast(now);
            while (!events.isEmpty() && now - events.peekFirst() > WINDOW_MS) events.pollFirst();
            if (events.size() >= EVENTS_TO_FLAG) {
                flag(kind + " x" + events.size() + " dy=" + Math.round(yawDelta) + " dp=" + Math.round(pitchDelta));
                events.clear();
            }
        }
    }

    private static void push(float[] arr, float val) {
        System.arraycopy(arr, 1, arr, 0, arr.length - 1);
        arr[arr.length - 1] = val;
    }

    private void resetHistory() {
        for (int i = 0; i < yawHist.length; i++) {
            yawHist[i] = 0.0f;
            pitchHist[i] = 0.0f;
        }
    }
}
