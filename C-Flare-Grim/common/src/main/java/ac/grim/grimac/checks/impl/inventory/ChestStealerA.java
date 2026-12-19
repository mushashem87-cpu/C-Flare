package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;

/**
 * ChestStealer detector (targets DoomsDay ChestStealer):
 * Flags & cancels when distinct container slots are clicked in rapid robotic bursts (<= 55ms apart).
 */
@CheckData(name = "ChestStealerA", stableKey = "cflare.inventory.cheststealer",
        description = "Looted multiple distinct inventory slots at inhuman speed", decay = 0.02)
public class ChestStealerA extends Check implements PacketReceiveListener {
    private static final long FAST_CLICK_MS = 55L;
    private static final int STREAK_TO_FLAG = 4;

    private long lastClickMs = 0L;
    private int lastSlot = -1;
    private int streak = 0;

    public ChestStealerA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW || player.disableGrim) return;
        WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
        int slot = click.getSlot();
        if (slot < 0) return;

        long now = System.currentTimeMillis();
        long dt = lastClickMs > 0L ? now - lastClickMs : 9999L;

        if (slot != lastSlot && dt <= FAST_CLICK_MS) {
            streak++;
            if (streak >= STREAK_TO_FLAG) {
                if (flag("dt=" + dt + "ms streak=" + streak) && shouldModifyPackets()) {
                    event.setCancelled(true);
                    player.onPacketCancel();
                }
                streak = 2;
            }
        } else if (dt > 200L) {
            streak = 0;
        }
        lastClickMs = now;
        lastSlot = slot;
    }
}
