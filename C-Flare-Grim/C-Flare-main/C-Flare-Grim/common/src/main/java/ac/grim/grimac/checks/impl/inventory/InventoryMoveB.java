package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.impl.multiactions.MultiActionsC;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

/**
 * Active inventory move click-burst blocker (companion to InventoryMoveA and MultiActionsC/D).
 * Cancels the click AND pulls the player back via setback when clicking inventory slots while moving/sprinting.
 */
@CheckData(name = "InventoryMoveB", stableKey = "cflare.inventory.move_click_burst",
        description = "Clicked inventory slots repeatedly while sprinting or holding movement keys", decay = 0.02)
public class InventoryMoveB extends Check implements PacketReceiveListener {
    private static final int WINDOW_TICKS = 60;
    private static final int BAD_CLICKS_TO_FLAG = 2;

    private long tick = 0L;
    private long lastClickTick = -1000L;
    private long windowStartTick = 0L;
    private int badClicks = 0;

    public InventoryMoveB(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        PacketTypeCommon type = event.getPacketType();
        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            tick++;
            if (badClicks > 0 && tick - windowStartTick > WINDOW_TICKS) {
                badClicks = 0;
            }
            return;
        }

        if (type == PacketType.Play.Client.CLICK_WINDOW) {
            if (player.disableGrim || player.serverOpenedInventoryThisTick) return;
            boolean moving = MultiActionsC.isVerboseSprinting(player) || MultiActionsC.isVerboseInput(player);
            if (!moving) return;

            if (shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
                player.getSetbackTeleportUtil().executeNonSimulatingSetback();
            }

            if (tick == lastClickTick) return;
            lastClickTick = tick;

            if (badClicks == 0) windowStartTick = tick;
            badClicks++;
            if (badClicks >= BAD_CLICKS_TO_FLAG) {
                flag("move-clicks=" + badClicks + " sprint=" + player.isSprinting);
                badClicks = 0;
            }
        }
    }
}
