package ac.grim.grimac.checks.impl.cflare;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.jetbrains.annotations.NotNull;

/**
 * PingSpoof detector (wired with PingWindow in update 30).
 * <p>
 * PingSpoof modules delay KEEP_ALIVE replies to fake higher ping while continuing to answer
 * TRANSACTION/PING packets and send normal movement ticks at low latency.
 * Compares keepAlivePing against the 60-second rolling MAX transaction ping (via {@link PingWindow})
 * so an old lag spike that Paper's KeepAlive smoothing has not forgotten yet never false-flags.
 */
@CheckData(name = "PingSpoof", stableKey = "cflare.packet.pingspoof",
        description = "KeepAlive ping is artificially inflated far above real transaction ping", decay = 0.02)
public class PingSpoof extends Check implements PreViaPacketReceiveListener {
    private static final int WARMUP_TICKS = 80;
    private static final int CHECK_INTERVAL_TICKS = 20;
    private static final int MIN_PING_DIFF_MS = 180;
    private static final double MIN_PING_RATIO = 2.0;

    private final PingWindow txWindow = new PingWindow(12, 5_000L);
    private long ticks = 0L;
    private double buffer = 0.0;

    public PingSpoof(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (player.disableGrim) return;
        PacketTypeCommon type = event.getPacketType();
        if (!WrapperPlayClientPlayerFlying.isFlying(type)) return;

        ticks++;
        if (ticks < WARMUP_TICKS || ticks % CHECK_INTERVAL_TICKS != 0) return;

        int keepAlivePing = safeKeepAlivePing();
        int txPing = safeTxPing();
        if (txPing <= 0 || keepAlivePing <= 0) return;

        long now = System.currentTimeMillis();
        txWindow.add(now, txPing);
        if (txWindow.filledBuckets(now) < 2) return;

        int baselineTx = Math.max(txPing, txWindow.max(now));
        int diff = keepAlivePing - baselineTx;
        double ratio = (double) keepAlivePing / Math.max(10.0, baselineTx);

        if (diff >= MIN_PING_DIFF_MS && ratio >= MIN_PING_RATIO) {
            buffer += 1.0;
            if (buffer >= 4.0) {
                flag("ka=" + keepAlivePing + "ms tx=" + txPing + "ms maxTx=" + baselineTx + "ms diff=" + diff + "ms");
                buffer = 1.5;
            }
        } else {
            buffer = Math.max(0.0, buffer - 0.35);
        }
    }

    private int safeKeepAlivePing() {
        try {
            return Math.max(0, player.getKeepAlivePing());
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private int safeTxPing() {
        try {
            return Math.max(0, player.getTransactionPing());
        } catch (Throwable ignored) {
            return 0;
        }
    }
}
