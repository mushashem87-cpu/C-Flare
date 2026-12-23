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
 * Entity-action spam (sprint/sneak toggle bots, packet crashers).
 * Counts packets between two movement (flying) packets, i.e. inside one client tick, and
 * flags + drops everything above the limit.
 */
@CheckData(name = "ActionSpam", stableKey = "cflare.packets.action_spam",
        description = "Spammed entity action packets inside a single tick (sprint/sneak toggling)", decay = 0.02)
public class ActionSpam extends Check implements PreViaPacketReceiveListener {
    private static final int MAX_PER_TICK = 12;

    private int count = 0;
    private boolean flaggedThisTick = false;

    public ActionSpam(GrimPlayer player) {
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
        return type == PacketType.Play.Client.ENTITY_ACTION;
    }
}
