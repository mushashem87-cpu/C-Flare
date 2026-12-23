package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

/**
 * AutoTotem detector: catches instant offhand slot (45) refills while moving/sprinting or within 1 tick
 * of another inventory action, cancelling the click immediately.
 */
@CheckData(name = "AutoTotemA", stableKey = "cflare.inventory.autototem",
        description = "Instant or automated offhand slot refill while moving", decay = 0.02)
public class AutoTotemA extends Check implements PacketReceiveListener {
    private long tick = 0L;
    private long lastOffhandClickTick = -100L;
    private double buffer = 0.0;

    public AutoTotemA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            tick++;
            return;
        }
        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW || player.disableGrim) return;

        WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
        if (click.getSlot() != 45) return;

        boolean rapid = tick - lastOffhandClickTick <= 4;
        boolean moving = player.isSprinting || (player.supportsEndTickPreVia() && player.packetStateData.knownInput.moving());
        lastOffhandClickTick = tick;

        if (rapid || moving) {
            buffer += 1.0;
            if (buffer >= 2.0) {
                if (flag("offhand-swap rapid=" + rapid + " moving=" + moving) && shouldModifyPackets()) {
                    event.setCancelled(true);
                    player.onPacketCancel();
                }
                buffer = 0.5;
            }
        } else {
            buffer = Math.max(0.0, buffer - 0.35);
        }
    }
}
