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
 * Active Inventory Move blocker (session based).
 * <p>
 * Opens a session at the first CLICK_WINDOW and keeps it until CLOSE_WINDOW. Whenever the player moves or sprints
 * inside the session (after a short 2-tick grace period), this check flags, cancels clicks, AND executes a setback
 * to physically stop the player from walking with an inventory open.
 */
@CheckData(name = "InventoryMoveA", stableKey = "cflare.inventory.move_session",
        description = "Moved or sprinted while inventory was open", decay = 0.02)
public class InventoryMoveA extends Check implements PacketReceiveListener {
    private static final int GRACE_TICKS = 2;
    private static final int SESSION_TIMEOUT_TICKS = 200;
    private static final int TICKS_TO_FLAG = 2;

    private long tick = 0L;
    private boolean active = false;
    private long startTick = 0L;
    private long lastClickTick = 0L;
    private int badTicks = 0;

    public InventoryMoveA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        PacketTypeCommon type = event.getPacketType();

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
        if (tick - lastClickTick > SESSION_TIMEOUT_TICKS || player.disableGrim) {
            active = false;
            badTicks = 0;
            return;
        }
        if (tick - startTick < GRACE_TICKS) return;

        boolean moving = MultiActionsC.isVerboseSprinting(player) || MultiActionsC.isVerboseInput(player);
        if (moving) {
            badTicks++;
            if (badTicks >= TICKS_TO_FLAG) {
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
