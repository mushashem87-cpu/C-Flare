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
 * Active Inventory Move blocker (session based).
 *
 * Fixed for server-controlled menus (/cflare menu):
 * - BukkitControlMenu grants a short grace window on open, click, and close so a server-closed
 *   container never leaves a stale session active when the client does not emit CLOSE_WINDOW.
 * - Adds a flag cooldown and higher tick threshold to prevent rapid false-ban bursts.
 */
@CheckData(name = "InventoryMoveA", stableKey = "cflare.inventory.move_session",
        description = "Moved or sprinted while inventory was open", decay = 0.02)
public class InventoryMoveA extends Check implements PacketReceiveListener {
    private static final int GRACE_TICKS = 3;
    private static final int SESSION_TIMEOUT_TICKS = 160;
    private static final int TICKS_TO_FLAG = 6;
    private static final int FLAG_COOLDOWN_TICKS = 20;


    private long tick = 0L;
    private boolean active = false;
    private long startTick = 0L;
    private long lastClickTick = 0L;
    private long lastFlagTick = -FLAG_COOLDOWN_TICKS;
    private int badTicks = 0;

    public InventoryMoveA(GrimPlayer player) {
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
            active = false;
            badTicks = 0;
            if (WrapperPlayClientPlayerFlying.isFlying(type)) {
                tick++;
            }
            return;
        }

        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            tick++;
            if (active) evaluate();
        } else if (type == PacketType.Play.Client.CLICK_WINDOW) {
            if (player.serverOpenedInventoryThisTick || player.disableGrim) return;
            if (!active) {
                active = true;
                startTick = tick;
                badTicks = 0;
            }
            lastClickTick = tick;

            if (MultiActionsC.isVerboseSprinting(player) || MultiActionsC.isVerboseInput(player)) {
                if (shouldModifyPackets()) {
                    event.setCancelled(true);
                    player.onPacketCancel();
                    player.getSetbackTeleportUtil().executeNonSimulatingSetback();
                }
            }
        } else if (type == PacketType.Play.Client.CLOSE_WINDOW) {
            active = false;
            badTicks = 0;
        }
    }

    private void evaluate() {
        if (tick - lastClickTick > SESSION_TIMEOUT_TICKS || player.disableGrim || isInMenuGrace(player.uuid)) {
            active = false;
            badTicks = 0;
            return;
        }
        if (tick - startTick < GRACE_TICKS) return;

        boolean moving = MultiActionsC.isVerboseSprinting(player) || MultiActionsC.isVerboseInput(player);
        if (moving) {
            badTicks++;
            if (badTicks >= TICKS_TO_FLAG && tick - lastFlagTick >= FLAG_COOLDOWN_TICKS) {
                lastFlagTick = tick;
                if (flag("sprint=" + player.isSprinting + " ticks=" + badTicks + " since=" + (tick - startTick))) {
                    if (shouldModifyPackets()) {
                        player.getSetbackTeleportUtil().executeNonSimulatingSetback();
                    }
                }
                badTicks = 0;
            }
        } else if (badTicks > 0 && (tick & 1L) == 0L) {
            badTicks--;
        }
    }
}
