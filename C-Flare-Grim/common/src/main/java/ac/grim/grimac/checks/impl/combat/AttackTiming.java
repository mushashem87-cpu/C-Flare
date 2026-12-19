package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import org.jetbrains.annotations.NotNull;

/**
 * Polar / Karhu style inter-attack timing variance check.
 * <p>
 * Catches smart 1.9+/1.21.x cooldown-locked KillAuras, TriggerBots, and low-CPS AutoClickers that stay
 * completely under CPS limits by hitting every fixed interval (e.g. 500ms / 625ms / 100ms).
 * Human combat attacks naturally have high coefficient of variation (CV >= 0.08), whereas automated timers
 * cluster tightly (stddev < 6.0 ms and CV < 0.025 across 16 consecutive combat hits).
 * Skips high-ping connections (> 180 ms) so packet coalescing never causes false flags.
 */
@CheckData(name = "AttackTiming", stableKey = "cflare.combat.attack_timing",
        description = "Robotic low-variance timing between attacks (cooldown-locked aura / triggerbot)", decay = 0.02)
public class AttackTiming extends Check implements PreViaPacketReceiveListener {
    private static final int SAMPLE_SIZE = 16;
    private static final long MIN_INTERVAL_MS = 80L;
    private static final long MAX_INTERVAL_MS = 1500L;
    private static final double MAX_STDDEV_MS = 6.0;
    private static final double MAX_CV = 0.025;
    private static final int MAX_PING_MS = 180;

    private final long[] intervals = new long[SAMPLE_SIZE];
    private int count = 0;
    private int index = 0;
    private long lastAttackMs = 0L;
    private double buffer = 0.0;

    public AttackTiming(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (player.disableGrim) return;
        PacketTypeCommon type = event.getPacketType();

        boolean attack = type == PacketType.Play.Client.ATTACK
                || (type == PacketType.Play.Client.INTERACT_ENTITY
                && new WrapperPlayClientInteractEntity(event).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK);
        if (!attack) return;

        long now = System.currentTimeMillis();
        long prev = lastAttackMs;
        lastAttackMs = now;
        if (prev == 0L) return;

        long dt = now - prev;
        if (dt < MIN_INTERVAL_MS || dt > MAX_INTERVAL_MS) {
            // Reset window after a long pause so unrelated fights are never mixed
            if (dt > MAX_INTERVAL_MS) {
                count = 0;
                index = 0;
                buffer = Math.max(0.0, buffer - 0.15);
            }
            return;
        }

        int ping = safePing();
        if (ping > MAX_PING_MS) return;

        intervals[index] = dt;
        index = (index + 1) % SAMPLE_SIZE;
        if (count < SAMPLE_SIZE) {
            count++;
            return;
        }

        double sum = 0.0;
        for (long v : intervals) sum += v;
        double mean = sum / SAMPLE_SIZE;
        if (mean <= 0.0) return;

        double sq = 0.0;
        for (long v : intervals) {
            double d = v - mean;
            sq += d * d;
        }
        double stddev = Math.sqrt(sq / SAMPLE_SIZE);
        double cv = stddev / mean;

        if (stddev < MAX_STDDEV_MS && cv < MAX_CV) {
            buffer += 1.0;
            if (buffer >= 2.0) {
                flag("mean=" + Math.round(mean) + "ms std=" + round2(stddev) + "ms cv=" + round3(cv) + " ping=" + ping + "ms");
                buffer = 0.75;
                count = 0;
                index = 0;
            }
        } else {
            buffer = Math.max(0.0, buffer - 0.1);
        }
    }

    private int safePing() {
        try {
            return Math.max(0, player.getTransactionPing());
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static double round3(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }
}
