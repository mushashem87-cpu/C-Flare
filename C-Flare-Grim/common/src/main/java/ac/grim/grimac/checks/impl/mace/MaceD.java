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
 * Active Automated Mace combo blocker (targets HitsOnly / AutoMace mods):
 * Detects AND cancels airborne/gliding "swap to MACE -> attack within 0-1 tick -> swap back within 2 ticks" hits.
 * Includes inter-combo timing variance (std / auto-rhythm) & ping diagnostic in flag output.
 */
@CheckData(name = "MaceD", stableKey = "cflare.mace.auto_combo",
        description = "Repeated automated airborne mace swap-hit-return combo", decay = 0.0)
public class MaceD extends Check implements PreViaPacketReceiveListener {
    private static final long WINDOW_MS = 90_000L;
    private static final double AUTO_RHYTHM_STD_MS = 180.0;
    // No initialisers on purpose: onReload runs inside the Check constructor and an initialiser would overwrite its values.
    private int combosToFlag;
    private int cancelAfter;
    private final ArrayDeque<Long> zeroTickHits = new ArrayDeque<>();

    private long tick = 0L;
    private long maceSwapTick = -100L;
    private long maceHitTick = -100L;
    private boolean hitAirborne = false;
    private final ArrayDeque<Long> combos = new ArrayDeque<>();

    public MaceD(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(@NotNull ConfigManager config) {
        super.onReload(config);
        combosToFlag = (int) Math.max(1.0, Math.min(50.0, config.getDoubleElse("mace.auto-combos", 3.0)));
        cancelAfter = (int) Math.max(1.0, Math.min(50.0, config.getDoubleElse("mace.cancel-after", 3.0)));
        ExemptList.reload(config);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (player.disableGrim || ExemptList.contains(player)) return;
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
                // Cancel automated 0-tick airborne mace hits once they repeat (mace.cancel-after)
                if (tick == maceSwapTick) {
                    long now = System.currentTimeMillis();
                    zeroTickHits.addLast(now);
                    while (!zeroTickHits.isEmpty() && now - zeroTickHits.peekFirst() > WINDOW_MS) zeroTickHits.pollFirst();
                    if (zeroTickHits.size() >= (cancelAfter > 0 ? cancelAfter : 3) && shouldModifyPackets()) {
                        event.setCancelled(true);
                        player.onPacketCancel();
                    }
                }
            }
        }
    }

    private void recordCombo(String detail) {
        long now = System.currentTimeMillis();
        combos.addLast(now);
        while (!combos.isEmpty() && now - combos.peekFirst() > WINDOW_MS) combos.pollFirst();
        if (combos.size() >= (combosToFlag > 0 ? combosToFlag : 3)) {
            double std = intervalStdDev(combos);
            String rhythm = (combos.size() >= 3 && std >= 0.0 && std < AUTO_RHYTHM_STD_MS) ? " auto-rhythm" : "";
            String stdText = std >= 0.0 ? (" std=" + Math.round(std) + "ms") : "";
            flag("auto-mace x" + combos.size() + " " + detail + stdText + rhythm + " ping=" + safePing() + "ms");
            combos.clear();
        }
    }

    private static double intervalStdDev(ArrayDeque<Long> timestamps) {
        int n = timestamps.size();
        if (n < 3) return -1.0;
        long[] arr = new long[n];
        int i = 0;
        for (long t : timestamps) arr[i++] = t;
        int m = n - 1;
        double sum = 0.0;
        for (int j = 0; j < m; j++) sum += (arr[j + 1] - arr[j]);
        double mean = sum / m;
        double sq = 0.0;
        for (int j = 0; j < m; j++) {
            double d = (arr[j + 1] - arr[j]) - mean;
            sq += d * d;
        }
        return Math.sqrt(sq / m);
    }

    private int safePing() {
        try {
            return Math.max(0, player.getTransactionPing());
        } catch (Throwable ignored) {
            return 0;
        }
    }
}
