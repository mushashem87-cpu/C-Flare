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
 * AutoArmor detector (targets DoomsDay AutoArmor):
 * Flags & cancels automated equipping of armor slots (5-8) while moving or in <= 2-tick bursts.
 */
@CheckData(name = "AutoArmorA", stableKey = "cflare.inventory.autoarmor",
        description = "Equipped armor slots automatically while moving or too fast", decay = 0.02)
public class AutoArmorA extends Check implements PacketReceiveListener {
    private long tick = 0L;
    private long lastArmorTick = -100L;
    private int lastSlot = -1;
    private double buffer = 0.0;

    public AutoArmorA(GrimPlayer player) {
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
        int slot = click.getSlot();
        if (slot < 5 || slot > 8) return;

        boolean rapid = slot != lastSlot && (tick - lastArmorTick <= 2);
        boolean moving = player.isSprinting || (player.supportsEndTickPreVia() && player.packetStateData.knownInput.moving());
        lastArmorTick = tick;
        lastSlot = slot;

        if (rapid || moving) {
            buffer += 1.0;
            if (buffer >= 2.0) {
                if (flag("slot=" + slot + " rapid=" + rapid + " moving=" + moving) && shouldModifyPackets()) {
                    event.setCancelled(true);
                    player.onPacketCancel();
                }
                buffer = 0.5;
            }
        } else {
            buffer = Math.max(0.0, buffer - 0.3);
        }
    }
}
