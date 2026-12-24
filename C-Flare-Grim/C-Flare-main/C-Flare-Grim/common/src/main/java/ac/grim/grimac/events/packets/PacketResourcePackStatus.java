package ac.grim.grimac.events.packets;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.manager.resourcepack.EmbeddedPackServer;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientResourcePackStatus;

/**
 * Logs client-reported resource-pack outcomes (accepted, downloaded, failed, declined)
 * so server owners can immediately see why a pack did or did not apply.
 */
public final class PacketResourcePackStatus extends PacketListenerAbstract {

    public PacketResourcePackStatus() {
        super(PacketListenerPriority.MONITOR);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.RESOURCE_PACK_STATUS) return;
        GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
        if (player == null) return;
        try {
            WrapperPlayClientResourcePackStatus wrapper = new WrapperPlayClientResourcePackStatus(event);
            WrapperPlayClientResourcePackStatus.Result result = wrapper.getResult();
            java.util.UUID packId = wrapper.getPackId();
            if (result == null || packId == null) return;
            EmbeddedPackServer.recordClientStatus(player, packId, result.name());
        } catch (RuntimeException exception) {
            ac.grim.grimac.utils.anticheat.LogUtil.warn("C-Flare Pack: could not decode client resource-pack status: "
                    + exception.getClass().getSimpleName() + ": " + exception.getMessage());
        }
    }
}
