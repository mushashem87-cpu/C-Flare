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

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Active mitigation: while a player is "muted" (ThreatShield mutes him for a few seconds after a combat-cheat flag),
 * his attack packets are dropped, so a flagged killaura / aim assist user cannot actually deal damage until the
 * flag decays. This check never flags by itself.
 */
@CheckData(name = "CombatMute", stableKey = "cflare.combat.mute",
        description = "Attacks are dropped for a short time after a combat cheat was detected", decay = 0.0)
public class CombatMute extends Check implements PreViaPacketReceiveListener {
    private static final ConcurrentHashMap<UUID, Long> MUTED_UNTIL = new ConcurrentHashMap<>();
    private static final int PURGE_SIZE = 4096;

    public CombatMute(GrimPlayer player) {
        super(player);
    }

    /** Called by ThreatShield. Never shortens an existing mute. */
    public static void mute(UUID uuid, long millis) {
        if (uuid == null || millis <= 0L) return;
        long now = System.currentTimeMillis();
        MUTED_UNTIL.merge(uuid, now + millis, Math::max);
        if (MUTED_UNTIL.size() > PURGE_SIZE) {
            MUTED_UNTIL.values().removeIf(until -> until <= now);
        }
    }

    public static boolean isMuted(UUID uuid) {
        if (uuid == null) return false;
        Long until = MUTED_UNTIL.get(uuid);
        if (until == null) return false;
        if (until <= System.currentTimeMillis()) {
            MUTED_UNTIL.remove(uuid, until);
            return false;
        }
        return true;
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (player.disableGrim) return;
        PacketTypeCommon type = event.getPacketType();

        boolean attack = type == PacketType.Play.Client.ATTACK
                || (type == PacketType.Play.Client.INTERACT_ENTITY
                && new WrapperPlayClientInteractEntity(event).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK);
        if (!attack) return;

        if (isMuted(player.getUniqueId()) && shouldModifyPackets()) {
            event.setCancelled(true);
            player.onPacketCancel();
        }
    }
}
