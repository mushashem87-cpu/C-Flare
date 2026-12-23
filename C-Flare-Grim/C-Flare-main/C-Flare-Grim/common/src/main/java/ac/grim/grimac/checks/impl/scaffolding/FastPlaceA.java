package ac.grim.grimac.checks.impl.scaffolding;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;

/**
 * FastPlace detector (targets DoomsDay FastPlace / Nuker / Scaffold):
 * Flags & cancels excessive block placements firing faster than vanilla right-click pacing.
 */
@CheckData(name = "FastPlaceA", stableKey = "cflare.world.fastplace",
        description = "Placed blocks faster than allowed by vanilla cooldown", decay = 0.02)
public class FastPlaceA extends Check implements PacketReceiveListener {
    private static final long MIN_INTERVAL_MS = 45L;
    private static final int STREAK_TO_FLAG = 5;

    private long lastPlaceMs = 0L;
    private int streak = 0;

    public FastPlaceA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT || player.disableGrim) return;

        long now = System.currentTimeMillis();
        long dt = lastPlaceMs > 0L ? now - lastPlaceMs : 9999L;
        lastPlaceMs = now;

        if (dt <= MIN_INTERVAL_MS) {
            streak++;
            if (streak >= STREAK_TO_FLAG) {
                if (flag("dt=" + dt + "ms streak=" + streak) && shouldModifyPackets()) {
                    event.setCancelled(true);
                    player.onPacketCancel();
                }
                streak = 2;
            }
        } else if (dt > 180L) {
            streak = 0;
        }
    }
}
