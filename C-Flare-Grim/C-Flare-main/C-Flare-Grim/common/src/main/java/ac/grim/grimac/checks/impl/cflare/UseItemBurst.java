package ac.grim.grimac.checks.impl.cflare;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.jetbrains.annotations.NotNull;

/**
 * Use-item burst (instant pearl / wind charge / potion spam, 0-tick bow release).
 * Counts packets between two movement (flying) packets, i.e. inside one client tick, and
 * flags + drops everything above the limit.
 */
@CheckData(name = "UseItemBurst", stableKey = "cflare.packets.use_item_burst",
        description = "Used items far too many times inside a single tick (AutoPearl / AutoWindCharge / rapid-use hacks)", decay = 0.02)
public class UseItemBurst extends Check implements PreViaPacketReceiveListener {
    private static final int MAX_PER_TICK = 3;

    private int count = 0;
    private boolean flaggedThisTick = false;

    public UseItemBurst(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (player.disableGrim) return;
        PacketTypeCommon type = event.getPacketType();

        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            count = 0;
            flaggedThisTick = false;
            return;
        }

        if (!matches(event, type)) return;

        count++;
        if (count > MAX_PER_TICK) {
            if (!flaggedThisTick) {
                flaggedThisTick = true;
                flag("packets=" + count + " in one tick (max " + MAX_PER_TICK + ")");
            }
            if (shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
            }
        }
    }

    private boolean matches(PacketReceiveEvent event, PacketTypeCommon type) {
        return type == PacketType.Play.Client.USE_ITEM;
    }
}
