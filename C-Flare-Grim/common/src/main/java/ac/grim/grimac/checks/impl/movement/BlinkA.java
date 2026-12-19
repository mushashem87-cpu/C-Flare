package ac.grim.grimac.checks.impl.movement;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.jetbrains.annotations.NotNull;

/**
 * Blink / packet-choke detector (targets DoomsDay Blink):
 * Flags when a player goes silent for >= 650ms and then dumps a burst of >= 10 movement packets in < 80ms.
 */
@CheckData(name = "BlinkA", stableKey = "cflare.player.blink",
        description = "Held and dumped movement packets in a blink burst", decay = 0.02)
public class BlinkA extends Check implements PreViaPacketReceiveListener {
    private static final long GAP_MS = 650L;
    private static final long BURST_WINDOW_MS = 80L;
    private static final int BURST_COUNT = 10;

    private long lastPacketMs = 0L;
    private long burstStartMs = 0L;
    private int burstCount = 0;
    private boolean sawGap = false;

    public BlinkA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (!WrapperPlayClientPlayerFlying.isFlying(event.getPacketType()) || player.disableGrim) return;

        long now = System.currentTimeMillis();
        if (lastPacketMs > 0L && now - lastPacketMs >= GAP_MS) {
            sawGap = true;
            burstStartMs = now;
            burstCount = 1;
        } else if (sawGap) {
            if (now - burstStartMs <= BURST_WINDOW_MS) {
                burstCount++;
                if (burstCount >= BURST_COUNT) {
                    if (flag("burst=" + burstCount + " in " + (now - burstStartMs) + "ms") && shouldModifyPackets()) {
                        player.getSetbackTeleportUtil().executeNonSimulatingSetback();
                    }
                    sawGap = false;
                    burstCount = 0;
                }
            } else {
                sawGap = false;
                burstCount = 0;
            }
        }
        lastPacketMs = now;
    }
}
