package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoRemove;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;

import java.util.Optional;
import java.util.UUID;

/**
 * Every PacketEvents call the honeypot bot needs lives here, in one small file.
 * All packets go through sendPacketSilently so Grim's own entity tracking (reach / hitbox checks) never sees the bot.
 */
final class HoneypotPackets {
    private HoneypotPackets() {
    }

    /** Spawning a player entity with SPAWN_ENTITY needs a 1.20.2+ server. Older servers simply do not get a bot. */
    static boolean serverSupportsBot() {
        return PacketEvents.getAPI().getServerManager().getVersion().isNewerThanOrEquals(ServerVersion.V_1_20_2);
    }

    static void spawn(GrimPlayer player, int entityId, UUID uuid, String name, double x, double y, double z, float yaw) {
        // 1) the client refuses to add a player entity it has no profile for
        UserProfile profile = new UserProfile(uuid, name);
        WrapperPlayServerPlayerInfoUpdate.PlayerInfo info = new WrapperPlayServerPlayerInfoUpdate.PlayerInfo(
                profile, false, 0, GameMode.SURVIVAL, null, null);
        send(player, new WrapperPlayServerPlayerInfoUpdate(WrapperPlayServerPlayerInfoUpdate.Action.ADD_PLAYER, info));

        // 2) the entity itself (not listed in the tab list, no armor, no items)
        send(player, new WrapperPlayServerSpawnEntity(entityId, Optional.of(uuid), EntityTypes.PLAYER,
                new Vector3d(x, y, z), 0.0f, yaw, yaw, 0, Optional.empty()));
    }

    static void move(GrimPlayer player, int entityId, double x, double y, double z, float yaw) {
        send(player, new WrapperPlayServerEntityTeleport(entityId, new Vector3d(x, y, z), yaw, 0.0f, true));
    }

    static void remove(GrimPlayer player, int entityId, UUID uuid) {
        send(player, new WrapperPlayServerDestroyEntities(entityId));
        send(player, new WrapperPlayServerPlayerInfoRemove(uuid));
    }

    private static void send(GrimPlayer player, PacketWrapper<?> wrapper) {
        PacketEvents.getAPI().getProtocolManager().sendPacketSilently(player.user.getChannel(), wrapper);
    }
}
