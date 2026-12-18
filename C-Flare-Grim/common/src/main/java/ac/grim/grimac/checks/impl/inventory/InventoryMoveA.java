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
 * Inventory move, session based. MultiActionsC only looks at the exact tick of a click, so a mod that releases its
 * keys for that single tick (or only moves BETWEEN clicks) slips through. This check opens a "session" at the first
 * inventory click and keeps it until the window is closed (or 10 s without a click). Every tick inside the session
 * in which the player is sprinting or holding a movement key counts; four such ticks flag.
 * Opening an inventory releases all keys in vanilla, so after a short grace period a real player never moves.
 */
@CheckData(name = "InventoryMoveA", stableKey = "cflare.inventory.move_session",
        description = "Moved or sprinted between inventory clicks", decay = 0.02)
public class InventoryMoveA extends Check implements PacketReceiveListener {
    private static final int GRACE_TICKS = 4;
    private static final int SESSION_TIMEOUT_TICKS = 200;
    private static final int TICKS_TO_FLAG = 4;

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
            if (player.serverOpenedInventoryThisTick) return;
            if (!active) {
                active = true;
                startTick = tick;
                badTicks = 0;
            }
            lastClickTick = tick;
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
                flag("sprint=" + player.isSprinting + " ticks=" + badTicks + " since=" + (tick - startTick));
                badTicks = 0;
            }
        } else if (badTicks > 0 && (tick & 1L) == 0L) {
            badTicks--; // stopped moving: let the counter drain slowly
        }
    }
}
