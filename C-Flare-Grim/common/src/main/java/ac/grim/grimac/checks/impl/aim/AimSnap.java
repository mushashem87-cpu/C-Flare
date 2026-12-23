package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;

import java.util.ArrayDeque;

/**
 * Snap-and-lock + exact silent snap-back detector (wired with SnapBackExact in update 30).
 * Keeps the CLIENT_TICK_END snap-and-lock logic from update 27 and adds exact same-mouse-count
 * return detection around attacks via {@link SnapBackExact}.
 */
@CheckData(name = "AimSnap", stableKey = "cflare.aim.snap",
        description = "Camera snapped to a target in a single tick and stopped or returned exactly",
        decay = 0.02)
public class AimSnap extends Check implements RotationListener, PacketReceiveListener {
    private static final float SPIKE_MIN = 25.0f;          // degrees in one tick
    private static final float STILL_MAX = 1.0f;           // "not moving" before and after the spike
    private static final long ATTACK_WINDOW_MS = 600L;     // spike must be this close to an attack
    private static final long WINDOW_MS = 30_000L;         // snaps counted inside this window
    private static final int SNAPS_TO_FLAG = 3;
    private static final int QUIET_TICKS = 2;              // tick-accurate clients only

    private static final int RING_SIZE = 16;

    private boolean sawTickEnd = false;
    private float tickDelta = 0.0f;                        // yaw turned during the current tick
    private int quietBefore = 0;
    private int quietAfter = 0;
    private float spike = 0.0f;                            // pending spike, 0 = none
    private final ArrayDeque<Long> snaps = new ArrayDeque<>();

    private final double[] yawRing = new double[RING_SIZE];
    private final double[] pitchRing = new double[RING_SIZE];
    private int ringCount = 0;
    private double lastYaw = 0.0;
    private double lastPitch = 0.0;
    private boolean haveRot = false;
    private int pendingAttackTicks = -1;
    private int pendingAttackAge = 0; // rotation samples appended after the last pre-attack sample

    public AimSnap(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (AimExempt.isExempt(player)) {
            reset();
            return;
        }
        lastYaw = rotationUpdate.newYaw();
        lastPitch = rotationUpdate.newPitch();
        haveRot = true;

        float delta = Math.abs(AimCombat.wrapDegrees(rotationUpdate.deltaYaw()));
        if (sawTickEnd) {
            tickDelta += delta;
        } else {
            step(delta, 1); // clients without CLIENT_TICK_END: judge rotation to rotation
            recordSampleAndCheckExact();
        }
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.ATTACK
                || (event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY
                && new WrapperPlayClientInteractEntity(event).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK)) {
            if (!AimExempt.isExempt(player) && ringCount > 0) {
                pendingAttackTicks = SnapBackExact.MAX_HOLD + 1;
                pendingAttackAge = 0;
            }
            return;
        }

        if (event.getPacketType() != PacketType.Play.Client.CLIENT_TICK_END) return;
        if (sawTickEnd) {
            step(tickDelta, QUIET_TICKS);
            recordSampleAndCheckExact();
        } else {
            sawTickEnd = true;
            reset();
        }
        tickDelta = 0.0f;
    }

    private void recordSampleAndCheckExact() {
        if (!haveRot) return;
        int slot = ringCount % RING_SIZE;
        yawRing[slot] = lastYaw;
        pitchRing[slot] = lastPitch;
        ringCount++;

        if (pendingAttackTicks > 0) {
            pendingAttackAge++;
            pendingAttackTicks--;
            if (pendingAttackTicks == 0 && ringCount >= 4) {
                int n = Math.min(ringCount, RING_SIZE);
                double[] y = new double[n];
                double[] p = new double[n];
                for (int i = 0; i < n; i++) {
                    int idx = Math.floorMod(ringCount - n + i, RING_SIZE);
                    y[i] = yawRing[idx];
                    p[i] = pitchRing[idx];
                }
                // The attack marker must be mapped into THIS snapshot, not reused from the older ring state.
                // The last pre-attack sample is pendingAttackAge entries behind the newest sample.
                int attackIndex = n - 1 - pendingAttackAge;
                double tol = SnapBackExact.toleranceFor(0.0);
                int hold = attackIndex >= 0
                        ? SnapBackExact.find(y, p, n, attackIndex, tol)
                        : 0;
                if (hold > 0) {
                    flag("snapback-exact hold=" + hold + "t tol=" + tol);
                }
                pendingAttackTicks = -1;
                pendingAttackAge = 0;
            }
        }
    }

    private void step(float delta, int quietNeeded) {
        boolean quiet = delta <= STILL_MAX;
        if (spike > 0.0f) {
            if (!quiet) {
                spike = 0.0f;
            } else if (++quietAfter >= quietNeeded) {
                confirm(spike);
                spike = 0.0f;
            }
        }
        if (delta >= SPIKE_MIN && quietBefore >= quietNeeded) {
            spike = delta;
            quietAfter = 0;
        }
        quietBefore = quiet ? Math.min(quietBefore + 1, QUIET_TICKS) : 0;
    }

    private void confirm(float degrees) {
        if (!player.checkManager.get(AimCombat.class).attackedWithin(ATTACK_WINDOW_MS)) return;
        long now = System.currentTimeMillis();
        snaps.addLast(now);
        while (!snaps.isEmpty() && now - snaps.peekFirst() > WINDOW_MS) snaps.pollFirst();
        if (snaps.size() >= SNAPS_TO_FLAG) {
            flag("snaps=" + snaps.size() + " spike=" + Math.round(degrees * 10.0f) / 10.0f + "deg");
            snaps.clear();
        }
    }

    private void reset() {
        tickDelta = 0.0f;
        quietBefore = 0;
        quietAfter = 0;
        spike = 0.0f;
        pendingAttackTicks = -1;
        pendingAttackAge = 0;
        ringCount = 0;
        haveRot = false;
        snaps.clear();
    }
}
