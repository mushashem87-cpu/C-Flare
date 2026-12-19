package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.impl.aim.AimPredictMath;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import org.jetbrains.annotations.NotNull;

/**
 * TriggerBot / automated attack timing detector.
 * Measures inter-attack interval consistency during sustained combat; humans show wide reaction jitter,
 * while automated triggerbots produce tightly clustered millisecond intervals.
 */
@CheckData(name = "TriggerBotA", stableKey = "cflare.combat.triggerbot",
        description = "Attack intervals show inhumanly low timing variance", decay = 0.02)
public class TriggerBotA extends Check implements PreViaPacketReceiveListener {
    private static final int SAMPLE_SIZE = 10;
    private static final long MIN_INTERVAL_MS = 35L;
    private static final long MAX_INTERVAL_MS = 900L;

    private long lastAttackMs = 0L;
    private final long[] intervals = new long[SAMPLE_SIZE];
    private int count = 0;
    private int cursor = 0;
    private double buffer = 0.0;

    public TriggerBotA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        boolean attack = event.getPacketType() == PacketType.Play.Client.ATTACK
                || (event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY
                && new WrapperPlayClientInteractEntity(event).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK);
        if (!attack || player.disableGrim) return;

        long now = System.currentTimeMillis();
        if (lastAttackMs > 0L) {
            long dt = now - lastAttackMs;
            if (dt >= MIN_INTERVAL_MS && dt <= MAX_INTERVAL_MS) {
                intervals[cursor] = dt;
                cursor = (cursor + 1) % SAMPLE_SIZE;
                if (count < SAMPLE_SIZE) count++;

                if (count == SAMPLE_SIZE && cursor % 3 == 0) {
                    double std = AimPredictMath.intervalStdDev(intervals);
                    double mean = AimPredictMath.intervalMean(intervals);
                    if (std <= 14.0 && mean >= 70.0 && mean <= 650.0) {
                        buffer += 1.0;
                        if (buffer >= 2.0) {
                            flag("mean=" + Math.round(mean) + "ms std=" + Math.round(std * 10.0) / 10.0 + "ms");
                            buffer = 0.75;
                        }
                    } else {
                        buffer = Math.max(0.0, buffer - 0.3);
                    }
                }
            }
        }
        lastAttackMs = now;
    }
}
