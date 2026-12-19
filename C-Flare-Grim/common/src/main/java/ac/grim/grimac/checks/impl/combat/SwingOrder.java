package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.jetbrains.annotations.NotNull;

/**
 * Per-tick attack-to-swing pairing check.
 * <p>
 * In vanilla Minecraft, attacking an entity sends a matching ARM_ANIMATION swing packet in the same tick.
 * Silent / NoSwing KillAura modules sometimes skip swings or delay them into a later tick to bypass simple checks.
 * Uses a forgiving buffer (>= 4.0) so lag or version transitions never trigger false flags.
 */
@CheckData(name = "SwingOrder", stableKey = "cflare.combat.swing_order",
        description = "Repeated attacks sent without a matching arm swing in the same client tick", decay = 0.03)
public class SwingOrder extends Check implements PreViaPacketReceiveListener {
    private boolean attackedThisTick = false;
    private boolean swungThisTick = false;
    private double buffer = 0.0;

    public SwingOrder(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (player.disableGrim) return;
        PacketTypeCommon type = event.getPacketType();

        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            if (attackedThisTick && !swungThisTick) {
                buffer += 1.0;
                if (buffer >= 4.0) {
                    flag("attack-without-swing-in-tick ping=" + safePing() + "ms");
                    buffer = 1.5;
                }
            } else if (attackedThisTick && swungThisTick) {
                buffer = Math.max(0.0, buffer - 0.25);
            }
            attackedThisTick = false;
            swungThisTick = false;
            return;
        }

        if (type == PacketType.Play.Client.ANIMATION) {
            swungThisTick = true;
            return;
        }

        boolean attack = type == PacketType.Play.Client.ATTACK
                || (type == PacketType.Play.Client.INTERACT_ENTITY
                && new WrapperPlayClientInteractEntity(event).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK);
        if (attack) {
            attackedThisTick = true;
        }
    }

    private int safePing() {
        try {
            return Math.max(0, player.getTransactionPing());
        } catch (Throwable ignored) {
            return 0;
        }
    }
}
