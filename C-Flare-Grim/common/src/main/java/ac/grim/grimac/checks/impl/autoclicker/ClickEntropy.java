package ac.grim.grimac.checks.impl.autoclicker;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;

/**
 * Statistical autoclicker check (kurtosis + duplicate-delay ratio) on swing packets (ARM_ANIMATION).
 * <p>
 * Catches "humanized" / randomized AutoClickers that spoof CPS and basic standard deviation limits
 * but still produce either:
 * 1) Over-uniform (platykurtic, excess kurtosis < -1.1) delay distributions (flat random(min, max)), or
 * 2) Unnaturally high exact equal-delay clustering (many identical millisecond gaps in a short window).
 * <p>
 * Skips high-ping players (> 180 ms) and ignores block-breaking / idle clicking via a rolling 25-swing window.
 */
@CheckData(name = "ClickEntropy", stableKey = "cflare.autoclicker.entropy",
        description = "Unnatural click distribution (flat randomization or duplicate-delay autoclicker)", decay = 0.02)
public class ClickEntropy extends Check implements PreViaPacketReceiveListener {
    private static final int SAMPLE_SIZE = 25;
    private static final long MIN_DT_MS = 25L;
    private static final long MAX_DT_MS = 250L;
    private static final int MAX_PING_MS = 180;

    private final long[] deltas = new long[SAMPLE_SIZE];
    private int count = 0;
    private int index = 0;
    private long lastSwingMs = 0L;
    private double buffer = 0.0;

    public ClickEntropy(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (player.disableGrim || event.getPacketType() != PacketType.Play.Client.ANIMATION) return;

        long now = System.currentTimeMillis();
        long prev = lastSwingMs;
        lastSwingMs = now;
        if (prev == 0L) return;

        long dt = now - prev;
        if (dt < MIN_DT_MS || dt > MAX_DT_MS) {
            if (dt > 1000L) {
                count = 0;
                index = 0;
                buffer = Math.max(0.0, buffer - 0.1);
            }
            return;
        }

        int ping = safePing();
        if (ping > MAX_PING_MS) return;

        deltas[index] = dt;
        index = (index + 1) % SAMPLE_SIZE;
        if (count < SAMPLE_SIZE) {
            count++;
            return;
        }

        // Compute mean, variance, excess kurtosis, and unique delay ratio
        double sum = 0.0;
        Map<Long, Integer> freq = new HashMap<>();
        for (long d : deltas) {
            sum += d;
            freq.merge(d, 1, Integer::sum);
        }
        double mean = sum / SAMPLE_SIZE;
        double m2 = 0.0;
        double m4 = 0.0;
        for (long d : deltas) {
            double diff = d - mean;
            double diff2 = diff * diff;
            m2 += diff2;
            m4 += diff2 * diff2;
        }
        double variance = m2 / SAMPLE_SIZE;
        if (variance < 1.0E-4) return;

        double excessKurtosis = (m4 / SAMPLE_SIZE) / (variance * variance) - 3.0;
        int maxBucket = 0;
        for (int c : freq.values()) {
            if (c > maxBucket) maxBucket = c;
        }
        double dupRatio = (double) maxBucket / SAMPLE_SIZE;

        boolean flatRandom = excessKurtosis < -1.15 && freq.size() >= 6 && mean <= 165.0;
        boolean equalDelay = dupRatio >= 0.60 && mean <= 150.0;

        if (flatRandom || equalDelay) {
            buffer += 1.0;
            if (buffer >= 3.0) {
                String tag = flatRandom ? "flat-random" : "equal-delay";
                flag(tag + " kurt=" + round2(excessKurtosis) + " dup=" + Math.round(dupRatio * 100) + "% mean=" + Math.round(mean) + "ms ping=" + ping + "ms");
                buffer = 1.0;
                count = 0;
                index = 0;
            }
        } else {
            buffer = Math.max(0.0, buffer - 0.12);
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
}
