package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.world.Location;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

/**
 * Hard guard against non-finite or impossible pitch/yaw rotations (|pitch| > 90, NaN, Infinity).
 * Reads the raw flying packet (not RotationUpdate), so it sees the value exactly as the client sent it,
 * and cancels the packet when the value is invalid.
 */
@CheckData(name = "AimInvalid", stableKey = "cflare.aim.invalid",
        description = "Sent impossible or non-finite rotation values", decay = 0.0)
public class AimInvalid extends Check implements PacketReceiveListener {
    public AimInvalid(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (player.disableGrim) return;
        PacketTypeCommon type = event.getPacketType();
        if (!WrapperPlayClientPlayerFlying.isFlying(type)) return;

        WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
        if (!flying.hasRotationChanged()) return;

        Location location = flying.getLocation();
        float yaw = location.getYaw();
        float pitch = location.getPitch();
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch) || Math.abs(pitch) > 90.0001f) {
            if (flag("yaw=" + yaw + " pitch=" + pitch) && shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
            }
        }
    }
}
