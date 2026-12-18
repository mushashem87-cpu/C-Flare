package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.world.Location;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Honeypot bot (the classic "entity trap" used against killaura / multi-aura).
 *
 * While a player is fighting another player, a fake player entity is sent to him only. It always stays behind his
 * view direction (re-placed every tick, ~3 blocks away, with a small sideways sway), so a human can neither aim at it
 * nor see it. The server does not know this entity, so the packets are sent silently and Grim's own entity tracking
 * never sees it.
 *
 * Flag: an attack / interact packet that targets the bot while the look direction (over the last few ticks, to be
 * lag tolerant) was far away from it. A vanilla client only sends such a packet for the entity under the crosshair,
 * so this cannot happen without a cheat that picks targets by itself (killaura, multi-aura, packet aura).
 *
 * Limits (frankly): it does NOT catch aim assist that only nudges the camera towards the real target, and cheats that
 * ignore entities missing from the tab list will not target the bot. Needs a 1.20.2+ server.
 */
@CheckData(name = "Honeypot", stableKey = "cflare.combat.honeypot",
        description = "Attacked a hidden bot that no normal client can aim at")
public class HoneypotBot extends Check implements PreViaPacketReceiveListener {
    private static final int HIST = 8;
    private static final int WARMUP_TICKS = 100;
    private static final double BASE_EYE = 1.62;

    // config
    private boolean enabled = true;
    private double distance = 3.0;
    private long combatMs = 6000L;
    private double minAngle = 50.0;

    // state
    private final double[][] eyeHist = new double[HIST][3];
    private final float[][] rotHist = new float[HIST][2];
    private final double[][] botHist = new double[HIST][3];
    private int eyeCount = 0;
    private int botCount = 0;
    private double clientX, clientY, clientZ;
    private float clientYaw, clientPitch;
    private boolean haveClientState = false;
    private long ticks = 0L;

    private boolean botActive = false;
    private int botId;
    private UUID botUuid;
    private long lastPlayerHit = 0L;

    public HoneypotBot(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(@NotNull ConfigManager config) {
        super.onReload(config);
        enabled = config.getBooleanElse("honeypot.enabled", true);
        distance = clamp(config.getDoubleElse("honeypot.distance", 3.0), 2.0, 4.5);
        combatMs = Math.max(2000L, (long) (config.getDoubleElse("honeypot.combat-seconds", 6.0) * 1000.0));
        minAngle = clamp(config.getDoubleElse("honeypot.min-angle", 50.0), 35.0, 120.0);
    }

    @Override
    public boolean isApplicable() {
        return HoneypotPackets.serverSupportsBot();
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        PacketTypeCommon type = event.getPacketType();

        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            onFlying(new WrapperPlayClientPlayerFlying(event));
            return;
        }

        int target;
        if (type == PacketType.Play.Client.ATTACK) {
            target = new WrapperPlayClientAttack(event).getEntityId();
        } else if (type == PacketType.Play.Client.INTERACT_ENTITY) {
            target = new WrapperPlayClientInteractEntity(event).getEntityId();
        } else {
            return;
        }

        if (botActive && target == botId) {
            onBotTouched(event);
            return;
        }

        // a real player was hit: this is the combat that arms the trap
        PacketEntity entity = player.compensatedEntities.entityMap.get(target);
        if (entity != null && entity.getType() == EntityTypes.PLAYER && target != player.entityID) {
            lastPlayerHit = System.currentTimeMillis();
        }
    }

    // --------------------------------------------------------------- per tick

    private void onFlying(WrapperPlayClientPlayerFlying flying) {
        ticks++;
        Location location = flying.getLocation();
        if (flying.hasPositionChanged()) {
            clientX = location.getX();
            clientY = location.getY();
            clientZ = location.getZ();
            haveClientState = true;
        }
        if (flying.hasRotationChanged()) {
            clientYaw = location.getYaw();
            clientPitch = location.getPitch();
        }
        if (!haveClientState) return;

        pushEye();

        boolean wantBot = wantsBot();
        if (wantBot && !botActive) {
            spawnBot();
        } else if (!wantBot && botActive) {
            removeBot();
        }
        if (botActive) {
            moveBot();
        }
    }

