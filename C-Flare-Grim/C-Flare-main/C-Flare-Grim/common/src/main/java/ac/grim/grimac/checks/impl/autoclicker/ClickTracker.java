package ac.grim.grimac.checks.impl.autoclicker;

import ac.grim.grimac.checks.GrimProcessor;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.jetbrains.annotations.NotNull;

/**
 * Turns raw swing packets into "real clicks" for the auto clicker checks.
 * <p>
 * A swing is NOT counted when it belongs to something that repeats on its own in vanilla:
 * breaking a block (one swing every tick while the button is held), placing a block or using an item (every 4 ticks
 * while the right button is held) and non-attack entity interactions. Counting those would flag normal players.
 * <p>
 * Time is measured in client ticks (flying packets), not in milliseconds, so network jitter cannot bend the numbers.
 */
public class ClickTracker extends GrimProcessor implements PreViaPacketReceiveListener {
    private long tick = 0L;
    private boolean digging = false;
    private int swingsThisTick = 0;
    private boolean sawUseThisTick = false;
    private long lastClickTick = -1L;

    public ClickTracker(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        PacketTypeCommon type = event.getPacketType();

        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            endOfTick();
            return;
        }

        if (isAnimation(type)) {
            swingsThisTick++;
        } else if (type == PacketType.Play.Client.USE_ITEM || type == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT) {
            sawUseThisTick = true;
        } else if (type == PacketType.Play.Client.INTERACT_ENTITY) {
            if (new WrapperPlayClientInteractEntity(event).getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) {
                sawUseThisTick = true;
            }
        } else if (type == PacketType.Play.Client.PLAYER_DIGGING) {
            DiggingAction action = new WrapperPlayClientPlayerDigging(event).getAction();
            if (action == DiggingAction.START_DIGGING) {
                digging = true;
            } else if (action == DiggingAction.CANCELLED_DIGGING || action == DiggingAction.FINISHED_DIGGING) {
                digging = false;
            }
        }
    }

    private void endOfTick() {
        tick++;
        int swings = swingsThisTick;
        boolean skip = digging || sawUseThisTick
                || player.disableGrim
                || player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR;
        swingsThisTick = 0;
        sawUseThisTick = false;

        int counted = skip ? 0 : swings;
        player.checkManager.get(AutoClickerA.class).onTick(counted);

        if (counted > 0) {
            if (lastClickTick >= 0) {
                player.checkManager.get(AutoClickerB.class).onClickDelay((int) (tick - lastClickTick));
            }
            lastClickTick = tick;
        } else if (skip && swings > 0) {
            lastClickTick = -1L; // a swing we ignored breaks the chain: the next delay would be meaningless
        }
    }
}
