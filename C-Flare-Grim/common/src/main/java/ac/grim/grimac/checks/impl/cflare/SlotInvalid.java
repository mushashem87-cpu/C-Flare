package ac.grim.grimac.checks.impl.cflare;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientHeldItemChange;
import org.jetbrains.annotations.NotNull;

/**
 * Hotbar slot outside 0..8 (crash / out-of-bounds inventory exploit). The packet is dropped.
 */
@CheckData(name = "SlotInvalid", stableKey = "cflare.packets.slot_invalid",
        description = "Selected a hotbar slot outside the valid range", decay = 0.0)
public class SlotInvalid extends Check implements PreViaPacketReceiveListener {
    public SlotInvalid(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (player.disableGrim) return;
        if (event.getPacketType() != PacketType.Play.Client.HELD_ITEM_CHANGE) return;

        int slot = new WrapperPlayClientHeldItemChange(event).getSlot();
        if (slot < 0 || slot > 8) {
            flag("slot=" + slot);
            if (shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
            }
        }
    }
}
