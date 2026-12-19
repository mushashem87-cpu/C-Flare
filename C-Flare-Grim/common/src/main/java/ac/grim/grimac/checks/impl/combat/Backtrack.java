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
 * Backtrack / FakeLag combat check.
 * <p>
 * Vanilla clients send a movement/flying packet roughly every tick (~50 ms) even when standing still.
 * Backtrack / FakeLag modules suppress or hold movement packets while continuing to send attacks against
 * stale (closer) target positions. Flags repeated attacks occurring more than 450 ms after the last
 * movement packet. Skips high-ping connections (> 220 ms) and warmup ticks after join so brief lag spikes
 * never cause false flags.
 */
@CheckData(name = "Backtrack", stableKey = "cflare.combat.backtrack",
        description = "Suppressed movement updates while landing attacks (Backtrack / FakeLag)", decay = 0.02)
public class Backtrack extends Check implements PreViaPacketReceiveListener {
    private static final long MAX_GAP_MS = 450L;
    private static final int MAX_PING_MS = 220;
    private static final int WARMUP_TICKS = 40;

    private long lastFlyingMs = 0L;
    private long ticks = 0L;
    private double buffer = 0.0;

    public Backtrack(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (player.disableGrim) return;
        PacketTypeCommon type = event.getPacketType();

        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            ticks++;
            lastFlyingMs = System.currentTimeMillis();
            return;
        }

        boolean attack = type == PacketType.Play.Client.ATTACK
                || (type == PacketType.Play.Client.INTERACT_ENTITY
                && new WrapperPlayClientInteractEntity(event).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK);
        if (!attack) return;

        if (ticks < WARMUP_TICKS || lastFlyingMs == 0L) return;

        int ping = safePing();
        if (ping > MAX_PING_MS) return;

        long gap = System.currentTimeMillis() - lastFlyingMs;
        if (gap > MAX_GAP_MS) {
            buffer += 1.0;
            if (buffer >= 4.0) {
                flag("move-gap=" + gap + "ms ping=" + ping + "ms");
                buffer = 1.5;
            }
        } else if (gap < 150L) {
            buffer = Math.max(0.0, buffer - 0.15);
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
