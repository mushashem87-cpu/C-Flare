package ac.grim.grimac.checks.impl.cflare;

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
 * Creative inventory packet flood (item / NBT dupe and crash spam).
 * Counts matching packets per one-second window and flags + drops everything above the limit.
 */
@CheckData(name = "CreativeFlood", stableKey = "cflare.packets.creative_flood",
        description = "Sent an abnormal number of creative inventory packets per second", decay = 0.02)
public class CreativeFlood extends Check implements PreViaPacketReceiveListener {
    private static final long WINDOW_MS = 1000L;
    private static final int MAX_PER_SECOND = 80;

    private long windowStart = 0L;
    private int count = 0;
    private boolean flaggedThisWindow = false;

    public CreativeFlood(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (player.disableGrim) return;
        PacketTypeCommon type = event.getPacketType();
        if (!matches(event, type)) return;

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

    private boolean matches(PacketReceiveEvent event, PacketTypeCommon type) {
        return type == PacketType.Play.Client.CREATIVE_INVENTORY_ACTION;
    }
}
