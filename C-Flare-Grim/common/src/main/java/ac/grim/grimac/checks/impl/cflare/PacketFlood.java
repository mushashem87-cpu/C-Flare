package ac.grim.grimac.checks.impl.cflare;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Global packet flood guard (crashers, lag machines, packet-spam exploits).
 * A vanilla client sends roughly 20-60 packets per second; anything above MAX_PER_SECOND is dropped
 * before it reaches the rest of the anticheat or the server.
 */
@CheckData(name = "PacketFlood", stableKey = "cflare.packets.flood",
        description = "Sent an abnormal number of packets per second", decay = 0.02)
public class PacketFlood extends Check implements PreViaPacketReceiveListener {
    private static final long WINDOW_MS = 1000L;
    private static final int MAX_PER_SECOND = 600;

    private long windowStart = 0L;
    private int count = 0;
    private boolean flaggedThisWindow = false;

    public PacketFlood(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (player.disableGrim) return;

        long now = System.currentTimeMillis();
        if (now - windowStart >= WINDOW_MS) {
            windowStart = now;
            count = 0;
            flaggedThisWindow = false;
        }

        count++;
        if (count > MAX_PER_SECOND) {
            if (!flaggedThisWindow) {
                flaggedThisWindow = true;
                flag("packets=" + count + "/s (max " + MAX_PER_SECOND + ")");
            }
            if (shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
            }
        }
    }
}
