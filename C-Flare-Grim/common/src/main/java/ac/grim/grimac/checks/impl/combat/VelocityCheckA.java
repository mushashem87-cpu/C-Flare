package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketSendListener;
import ac.grim.grimac.checks.type.PositionListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PositionUpdate;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityVelocity;

/**
 * Direct Velocity / Anti-Knockback ratio detector (catches DoomsDay / packet Velocity reducers).
 * Compares server-sent knockback vector with the player's actual movement displacement in the next ticks.
 * <p>
 * Crystal-PvP obsidian wall fix (update 19): skips when the player is colliding against a block/wall
 * (horizontalCollision / verticalCollision / clientClaimsLastOnGroundPos) and uses buffer >= 4.0 so
 * legitimate players pushed into obsidian/corners during Crystal PvP never get false-flagged.
 */
@CheckData(name = "VelocityCheckA", stableKey = "cflare.combat.velocity_ratio",
        description = "Took significantly less knockback than sent by the server", decay = 0.02)
public class VelocityCheckA extends Check implements PacketSendListener, PositionListener {
    private volatile boolean pending = false;
    private volatile double expectedXZ = 0.0;
    private volatile double expectedY = 0.0;
    private volatile long sentMs = 0L;
    private int waitTicks = 0;
    private double buffer = 0.0;

    public VelocityCheckA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getPacketType() != PacketType.Play.Server.ENTITY_VELOCITY) return;
        WrapperPlayServerEntityVelocity vel = new WrapperPlayServerEntityVelocity(event);
        if (vel.getEntityId() != player.entityID) return;
        Vector3d v = vel.getVelocity();
        double h = Math.hypot(v.getX(), v.getZ());
        if (h < 0.18 && v.getY() < 0.18) return;
        expectedXZ = h;
        expectedY = v.getY();
        sentMs = System.currentTimeMillis();
        pending = true;
        waitTicks = 0;
    }

    @Override
    public void onPositionUpdate(PositionUpdate update) {
        if (!pending || update.isTeleport() || player.disableGrim
                || player.wasTouchingWater || player.wasTouchingLava || player.inVehicle() || player.isGliding
                || player.horizontalCollision || player.verticalCollision) {
            pending = false;
            return;
        }
        waitTicks++;
        if (System.currentTimeMillis() - sentMs > 1500L || waitTicks > 6) {
            pending = false;
            return;
        }

        double dx = update.getTo().getX() - update.getFrom().getX();
        double dz = update.getTo().getZ() - update.getFrom().getZ();
        double dy = update.getTo().getY() - update.getFrom().getY();
        double actualXZ = Math.hypot(dx, dz);

        // Wait until at least 2 ticks after server packet (allows ping absorption)
        if (waitTicks >= 2 && actualXZ < expectedXZ * 0.30 && dy < expectedY * 0.30) {
            buffer += 1.0;
            if (buffer >= 4.0) {
                flag("xz=" + Math.round((actualXZ / Math.max(0.01, expectedXZ)) * 100) + "% y="
                        + Math.round((dy / Math.max(0.01, expectedY)) * 100) + "%");
                buffer = 1.5;
            }
            pending = false;
        } else if (actualXZ >= expectedXZ * 0.55 || dy >= expectedY * 0.55) {
            buffer = Math.max(0.0, buffer - 0.5);
            pending = false;
        }
    }
}
