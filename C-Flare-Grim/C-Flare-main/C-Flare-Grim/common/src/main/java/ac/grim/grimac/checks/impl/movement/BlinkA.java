package ac.grim.grimac.checks.impl.movement;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.impl.combat.CombatMath;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.jetbrains.annotations.NotNull;

/**
 * Blink / selective packet-choke detector (wired with CombatMath.StallTracker in update 30).
 * Flags when movement tick packets stall for >= 650ms while transaction pongs kept arriving
 * (distinguishing real client freezes/network hiccups from selective movement holds).
 */
@CheckData(name = "BlinkA", stableKey = "cflare.player.blink",
        description = "Held and dumped movement packets in a blink burst", decay = 0.02)
public class BlinkA extends Check implements PreViaPacketReceiveListener {
    private static final long GAP_MS = 650L;
    private static final int MIN_BURST_TICKS = 3;

    private final CombatMath.StallTracker stallTracker = new CombatMath.StallTracker();

    public BlinkA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (player.disableGrim) return;
        PacketTypeCommon type = event.getPacketType();
        long now = System.currentTimeMillis();

        if (isTransaction(type)) {
            stallTracker.onPong(now);
            return;
        }
        if (!WrapperPlayClientPlayerFlying.isFlying(type)) return;

        CombatMath.StallTracker.Episode ep = stallTracker.onTick(now);
        if (ep != null && ep.gapMs >= GAP_MS && ep.selective && ep.burstTicks >= MIN_BURST_TICKS) {
            if (flag("gap=" + ep.gapMs + "ms burst=" + ep.burstTicks + "t selective") && shouldModifyPackets()) {
                player.getSetbackTeleportUtil().executeNonSimulatingSetback();
            }
        }
    }
}
