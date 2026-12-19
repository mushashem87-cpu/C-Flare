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
 * NoSwing detector (targets DoomsDay NoSwing / silent attack modules):
 * Vanilla clients always send an ANIMATION swing packet around every entity attack.
 */
@CheckData(name = "NoSwingA", stableKey = "cflare.combat.noswing",
        description = "Attacked an entity without sending an arm swing packet", decay = 0.02)
public class NoSwingA extends Check implements PreViaPacketReceiveListener {
    private boolean pendingAttack = false;
    private boolean swungThisTick = false;
    private double buffer = 0.0;

    public NoSwingA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        PacketTypeCommon type = event.getPacketType();
        if (player.disableGrim) return;

        if (type == PacketType.Play.Client.ANIMATION) {
            swungThisTick = true;
            pendingAttack = false;
            buffer = Math.max(0.0, buffer - 0.25);
            return;
        }

        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            if (pendingAttack && !swungThisTick) {
                buffer += 1.0;
                if (buffer >= 2.0) {
                    flag("no-swing-on-attack");
                    buffer = 0.5;
                }
            }
            pendingAttack = false;
            swungThisTick = false;
            return;
        }

        boolean attack = type == PacketType.Play.Client.ATTACK
                || (type == PacketType.Play.Client.INTERACT_ENTITY
                && new WrapperPlayClientInteractEntity(event).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK);
        if (attack) {
            pendingAttack = true;
        }
    }
}
