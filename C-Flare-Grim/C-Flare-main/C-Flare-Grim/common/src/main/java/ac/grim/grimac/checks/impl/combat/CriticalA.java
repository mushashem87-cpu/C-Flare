package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PositionListener;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PositionUpdate;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import org.jetbrains.annotations.NotNull;

/**
 * Packet Criticals detector: catches tiny fake micro-hops (0 < |dy| < 0.12 with onGround=false)
 * sent right around an attack packet, cancelling the critical exploit hit.
 */
@CheckData(name = "CriticalA", stableKey = "cflare.combat.packet_criticals",
        description = "Attempted fake micro-hop packet criticals on attack", decay = 0.02)
public class CriticalA extends Check implements PositionListener, PreViaPacketReceiveListener {
    private boolean suspiciousAir = false;
    private double lastDy = 0.0;
    private double buffer = 0.0;

    public CriticalA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPositionUpdate(PositionUpdate update) {
        if (update.isTeleport() || player.disableGrim || player.wasTouchingWater || player.wasTouchingLava || player.inVehicle()) {
            suspiciousAir = false;
            return;
        }
        double dy = update.getTo().getY() - update.getFrom().getY();
        suspiciousAir = !update.isOnGround() && Math.abs(dy) > 1.0E-5 && Math.abs(dy) < 0.12 && Math.abs(lastDy) < 1.0E-4;
        lastDy = dy;
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        boolean attack = event.getPacketType() == PacketType.Play.Client.ATTACK
                || (event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY
                && new WrapperPlayClientInteractEntity(event).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK);
        if (!attack || !suspiciousAir) return;

        buffer += 1.0;
        if (buffer >= 2.0) {
            if (flag("dy=" + Math.round(lastDy * 10000.0) / 10000.0) && shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
            }
            buffer = 0.75;
        }
        suspiciousAir = false;
    }
}
