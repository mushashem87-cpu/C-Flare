package ac.grim.grimac.checks.impl.cflare;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.world.Location;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

/**
 * Hard guard against non-finite or out-of-world positions (NaN / Infinity / beyond +-30,000,000).
 * These are used by crashers and teleport / fly exploits; the packet is dropped immediately.
 */
@CheckData(name = "InvalidPosition", stableKey = "cflare.packets.invalid_position",
        description = "Sent a non-finite or out-of-world position", decay = 0.0)
public class InvalidPosition extends Check implements PacketReceiveListener {
    private static final double MAX_HORIZONTAL = 3.0E7;
    private static final double MAX_VERTICAL = 2.0E7;

    public InvalidPosition(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (player.disableGrim) return;
        if (!WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) return;

        WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
        if (!flying.hasPositionChanged()) return;

        Location location = flying.getLocation();
        double x = location.getX();
        double y = location.getY();
        double z = location.getZ();

        boolean invalid = !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || Math.abs(x) > MAX_HORIZONTAL || Math.abs(z) > MAX_HORIZONTAL || Math.abs(y) > MAX_VERTICAL;
        if (invalid) {
            if (flag("x=" + x + " y=" + y + " z=" + z) && shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
            }
        }
    }
}
