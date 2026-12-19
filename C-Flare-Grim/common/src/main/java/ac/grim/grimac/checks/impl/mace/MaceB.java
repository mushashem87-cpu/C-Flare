package ac.grim.grimac.checks.impl.mace;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.impl.cflare.ExemptList;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientHeldItemChange;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayDeque;

/**
 * Auto switch / "hits only" mace modules: select the mace, hit, and (often) select the old item again, all inside ONE
 * client tick (no movement packet in between). A hand needs well over 50 ms between the key press and the click, so a
 * single occurrence is possible, but repeating it again and again is not.
 * <p>
 * Flags after 5 "switch to mace + hit in the same tick" or 3 "switch to mace + hit + switch away in the same tick"
 * inside 90 seconds (config: mace.swap-hits / mace.swap-hit-swaps). The hit itself is only dropped from the
 * mace.cancel-after-th repeat on, so touch launchers whose shortcut buttons bundle swap + hit do not lose every hit.
 * Players in cflare-exempt.players are skipped.
 */
@CheckData(name = "MaceB", stableKey = "cflare.mace.instant_swap",
        description = "Switched to a mace and hit in the same tick, again and again", decay = 0.0)
public class MaceB extends Check implements PreViaPacketReceiveListener {
    private static final long WINDOW_MS = 90_000L;
    private int swapHitsToFlag = 5;
    private int swapHitSwapsToFlag = 3;
    private int cancelAfter = 3;
    private final ExemptList exempt = new ExemptList();

    private long tick = 0L;
    private long swapToMaceTick = -1L;
    private boolean hitSinceSwap = false;
    private final ArrayDeque<Long> swapHits = new ArrayDeque<>();
    private final ArrayDeque<Long> swapHitSwaps = new ArrayDeque<>();

    public MaceB(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(@NotNull ConfigManager config) {
        super.onReload(config);
        swapHitsToFlag = (int) Math.max(1.0, Math.min(50.0, config.getDoubleElse("mace.swap-hits", 5.0)));
        swapHitSwapsToFlag = (int) Math.max(1.0, Math.min(50.0, config.getDoubleElse("mace.swap-hit-swaps", 3.0)));
        cancelAfter = (int) Math.max(1.0, Math.min(50.0, config.getDoubleElse("mace.cancel-after", 3.0)));
        exempt.reload(config);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (player.disableGrim || exempt.contains(player)) return;
        PacketTypeCommon type = event.getPacketType();

        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            tick++;
        } else if (type == PacketType.Play.Client.HELD_ITEM_CHANGE) {
            onSlotChange(new WrapperPlayClientHeldItemChange(event).getSlot());
        } else if (type == PacketType.Play.Client.ATTACK
                || (type == PacketType.Play.Client.INTERACT_ENTITY
                && new WrapperPlayClientInteractEntity(event).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK)) {
            if (onAttack() && shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
            }
        }
    }

    private void onSlotChange(int slot) {
        if (slot < 0 || slot > 8) return;
        long now = System.currentTimeMillis();

        if (player.inventory.inventory.getHotbar(slot).getType() == ItemTypes.MACE) {
            swapToMaceTick = tick;
            hitSinceSwap = false;
        } else if (hitSinceSwap && swapToMaceTick == tick) {
            // mace -> hit -> something else, all in this tick
            record(swapHitSwaps, now, swapHitSwapsToFlag, "swap-hit-swap");
            hitSinceSwap = false;
            swapToMaceTick = -1L;
        }
    }

    private boolean onAttack() {
        if (swapToMaceTick == tick && !hitSinceSwap) {
            hitSinceSwap = true;
            int repeats = record(swapHits, System.currentTimeMillis(), swapHitsToFlag, "swap-hit");
            return repeats >= Math.min(cancelAfter, swapHitsToFlag);
        }
        return false;
    }

    /** @return how many events are inside the window now (including this one), before a flag clears them */
    private int record(ArrayDeque<Long> events, long now, int limit, String what) {
        events.addLast(now);
        while (!events.isEmpty() && now - events.peekFirst() > WINDOW_MS) events.pollFirst();
        int size = events.size();
        if (size >= limit) {
            flag(what + " x" + size + " in " + (WINDOW_MS / 1000) + "s");
            events.clear();
        }
        return size;
    }
}