    private boolean wantsBot() {
        if (!enabled || !isEnabled() || ticks < WARMUP_TICKS) return false;
        if (player.disableGrim || player.inVehicle() || player.isFlying || player.isGliding) return false;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return false;
        if (player.getSetbackTeleportUtil().shouldBlockMovement()) return false;
        return System.currentTimeMillis() - lastPlayerHit <= combatMs;
    }

    private void spawnBot() {
        int id;
        do {
            id = 1_900_000_000 + ThreadLocalRandom.current().nextInt(100_000_000);
        } while (player.compensatedEntities.entityMap.containsKey(id));
        botId = id;
        botUuid = UUID.randomUUID();
        botCount = 0;
        double[] pos = botPosition();
        try {
            HoneypotPackets.spawn(player, botId, botUuid, randomName(), pos[0], pos[1], pos[2], botYaw());
            botActive = true;
            pushBot(pos);
        } catch (Throwable t) {
            // a PacketEvents mismatch must never break the player's connection: switch the bot off for good
            enabled = false;
            botActive = false;
        }
    }

    private void moveBot() {
        double[] pos = botPosition();
        try {
            HoneypotPackets.move(player, botId, pos[0], pos[1], pos[2], botYaw());
            pushBot(pos);
        } catch (Throwable t) {
            enabled = false;
            botActive = false;
        }
    }

    private void removeBot() {
        botActive = false;
        try {
            HoneypotPackets.remove(player, botId, botUuid);
        } catch (Throwable ignored) {
            // connection already closing
        }
    }

    /** ~3 blocks behind the view direction, with a slow sway so it does not look like a fixed point. */
    private double[] botPosition() {
        float sway = (float) (25.0 * Math.sin(ticks * 0.15));
        float yaw = clientYaw + 180.0f + sway;
        return new double[]{
                clientX + HoneypotMath.forwardX(yaw) * distance,
                clientY,
                clientZ + HoneypotMath.forwardZ(yaw) * distance
        };
    }

    private float botYaw() {
        return clientYaw; // looks the same way as the player: it faces away, like a bystander
    }

    // ---------------------------------------------------------------- flagging

    private void onBotTouched(PacketReceiveEvent event) {
        // the server does not know this entity: never let the packet through
        event.setCancelled(true);
        player.onPacketCancel();

        if (eyeCount == 0 || botCount == 0) return;
        int n = Math.min(Math.min(eyeCount, botCount), 5); // last 5 ticks: lag tolerant

        double[][] eyes = new double[n][];
        float[][] rots = new float[n][];
        double[][] bots = new double[n][];
        for (int age = 0; age < n; age++) {
            eyes[age] = eyeHist[indexOf(eyeCount, age)];
            rots[age] = rotHist[indexOf(eyeCount, age)];
            bots[age] = botHist[indexOf(botCount, age)];
        }

        double angle = HoneypotMath.minAngle(eyes, rots, bots);
        if (angle >= minAngle) {
            flag("angle=" + Math.round(angle) + "deg, bot=" + Math.round(distance * 10.0) / 10.0 + "b");
        }
    }

    // ---------------------------------------------------------------- history

    private void pushEye() {
        int slot = eyeCount % HIST;
        eyeHist[slot][0] = clientX;
        eyeHist[slot][1] = clientY + BASE_EYE;
        eyeHist[slot][2] = clientZ;
        rotHist[slot][0] = clientYaw;
        rotHist[slot][1] = clientPitch;
        eyeCount++;
    }

    private void pushBot(double[] pos) {
        int slot = botCount % HIST;
        botHist[slot][0] = pos[0];
        botHist[slot][1] = pos[1] + 0.9; // centre of the 1.8 tall hitbox
        botHist[slot][2] = pos[2];
        botCount++;
    }

    /** Index of the entry written {@code age} pushes ago (0 = newest). */
    private static int indexOf(int count, int age) {
        return Math.floorMod(count - 1 - age, HIST);
    }

    private static String randomName() {
        String alphabet = "abcdefghijklmnopqrstuvwxyz0123456789";
        StringBuilder sb = new StringBuilder();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 9; i++) sb.append(alphabet.charAt(random.nextInt(alphabet.length())));
        return sb.toString();
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
