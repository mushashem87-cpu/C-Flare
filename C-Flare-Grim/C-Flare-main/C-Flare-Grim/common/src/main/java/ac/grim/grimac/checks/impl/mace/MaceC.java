package ac.grim.grimac.checks.impl.mace;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketSendListener;
import ac.grim.grimac.checks.type.PositionListener;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PositionUpdate;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityVelocity;
import org.jetbrains.annotations.NotNull;

/**
 * Sanity check for smash attacks: Grim's own (prediction based) fall distance says 3+ blocks, but the player has only
 * been moving downwards for 2 ticks or less. With normal gravity a fall of 3 blocks takes about 9 ticks, so the two
 * numbers cannot both be right. Anything the server pushed the player with (velocity, explosion) in the last 2.5
 * seconds is ignored, as are teleports, elytra, water, vehicles and flying.
 * <p>
 * Experimental and a safety net: it is meant to catch plugin / packet tricks that fake the fall state, and needs two
 * hits before it flags.
 */
@CheckData(name = "MaceC", stableKey = "cflare.mace.impossible_fall",
        description = "Smash attack with a fall distance that does not match the movement", experimental = true, decay = 0.02)
public class MaceC extends Check implements PositionListener, PreViaPacketReceiveListener, PacketSendListener {
    private static final double MIN_FALL = 3.0;
    private static final int MAX_DOWN_TICKS = 2;
    private static final long PUSH_GRACE_MS = 2500L;

    private int downTicks = 0;
    private int sinceTeleport = 1000;
    private volatile long lastPushMs = 0L;
    private double buffer = 0.0;

    public MaceC(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPositionUpdate(PositionUpdate update) {
        if (sinceTeleport < 1000) sinceTeleport++;
        if (update.isTeleport()) {
            sinceTeleport = 0;
            downTicks = 0;
            return;
        }
        double dy = update.getTo().getY() - update.getFrom().getY();
        if (!update.isOnGround() && dy < -1.0E-4) {
            downTicks++;
        } else {
            downTicks = 0;
        }
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getPacketType() == PacketType.Play.Server.ENTITY_VELOCITY) {
            if (new WrapperPlayServerEntityVelocity(event).getEntityId() == player.entityID) {
                lastPushMs = System.currentTimeMillis();
            }
        } else if (event.getPacketType() == PacketType.Play.Server.EXPLOSION) {
            lastPushMs = System.currentTimeMillis();
        }
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        boolean attack = event.getPacketType() == PacketType.Play.Client.ATTACK
                || (event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY
                && new WrapperPlayClientInteractEntity(event).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK);
        if (!attack) return;

        if (player.inventory.getHeldItem().getType() != ItemTypes.MACE) return;
        if (player.disableGrim || player.inVehicle() || player.isGliding || player.isFlying || player.wasTouchingWater) return;
        if (sinceTeleport < 40 || System.currentTimeMillis() - lastPushMs < PUSH_GRACE_MS) return;

        if (player.fallDistance >= MIN_FALL && downTicks <= MAX_DOWN_TICKS) {
            buffer += 1.0;
            if (buffer >= 2.0) {
                flag("fall=" + Math.round(player.fallDistance * 10.0) / 10.0 + " downTicks=" + downTicks);
                buffer = 1.0;
            }
        } else {
            buffer = Math.max(0.0, buffer - 0.5);
        }
    }
}
