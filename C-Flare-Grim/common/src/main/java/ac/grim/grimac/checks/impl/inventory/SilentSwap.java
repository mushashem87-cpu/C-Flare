package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.impl.cflare.ExemptList;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientHeldItemChange;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayDeque;

/**
 * Active Silent Swap & SlotSync blocker (auto totem, auto mace, auto wind charge, auto pearl, SlotSync mods):
 * Detects AND cancels offending action packets on:
 * 1) 0-tick swap-act-swap (A -> B -> act -> A inside one client tick)
 * 2) 1-tick delayed swap-act-swap
 * 3) SlotSync spam / duplicate slot packets
 */
@CheckData(name = "SilentSwap", stableKey = "cflare.inventory.silent_swap",
        description = "Instant or automated hotbar swap-act-return / SlotSync sequence", decay = 0.0)
public class SilentSwap extends Check implements PreViaPacketReceiveListener {
    private static final long WINDOW_MS = 60_000L;
    private int zeroTickToFlag = 2;
    private int oneTickToFlag = 3;
    private final ExemptList exempt = new ExemptList();
    private static final int SAME_TICK_SWAPS_TO_FLAG = 3;

    private long tick = 0L;
    private int currentSlot = -1;
    private int originSlot = -1;
    private long swapTick = -1L;
    private boolean actionSinceSwap = false;
    private int swapsThisTick = 0;
    private boolean actionThisTick = false;
    private int duplicateSlotStreak = 0;

    private final ArrayDeque<Long> zeroTickEvents = new ArrayDeque<>();
    private final ArrayDeque<Long> oneTickEvents = new ArrayDeque<>();
    private final ArrayDeque<Long> spamEvents = new ArrayDeque<>();

    public SilentSwap(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(@NotNull ConfigManager config) {
        super.onReload(config);
        zeroTickToFlag = (int) Math.max(1.0, Math.min(50.0, config.getDoubleElse("silentswap.zero-tick", 2.0)));
        oneTickToFlag = (int) Math.max(1.0, Math.min(50.0, config.getDoubleElse("silentswap.one-tick", 3.0)));
        exempt.reload(config);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (player.disableGrim || exempt.contains(player)) return;
        PacketTypeCommon type = event.getPacketType();

        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            if (swapsThisTick >= SAME_TICK_SWAPS_TO_FLAG && actionThisTick) {
                record(spamEvents, 1, 1, "slot-spam=" + swapsThisTick);
            }
            swapsThisTick = 0;
            actionThisTick = false;
            tick++;
            return;
        }

        if (type == PacketType.Play.Client.HELD_ITEM_CHANGE) {
            onSlot(new WrapperPlayClientHeldItemChange(event).getSlot());
        } else if (type == PacketType.Play.Client.ATTACK
                || type == PacketType.Play.Client.INTERACT_ENTITY
                || type == PacketType.Play.Client.USE_ITEM
                || type == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT
                || type == PacketType.Play.Client.PLAYER_DIGGING) {
            actionThisTick = true;
            if (swapTick >= 0 && tick - swapTick <= 1) {
                actionSinceSwap = true;
            }
            // Block action inside a confirmed slot-spam tick
            if (swapsThisTick >= SAME_TICK_SWAPS_TO_FLAG && shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
            }
        }
    }

    private void onSlot(int slot) {
        if (slot < 0 || slot > 8) return;

        if (slot == currentSlot) {
            duplicateSlotStreak++;
            if (duplicateSlotStreak >= 3) {
                flag("slotsync-dup slot=" + slot + " streak=" + duplicateSlotStreak);
                duplicateSlotStreak = 0;
            }
            return;
        }
        duplicateSlotStreak = 0;
        swapsThisTick++;

        if (currentSlot >= 0) {
            long dt = swapTick >= 0 ? (tick - swapTick) : 999L;
            if (actionSinceSwap && slot == originSlot && dt == 0L) {
                record(zeroTickEvents, zeroTickToFlag, zeroTickToFlag,
                        "0t-swap " + originSlot + "->" + currentSlot + "->" + slot);
                swapTick = -1L;
            } else if (actionSinceSwap && slot == originSlot && dt == 1L) {
                record(oneTickEvents, oneTickToFlag, oneTickToFlag,
                        "1t-swap " + originSlot + "->" + currentSlot + "->" + slot);
                swapTick = -1L;
            } else {
                originSlot = currentSlot;
                swapTick = tick;
                actionSinceSwap = false;
            }
        }
        currentSlot = slot;
    }

    private void record(ArrayDeque<Long> events, int limit, int reportThreshold, String detail) {
        long now = System.currentTimeMillis();
        events.addLast(now);
        while (!events.isEmpty() && now - events.peekFirst() > WINDOW_MS) events.pollFirst();
        if (events.size() >= limit) {
            flag(detail + " x" + events.size());
            if (reportThreshold > 1) events.clear();
        }
    }
}
