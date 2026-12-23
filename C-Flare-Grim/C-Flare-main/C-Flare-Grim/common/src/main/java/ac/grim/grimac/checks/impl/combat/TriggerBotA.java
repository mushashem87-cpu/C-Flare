package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.attribute.Attributes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.jetbrains.annotations.NotNull;

/**
 * TriggerBot / weapon-cooldown lock detector (wired with CombatMath.CooldownLock in update 30).
 * Works strictly in CLIENT TICKS (immune to ping/lag bursts): collects 24 consecutive cooldown-gated
 * hits with no miss swings in between and flags when >= 92% land on the exact same tick offset.
 * Alert-only under Combat in punishments/en.yml.
 */
@CheckData(name = "TriggerBotA", stableKey = "cflare.combat.triggerbot",
        description = "Attack intervals lock to the exact weapon cooldown tick", decay = 0.02)
public class TriggerBotA extends Check implements PreViaPacketReceiveListener {
    private final CombatMath.CooldownLock cooldownLock = new CombatMath.CooldownLock();
    private int ticksSinceAttack = 1000;
    private int swingsSinceAttack = 0;

    public TriggerBotA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (player.disableGrim) return;
        PacketTypeCommon type = event.getPacketType();

        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            if (ticksSinceAttack < 1000) ticksSinceAttack++;
            return;
        }

        if (type == PacketType.Play.Client.ANIMATION) {
            swingsSinceAttack++;
            return;
        }

        boolean attack = type == PacketType.Play.Client.ATTACK
                || (type == PacketType.Play.Client.INTERACT_ENTITY
                && new WrapperPlayClientInteractEntity(event).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK);
        if (!attack) return;

        int fullTicks = CombatMath.fullStrengthTicks(safeAttackSpeed());
        int missSwings = Math.max(0, swingsSinceAttack - 1);
        if (ticksSinceAttack < 1000 && cooldownLock.addHit(ticksSinceAttack, fullTicks, missSwings)) {
            long sharePct = Math.round(cooldownLock.lastShare() * 100.0);
            flag("mode=" + cooldownLock.lastMode() + "t share=" + sharePct + "% n=" + CombatMath.CooldownLock.WINDOW + " full=" + fullTicks + "t");
        }
        ticksSinceAttack = 0;
        swingsSinceAttack = 0;
    }

    private double safeAttackSpeed() {
        try {
            return player.compensatedEntities.self.getAttributeValue(Attributes.ATTACK_SPEED);
        } catch (Throwable ignored) {
            return 4.0;
        }
    }
}
