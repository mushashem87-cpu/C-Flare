package ac.grim.grimac.checks.impl.scaffolding;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;

/**
 * Polar / Karhu style scaffold / auto-bridge rhythm variance check.
 * <p>
 * Measures the timing consistency between rapid block placements (80..450 ms apart).
 * Legit fast-bridgers vary naturally; automated Scaffold / SafeWalk / AutoBridge modules
 * place blocks with robotic regularity (stddev < 5.0 ms and CV < 0.03 across 14 placements).
 * Skips high-ping players (> 180 ms) so packet bunching never causes false flags.
 */
@CheckData(name = "ScaffoldRhythm", stableKey = "cflare.world.scaffold_rhythm",
        description = "Robotic low-variance block placement rhythm (automated scaffold / autobridge)", decay = 0.02)
public class ScaffoldRhythm extends Check implements PacketReceiveListener {
    private static final int SAMPLE_SIZE = 14;
    private static final long MIN_INTERVAL_MS = 80L;
    private static final long MAX_INTERVAL_MS = 450L;
    private static final double MAX_STDDEV_MS = 5.0;
    private static final double MAX_CV = 0.03;
    private static final int MAX_PING_MS = 180;

    private final long[] intervals = new long[SAMPLE_SIZE];
    private int count = 0;
    private int index = 0;
    private long lastPlaceMs = 0L;
    private double buffer = 0.0;

    public ScaffoldRhythm(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (player.disableGrim || event.getPacketType() != PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT) return;

        long now = System.currentTimeMillis();
        long prev = lastPlaceMs;
        lastPlaceMs = now;
        if (prev == 0L) return;

        long dt = now - prev;
        if (dt < MIN_INTERVAL_MS || dt > MAX_INTERVAL_MS) {
            if (dt > 800L) {
                count = 0;
                index = 0;
                buffer = Math.max(0.0, buffer - 0.1);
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
            buffer = Math.max(0.0, buffer - 0.08);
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
