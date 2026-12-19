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
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientUseItem;

/**
 * Active detector + blocker for spoofed yaw/pitch inside USE_ITEM packets (1.21+).
 * <p>
 * Blocks spoofed pearl-catch, wind-charge, and AutoMace USE_ITEM packets immediately when the embedded rotation
 * diverges sharply (>= 10 deg) from the player's actual camera rotation.
 */
@CheckData(name = "AimUseItem", stableKey = "cflare.aim.use_item_spoof",
        description = "USE_ITEM packet carried a silent rotation that diverged sharply from camera rotation", decay = 0.0)
public class AimUseItem extends Check implements PacketReceiveListener {
    private static final double SEVERE_ANGLE_DEG = 10.0;

    private boolean pending = false;
    private float useYaw = 0.0f;
    private float usePitch = 0.0f;
    private String heldItem = "unknown";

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
            return;
        }

        if (type == PacketType.Play.Client.USE_ITEM) {
            WrapperPlayClientUseItem packet = new WrapperPlayClientUseItem(event);
            float yaw = packet.getYaw();
            float pitch = packet.getPitch();

            if (pending) {
                double diff = SnapBackMath.angularDistance(useYaw, usePitch, yaw, pitch);
                if (diff >= SEVERE_ANGLE_DEG) {
                    if (flag("seq-mismatch diff=" + Math.round(diff * 10.0) / 10.0 + " item=" + heldItem) && shouldModifyPackets()) {
                        event.setCancelled(true);
                        player.onPacketCancel();
                    }
                }
            } else {
                // Immediate pre-tick check against last known movement rotation
                double instantDiff = SnapBackMath.angularDistance(yaw, pitch, player.yaw, player.pitch);
                if (instantDiff >= 25.0) {
                    String itemKey = player.inventory.getHeldItem().getType().getName().getKey();
                    if (flag("instant-spoof diff=" + Math.round(instantDiff * 10.0) / 10.0 + " item=" + itemKey) && shouldModifyPackets()) {
                        event.setCancelled(true);
                        player.onPacketCancel();
                        return;
                    }
                }
            }

            pending = true;
            useYaw = yaw;
            usePitch = pitch;
            heldItem = player.inventory.getHeldItem().getType().getName().getKey();
            return;
        }

        if (pending && isTickPacket(type)) {
            double currDiff = SnapBackMath.angularDistance(useYaw, usePitch, player.yaw, player.pitch);
            double prevDiff = player.canSkipTicks()
                    ? SnapBackMath.angularDistance(useYaw, usePitch, player.lastYaw, player.lastPitch)
                    : currDiff;
            double bestDiff = Math.min(currDiff, prevDiff);
            if (bestDiff >= SEVERE_ANGLE_DEG) {
                flag("tick-mismatch diff=" + Math.round(bestDiff * 10.0) / 10.0
                        + " dy=" + Math.round(SnapBackMath.wrap(useYaw - player.yaw))
                        + " dp=" + Math.round(usePitch - player.pitch)
                        + " item=" + heldItem);
            }
            pending = false;
        }
    }
}
