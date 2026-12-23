package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoRemove;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Every PacketEvents call the honeypot bot needs lives here, in one small file.
 * All packets go through sendPacketSilently so Grim's own entity tracking (reach / hitbox checks) never sees the bot.
 * <p>
 * v3: sends EntityMetadata with the INVISIBLE (0x20), Silent (index 4), and NoGravity (index 5) flags so the bot is
 * completely hidden even in F5 third-person view or when turning around, uses a realistic random ping instead of 0,
 * stays unlisted from the tab list, and sends onGround=false on teleports to avoid shadow/dust hints.
 */
final class HoneypotPackets {
    private static final byte FLAG_INVISIBLE = 0x20;

    private HoneypotPackets() {
    }

    /** Spawning a player entity with SPAWN_ENTITY needs a 1.20.2+ server. Older servers simply do not get a bot. */
    static boolean serverSupportsBot() {
        return PacketEvents.getAPI().getServerManager().getVersion().isNewerThanOrEquals(ServerVersion.V_1_20_2);
    }

    static void spawn(GrimPlayer player, int entityId, UUID uuid, String name,
                      double x, double y, double z, float yaw, boolean invisible) {
        // 1) the client refuses to add a player entity it has no profile for.
        // listed = false keeps it off the tab list; realistic ping avoids naive ping-0 AntiBot checks.
        int realisticPing = 25 + ThreadLocalRandom.current().nextInt(91);
        UserProfile profile = new UserProfile(uuid, name);
        WrapperPlayServerPlayerInfoUpdate.PlayerInfo info = new WrapperPlayServerPlayerInfoUpdate.PlayerInfo(
                profile, false, realisticPing, GameMode.SURVIVAL, null, null);
        send(player, new WrapperPlayServerPlayerInfoUpdate(WrapperPlayServerPlayerInfoUpdate.Action.ADD_PLAYER, info));

        // 2) the entity itself (no armor, no items)
        send(player, new WrapperPlayServerSpawnEntity(entityId, Optional.of(uuid), EntityTypes.PLAYER,
                new Vector3d(x, y, z), 0.0f, yaw, yaw, 0, Optional.empty()));

        // 3) entity metadata: completely invisible + silent + no gravity
        applyMetadata(player, entityId, invisible);
    }

    static void applyMetadata(GrimPlayer player, int entityId, boolean invisible) {
        byte flags = invisible ? FLAG_INVISIBLE : 0x00;
        List<EntityData<?>> metadata = List.of(
                new EntityData<>(0, EntityDataTypes.BYTE, flags),
                new EntityData<>(4, EntityDataTypes.BOOLEAN, true),
                new EntityData<>(5, EntityDataTypes.BOOLEAN, true)
        );
        send(player, new WrapperPlayServerEntityMetadata(entityId, metadata));
    }

    static void move(GrimPlayer player, int entityId, double x, double y, double z, float yaw) {
        // onGround = false avoids any ground shadow or dust particles on clients
        send(player, new WrapperPlayServerEntityTeleport(entityId, new Vector3d(x, y, z), yaw, 0.0f, false));
    }

    static void remove(GrimPlayer player, int entityId, UUID uuid) {
        send(player, new WrapperPlayServerDestroyEntities(entityId));
        send(player, new WrapperPlayServerPlayerInfoRemove(uuid));
    }

    private static void send(GrimPlayer player, PacketWrapper<?> wrapper) {
        PacketEvents.getAPI().getProtocolManager().sendPacketSilently(player.user.getChannel(), wrapper);
    }
}
