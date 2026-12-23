package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.GrimProcessor;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import org.jetbrains.annotations.NotNull;

/**
 * Remembers when the player last attacked an entity. The C-Flare aim checks only judge rotations that happen
 * around a real attack, because aim assist is only visible while the player is fighting
 * (a normal player turning the camera without fighting can never be flagged by them).
 */
public class AimCombat extends GrimProcessor implements PreViaPacketReceiveListener {
    private volatile long lastAttackMillis = 0L;

    public AimCombat(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.ATTACK) {
            lastAttackMillis = System.currentTimeMillis();
        } else if (event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY
                && new WrapperPlayClientInteractEntity(event).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK) {
            lastAttackMillis = System.currentTimeMillis();
        }
    }

    /** @return true if the player attacked something in the last {@code millis} milliseconds. */
    public boolean attackedWithin(long millis) {
        return System.currentTimeMillis() - lastAttackMillis <= millis;
    }

    /** Yaw difference wrapped to (-180, 180] so 359 -> 1 is +2, not -358. */
    public static float wrapDegrees(float degrees) {
        float wrapped = degrees % 360.0f;
        if (wrapped >= 180.0f) wrapped -= 360.0f;
        if (wrapped < -180.0f) wrapped += 360.0f;
        return wrapped;
    }
}
