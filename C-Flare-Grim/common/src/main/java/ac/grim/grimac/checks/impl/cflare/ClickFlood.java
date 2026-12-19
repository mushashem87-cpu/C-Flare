package ac.grim.grimac.checks.impl.cflare;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import org.jetbrains.annotations.NotNull;

/**
 * Inventory click flood (ChestStealer / AutoArmor / InventoryCleaner speed hacks, dupe-style spam).
 * Dragging items over a full inventory can send ~54 clicks in one burst, so the limit is per second
 * and deliberately high.
 */
@CheckData(name = "ClickFlood", stableKey = "cflare.packets.click_flood",
        description = "Sent an abnormal number of inventory click packets per second", decay = 0.02)
public class ClickFlood extends Check implements PreViaPacketReceiveListener {
    private static final long WINDOW_MS = 1000L;
    private static final int MAX_PER_SECOND = 160;

    private long windowStart = 0L;
    private int count = 0;
    private boolean flaggedThisWindow = false;

    public ClickFlood(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (player.disableGrim) return;
        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;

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
                flag("clicks=" + count + "/s (max " + MAX_PER_SECOND + ")");
            }
            if (shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
            }
        }
    }
}
