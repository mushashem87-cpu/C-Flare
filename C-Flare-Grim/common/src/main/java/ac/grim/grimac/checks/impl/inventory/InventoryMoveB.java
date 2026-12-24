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

import java.util.UUID;

/**
 * Active inventory move click-burst blocker (companion to InventoryMoveA and MultiActionsC/D).
 * Exempts server-driven menus (/cflare menu) via a short grace window on open/click/close.
 */
@CheckData(name = "InventoryMoveB", stableKey = "cflare.inventory.move_click_burst",
        description = "Clicked inventory slots repeatedly while sprinting or holding movement keys", decay = 0.02)
public class InventoryMoveB extends Check implements PacketReceiveListener {
    private static final int WINDOW_TICKS = 60;
    private static final int BAD_CLICKS_TO_FLAG = 4;
    private static final int FLAG_COOLDOWN_TICKS = 20;


    private long tick = 0L;
    private long lastClickTick = -1000L;
    private long lastFlagTick = -FLAG_COOLDOWN_TICKS;
    private long windowStartTick = 0L;
    private int badClicks = 0;

    public InventoryMoveB(GrimPlayer player) {
        super(player);
    }

    public static void grantMenuGrace(UUID uuid, long durationMs) {
        MenuGraceRegistry.grant(uuid, durationMs);
    }

    public static boolean isInMenuGrace(UUID uuid) {
        return MenuGraceRegistry.isActive(uuid);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        PacketTypeCommon type = event.getPacketType();
        if (isInMenuGrace(player.uuid)) {
            badClicks = 0;
            if (WrapperPlayClientPlayerFlying.isFlying(type)) {
                tick++;
            }
            return;
        }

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
            if (badClicks >= BAD_CLICKS_TO_FLAG && tick - lastFlagTick >= FLAG_COOLDOWN_TICKS) {
                lastFlagTick = tick;
                flag("move-clicks=" + badClicks + " sprint=" + player.isSprinting);
                badClicks = 0;
            }
        }
    }
}
