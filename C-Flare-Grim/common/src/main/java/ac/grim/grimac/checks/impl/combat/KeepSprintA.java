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
 * KeepSprint detector: in vanilla Minecraft, attacking an entity while sprinting multiplies horizontal
 * speed by ~0.6. Cheats that keep full sprint velocity on hit preserve ~95%+ speed repeatedly.
 */
@CheckData(name = "KeepSprintA", stableKey = "cflare.combat.keepsprint",
        description = "Maintained full sprint velocity after attacking an entity", decay = 0.02)
public class KeepSprintA extends Check implements PreViaPacketReceiveListener, PositionListener {
    private boolean attackedWhileSprinting = false;
    private double preAttackXZ = 0.0;
    private double lastXZ = 0.0;
    private double buffer = 0.0;
    private long lastSwingNanos;
    private boolean hasPreviousSwing;
    /**
     * Vanilla only slows the attacker on a (nearly) fully charged sprint hit: spam clicks, and hits during
     * the target's invulnerability, keep full speed legitimately. Only attacks after this pause are judged.
     */
    private static final long MIN_CHARGE_NANOS = 1_100_000_000L;

    public KeepSprintA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        // The swing follows its attack packet, so this is still the PREVIOUS click when an attack arrives.
        if (event.getPacketType() == PacketType.Play.Client.ANIMATION) {
            lastSwingNanos = System.nanoTime();
            hasPreviousSwing = true;
            return;
        }
        boolean attack = event.getPacketType() == PacketType.Play.Client.ATTACK
                || (event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY
                && new WrapperPlayClientInteractEntity(event).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK);
        if (!attack || player.disableGrim || !hasPreviousSwing) return;
        if (System.nanoTime() - lastSwingNanos < MIN_CHARGE_NANOS) return;

        if (player.isSprinting && lastXZ >= 0.24 && !player.inVehicle() && !player.isGliding && !player.isFlying) {
            attackedWhileSprinting = true;
            preAttackXZ = lastXZ;
        }
    }

    @Override
    public void onPositionUpdate(PositionUpdate update) {
        if (update.isTeleport()) {
            attackedWhileSprinting = false;
            preAttackXZ = 0.0;
            lastXZ = 0.0;
            buffer = 0.0;
            return;
        }
        double xz = Math.hypot(update.getTo().getX() - update.getFrom().getX(),
                update.getTo().getZ() - update.getFrom().getZ());
        if (attackedWhileSprinting) {
            attackedWhileSprinting = false;
            if (xz >= preAttackXZ * 0.94 && xz >= 0.23 && player.isSprinting) {
                buffer += 1.0;
                if (buffer >= 3.0) {
                    flag("kept=" + Math.round((xz / preAttackXZ) * 100) + "% xz=" + Math.round(xz * 100.0) / 100.0);
                    buffer = 1.0;
                }
            } else {
                buffer = Math.max(0.0, buffer - 0.5);
            }
        }
        lastXZ = xz;
    }
}
