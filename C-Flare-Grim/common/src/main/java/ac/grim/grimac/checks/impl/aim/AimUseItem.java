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
 * Detector for spoofed yaw/pitch inside USE_ITEM packets (1.21+).
 * <p>
 * FIX (update 18, proven by live server logs 21:44-21:48):
 * Removed the broken pre-tick "instant-spoof" check that compared USE_ITEM's rotation against the PREVIOUS
 * tick's player.yaw/player.pitch. In vanilla 1.21+, USE_ITEM arrives BEFORE the end-of-tick flying packet,
 * so any legit camera flick when throwing a wind charge or eating triggered false bans (#DT5NKF, #G4F3K5, #JMVBKU).
 * <p>
 * Now we ONLY validate when the tick packet arrives, checking against BOTH the new tick rotation and the
 * previous tick rotation (with a 12-degree threshold and buffer >= 2.0), so real SilentRotation spoofs are
 * still caught cleanly while legitimate fast flicks never false-flag.
 */
@CheckData(name = "AimUseItem", stableKey = "cflare.aim.use_item_spoof",
        description = "USE_ITEM packet carried a silent rotation that diverged sharply from the tick rotation", decay = 0.02)
public class AimUseItem extends Check implements PacketReceiveListener {
    private static final double SEVERE_ANGLE_DEG = 12.0;

    private boolean pending = false;
    private float useYaw = 0.0f;
    private float usePitch = 0.0f;
    private String heldItem = "unknown";
    private double buffer = 0.0;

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
                // Two USE_ITEM packets in the exact same tick with different rotations
                double diff = SnapBackMath.angularDistance(useYaw, usePitch, yaw, pitch);
                if (diff >= SEVERE_ANGLE_DEG) {
                    buffer += 1.0;
                    if (buffer >= 2.0) {
                        if (flag("seq-mismatch diff=" + Math.round(diff * 10.0) / 10.0 + " item=" + heldItem)
                                && shouldModifyPackets()) {
                            event.setCancelled(true);
                            player.onPacketCancel();
                        }
                        buffer = 0.75;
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
            double prevDiff = SnapBackMath.angularDistance(useYaw, usePitch, player.lastYaw, player.lastPitch);
            double bestDiff = Math.min(currDiff, prevDiff);
            if (bestDiff >= SEVERE_ANGLE_DEG) {
                buffer += 1.0;
                if (buffer >= 2.0) {
                    flag("tick-mismatch diff=" + Math.round(bestDiff * 10.0) / 10.0
                            + " dy=" + Math.round(SnapBackMath.wrap(useYaw - player.yaw))
                            + " dp=" + Math.round(usePitch - player.pitch)
                            + " item=" + heldItem);
                    buffer = 0.75;
                }
            } else {
                buffer = Math.max(0.0, buffer - 0.15);
            }
            pending = false;
        }
    }
}
