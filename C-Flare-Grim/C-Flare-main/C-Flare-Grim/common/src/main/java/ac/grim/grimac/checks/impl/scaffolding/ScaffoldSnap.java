package ac.grim.grimac.checks.impl.scaffolding;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.world.Location;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

import java.util.Locale;

/**
 * Detects automated Scaffold / Bridge modules that perform sharp rotation snaps on the exact tick of a
 * block placement and snap back within 1-2 ticks (common "silent scaffold" / "snap bridge" pattern).
 * <p>
 * Skips mobile / touch launcher brands and high-ping players (> 200 ms), and requires a buffer >= 3.0
 * so legitimate players flicking their camera to bridge never get flagged.
 */
@CheckData(name = "ScaffoldSnap", stableKey = "cflare.world.scaffold_snap",
        description = "Repeated sharp snap-and-return rotation on block placement (silent scaffold)", decay = 0.02)
public class ScaffoldSnap extends Check implements PacketReceiveListener {
    private static final float MIN_SNAP_DEG = 42.0f;
    private static final float RETURN_TOLERANCE_DEG = 10.0f;
    private static final int MAX_PING_MS = 200;

    private float prevYaw = 0.0f;
    private float prevPitch = 0.0f;
    private boolean haveRot = false;

    private boolean waitingReturn = false;
    private float originYaw = 0.0f;
    private float originPitch = 0.0f;
    private long placedTick = -100L;
    private long tick = 0L;
    private double buffer = 0.0;

    public ScaffoldSnap(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (player.disableGrim || isMobileOrLauncherBrand()) return;
        PacketTypeCommon type = event.getPacketType();

        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            tick++;
            WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
            if (!flying.hasRotationChanged()) return;

            Location loc = flying.getLocation();
            float yaw = loc.getYaw();
            float pitch = loc.getPitch();

            if (waitingReturn && haveRot) {
                long dt = tick - placedTick;
                if (dt >= 1 && dt <= 2) {
                    float retYaw = Math.abs(wrapDegrees(yaw - originYaw));
                    float retPitch = Math.abs(pitch - originPitch);
                    if (retYaw <= RETURN_TOLERANCE_DEG && retPitch <= RETURN_TOLERANCE_DEG) {
                        buffer += 1.0;
                        if (buffer >= 3.0) {
                            flag("snap-back dt=" + dt + "t ping=" + safePing() + "ms");
                            buffer = 1.0;
                        }
                        waitingReturn = false;
                    }
                } else if (dt > 2) {
                    waitingReturn = false;
                    buffer = Math.max(0.0, buffer - 0.1);
                }
            }

            if (haveRot) {
                float dy = Math.abs(wrapDegrees(yaw - prevYaw));
                float dp = Math.abs(pitch - prevPitch);
                if (dy >= MIN_SNAP_DEG || dp >= MIN_SNAP_DEG) {
                    // Remember origin before this sharp snap in case a placement follows immediately
                    originYaw = prevYaw;
                    originPitch = prevPitch;
                    placedTick = -50L; // armed only if PLAYER_BLOCK_PLACEMENT arrives on this tick
                }
            }

            prevYaw = yaw;
            prevPitch = pitch;
            haveRot = true;
            return;
        }

        if (type == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT && haveRot) {
            if (safePing() > MAX_PING_MS) return;
            float dy = Math.abs(wrapDegrees(prevYaw - originYaw));
            float dp = Math.abs(prevPitch - originPitch);
            if (dy >= MIN_SNAP_DEG || dp >= MIN_SNAP_DEG) {
                waitingReturn = true;
                placedTick = tick;
            }
        }
    }

    private boolean isMobileOrLauncherBrand() {
        try {
            String brand = player.getBrand();
            if (brand == null) return false;
            String b = brand.toLowerCase(Locale.ROOT);
            return b.contains("geyser") || b.contains("bedrock") || b.contains("pojav")
                    || b.contains("zalith") || b.contains("foldcraft") || b.contains("amethyst")
                    || b.contains("fcl") || b.contains("mcinabox");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private int safePing() {
        try {
            return Math.max(0, player.getTransactionPing());
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static float wrapDegrees(float deg) {
        float w = deg % 360.0f;
        if (w >= 180.0f) w -= 360.0f;
        if (w < -180.0f) w += 360.0f;
        return w;
    }
}
