package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientUseItem;

/**
 * Detector for spoofed yaw/pitch inside USE_ITEM packets (1.21+).
 * <p>
 * Vanilla sends USE_ITEM first and the movement packet of the same tick afterwards, both with the same rotation.
 * This check tracks rotation from the flying packets itself, so it does not depend on when player.yaw is updated.
 * A USE_ITEM is judged against the rotation before AND inside the next flying packet (or at tick end).
 */
@CheckData(name = "AimUseItem", stableKey = "cflare.aim.use_item_spoof",
        description = "USE_ITEM packet carried a silent rotation that diverged sharply from the tick rotation", decay = 0.02)
public class AimUseItem extends Check implements PacketReceiveListener {
    private static final double SPOOF_ANGLE_DEG = 5.0;
    private static final long BUFFER_RESET_MS = 30_000L;

    private boolean pending = false;
    private float useYaw = 0.0f;
    private float usePitch = 0.0f;
    private String heldItem = "unknown";
    private float sentYaw = 0.0f;
    private float sentPitch = 0.0f;
    private boolean hasSentRotation = false;
    private boolean sawTickEnd = false;
    private boolean afterTeleport = false;
    private double buffer = 0.0;
    private long lastMismatchMs = 0L;

    public AimUseItem(GrimPlayer player) {
        super(player);
    }

    @Override
    public boolean isApplicable() {
        return player.getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_21)
                && PacketEvents.getAPI().getServerManager().getVersion().isNewerThanOrEquals(ServerVersion.V_1_21);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        PacketTypeCommon type = event.getPacketType();
        if (!player.cameraEntity.isSelf() || player.disableGrim) {
            pending = false;
            hasSentRotation = false;
            return;
        }

        if (type == PacketType.Play.Client.TELEPORT_CONFIRM) {
            pending = false;
            afterTeleport = true;
            return;
        }

        if (type == PacketType.Play.Client.USE_ITEM) {
            onUseItem(event);
            return;
        }

        if (type == PacketType.Play.Client.CLIENT_TICK_END) {
            sawTickEnd = true;
            if (pending && hasSentRotation) {
                judge(SnapBackMath.angularDistance(useYaw, usePitch, sentYaw, sentPitch));
            }
            pending = false;
            return;
        }

        if (!WrapperPlayClientPlayerFlying.isFlying(type)) return;

        WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
        boolean rotates = flying.hasRotationChanged();
        float yaw = rotates ? flying.getLocation().getYaw() : sentYaw;
        float pitch = rotates ? flying.getLocation().getPitch() : sentPitch;

        if (afterTeleport || AimExempt.isExempt(player)) {
            afterTeleport = false;
        } else if (pending && hasSentRotation) {
            double before = SnapBackMath.angularDistance(useYaw, usePitch, sentYaw, sentPitch);
            double now = SnapBackMath.angularDistance(useYaw, usePitch, yaw, pitch);
            judge(Math.min(before, now));
        }
        pending = false;

        if (rotates) {
            sentYaw = yaw;
            sentPitch = pitch;
            hasSentRotation = true;
        }
    }

    private void onUseItem(PacketReceiveEvent event) {
        WrapperPlayClientUseItem packet = new WrapperPlayClientUseItem(event);
        float yaw = packet.getYaw();
        float pitch = packet.getPitch();

        // Two USE_ITEM packets in one tick with different rotations. Only trustworthy when we see tick ends.
        if (pending && sawTickEnd) {
            double diff = SnapBackMath.angularDistance(useYaw, usePitch, yaw, pitch);
            if (diff >= SPOOF_ANGLE_DEG && addMismatch()
                    && flag("seq-mismatch diff=" + round(diff) + " item=" + heldItem)
                    && shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
            }
        }

        pending = true;
        useYaw = yaw;
        usePitch = pitch;
        heldItem = player.inventory.getHeldItem().getType().getName().getKey();
    }

    private void judge(double diff) {
        if (diff < SPOOF_ANGLE_DEG) {
            buffer = Math.max(0.0, buffer - 0.25);
        } else if (addMismatch()) {
            flag("tick-mismatch diff=" + round(diff) + " item=" + heldItem);
        }
    }

    /** @return true once enough mismatches piled up to flag. */
    private boolean addMismatch() {
        long now = System.currentTimeMillis();
        if (now - lastMismatchMs > BUFFER_RESET_MS) buffer = 0.0;
        lastMismatchMs = now;

        double required = "wind_charge".equals(heldItem) ? 3.0 : 2.0;
        buffer += 1.0;
        if (buffer < required) return false;
        buffer = required - 1.25;
        return true;
    }

    private static double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
