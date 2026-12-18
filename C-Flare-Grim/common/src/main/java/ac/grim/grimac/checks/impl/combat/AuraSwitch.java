package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayDeque;

/**
 * Switch / multi aura: attacking three or more DIFFERENT entities inside 5 ticks (250 ms). A hand has to turn the
 * camera for every target, so doing this once is already unusual and doing it three times in 20 seconds is a
 * target-cycling killaura. Pure packet timing, no aiming data, so it also catches auras that hide their rotations.
 */
@CheckData(name = "AuraSwitch", stableKey = "cflare.combat.aura_switch",
        description = "Attacked three or more different entities within 5 ticks, repeatedly", decay = 0.0)
public class AuraSwitch extends Check implements PreViaPacketReceiveListener {
    private static final int TICKS = 5;
    private static final int TARGETS = 3;
    private static final long WINDOW_MS = 20_000L;
    private static final int BURSTS_TO_FLAG = 3;

    private long tick = 0L;
    private final ArrayDeque<long[]> recent = new ArrayDeque<>(); // {tick, entityId}
    private final ArrayDeque<Long> bursts = new ArrayDeque<>();
    private long lastBurstTick = -100L;

    public AuraSwitch(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        PacketTypeCommon type = event.getPacketType();
        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            tick++;
            return;
        }

        int target;
        if (type == PacketType.Play.Client.ATTACK) {
            target = new WrapperPlayClientAttack(event).getEntityId();
        } else if (type == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity wrapper = new WrapperPlayClientInteractEntity(event);
            if (wrapper.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) return;
            target = wrapper.getEntityId();
        } else {
            return;
        }

        recent.addLast(new long[]{tick, target});
        while (!recent.isEmpty() && tick - recent.peekFirst()[0] > TICKS) recent.pollFirst();

        // distinct targets inside the window
        int distinct = 0;
        long[] seen = new long[recent.size()];
        for (long[] entry : recent) {
            boolean known = false;
            for (int i = 0; i < distinct; i++) {
                if (seen[i] == entry[1]) {
                    known = true;
                    break;
                }
            }
            if (!known) seen[distinct++] = entry[1];
        }

        if (distinct >= TARGETS && tick - lastBurstTick > TICKS) {
            lastBurstTick = tick;
            long now = System.currentTimeMillis();
            bursts.addLast(now);
            while (!bursts.isEmpty() && now - bursts.peekFirst() > WINDOW_MS) bursts.pollFirst();
            if (bursts.size() >= BURSTS_TO_FLAG) {
                flag("targets=" + distinct + " bursts=" + bursts.size() + " in " + (WINDOW_MS / 1000) + "s");
                bursts.clear();
            }
        }
    }
}
