package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.jetbrains.annotations.NotNull;

/**
 * Backtrack / FakeLag combat check (wired with CombatMath.StallTracker in update 30).
 * <p>
 * Flags repeated episodes where movement packets were held (> 450 ms) and either an attack arrived
 * during the missing-movement gap or the stall was selective (pongs kept arriving) with an attack in
 * the release burst. Legitimate GC pauses and network stalls are filtered out.
 */
@CheckData(name = "Backtrack", stableKey = "cflare.combat.backtrack",
        description = "Suppressed movement updates while landing attacks (Backtrack / FakeLag)", decay = 0.02)
public class Backtrack extends Check implements PreViaPacketReceiveListener {
    private static final long MAX_GAP_MS = 450L;
    private static final int MAX_PING_MS = 220;
    private static final int WARMUP_TICKS = 40;

    private final CombatMath.StallTracker stallTracker = new CombatMath.StallTracker();
    private long ticks = 0L;
    private double buffer = 0.0;

    public Backtrack(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (player.disableGrim) return;
        PacketTypeCommon type = event.getPacketType();
        long now = System.currentTimeMillis();

        if (isTransaction(type)) {
            stallTracker.onPong(now);
            return;
        }

        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            ticks++;
            CombatMath.StallTracker.Episode ep = stallTracker.onTick(now);
            if (ticks < WARMUP_TICKS || ep == null) return;

            int ping = safePing();
            if (ping > MAX_PING_MS) return;

            boolean suspicious = ep.gapMs > MAX_GAP_MS && (ep.attackInGap || (ep.selective && ep.attackInBurst));
            if (suspicious) {
                buffer += 1.0;
                if (buffer >= 3.0) {
                    flag("gap=" + ep.gapMs + "ms burst=" + ep.burstTicks + "t"
                            + (ep.selective ? " selective" : "")
                            + (ep.attackInGap ? " atk-gap" : " atk-burst")
                            + " ping=" + ping + "ms");
                    buffer = 1.0;
                }
            } else {
                buffer = Math.max(0.0, buffer - 0.25);
            }
            return;
        }

        boolean attack = type == PacketType.Play.Client.ATTACK
                || (type == PacketType.Play.Client.INTERACT_ENTITY
                && new WrapperPlayClientInteractEntity(event).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK);
        if (attack && ticks >= WARMUP_TICKS) {
            stallTracker.onAttack(now);
        }
    }

    private int safePing() {
        try {
            return Math.max(0, player.getTransactionPing());
        } catch (Throwable ignored) {
            return 0;
        }
    }
}
