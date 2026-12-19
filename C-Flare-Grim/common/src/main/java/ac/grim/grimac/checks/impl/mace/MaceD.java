package ac.grim.grimac.checks.impl.mace;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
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
 * Active Automated Mace combo blocker (targets HitsOnly / AutoMace mods):
 * Detects AND cancels airborne/gliding "swap to MACE -> attack within 0-1 tick -> swap back within 2 ticks" hits.
 */
@CheckData(name = "MaceD", stableKey = "cflare.mace.auto_combo",
        description = "Repeated automated airborne mace swap-hit-return combo", decay = 0.0)
public class MaceD extends Check implements PreViaPacketReceiveListener {
    private static final long WINDOW_MS = 90_000L;
    private static final int COMBOS_TO_FLAG = 1;

    private long tick = 0L;
    private long maceSwapTick = -100L;
    private long maceHitTick = -100L;
    private boolean hitAirborne = false;
    private final ArrayDeque<Long> combos = new ArrayDeque<>();

    public MaceD(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        PacketTypeCommon type = event.getPacketType();

        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            tick++;
            return;
        }

        if (type == PacketType.Play.Client.HELD_ITEM_CHANGE) {
            int slot = new WrapperPlayClientHeldItemChange(event).getSlot();
            if (slot < 0 || slot > 8) return;

            if (player.inventory.inventory.getHotbar(slot).getType() == ItemTypes.MACE) {
                maceSwapTick = tick;
                maceHitTick = -100L;
                hitAirborne = false;
            } else if (hitAirborne && maceHitTick >= 0 && tick - maceHitTick <= 2) {
                recordCombo("swap=" + (maceHitTick - maceSwapTick) + "t ret=" + (tick - maceHitTick) + "t");
                maceHitTick = -100L;
                hitAirborne = false;
            }
            return;
        }

        boolean attack = type == PacketType.Play.Client.ATTACK
                || (type == PacketType.Play.Client.INTERACT_ENTITY
                && new WrapperPlayClientInteractEntity(event).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK);
        if (attack && maceSwapTick >= 0 && tick - maceSwapTick <= 1) {
            boolean airborne = !player.onGround || player.isGliding || player.fallDistance >= 1.2;
            if (airborne && player.inventory.getHeldItem().getType() == ItemTypes.MACE) {
                maceHitTick = tick;
                hitAirborne = true;
                // Cancel automated 0-tick airborne mace hit immediately
                if (tick == maceSwapTick && shouldModifyPackets()) {
                    event.setCancelled(true);
                    player.onPacketCancel();
                }
            }
        }
    }

    private void recordCombo(String detail) {
        long now = System.currentTimeMillis();
        combos.addLast(now);
        while (!combos.isEmpty() && now - combos.peekFirst() > WINDOW_MS) combos.pollFirst();
        if (combos.size() >= COMBOS_TO_FLAG) {
            flag("auto-mace x" + combos.size() + " " + detail);
            combos.clear();
        }
    }
}
