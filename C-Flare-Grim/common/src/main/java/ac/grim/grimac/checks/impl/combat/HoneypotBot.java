package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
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
 * Honeypot bots v3 (completely invisible entity trap against killaura / multi-aura).
 *
 * While a player is fighting, up to THREE completely invisible fake player entities are sent to him only
 * (EntityData 0x20 Invisible + Silent + NoGravity, unlisted from tab list, no armor/items, realistic random ping).
 * They stay BEHIND his view direction with slow sway so a legit player can neither see nor aim at them, even in F5.
 *
 * Flag: an attack / interact packet targeting a bot while the look direction (over the last 5 ticks, lag tolerant)
 * was far away from it. A vanilla client only attacks what is under the crosshair.
 */
@CheckData(name = "Honeypot", stableKey = "cflare.combat.honeypot",
        description = "Attacked an invisible hidden bot that no normal client can see or aim at")
public class HoneypotBot extends Check implements PreViaPacketReceiveListener {
    private static final int HIST = 20;
    private static final int WARMUP_TICKS = 20;
    private static final double BASE_EYE = 1.62;
    private static final int MAX_BOTS = 3;
    private static final long MULTI_WINDOW_MS = 1000L;

    // Randomised per-spawn layout behind the player's FOV (wired with HoneypotLayout in update 30).
    private HoneypotLayout layout;

    // No initialisers on config-loaded fields: onReload runs inside Check.<init> before subclass initialisers.
    private boolean configLoaded;
    private boolean honeypotEnabled;
    private boolean invisible;
    private double distance;
    private long combatMs;
    private double minAngle;
    private int botTotal;

    // state
    private final double[][] eyeHist = new double[HIST][3];
    private final float[][] rotHist = new float[HIST][2];
    private final double[][][] botHist = new double[MAX_BOTS][HIST][3];
    private final int[] botHistCount = new int[MAX_BOTS];
    private int eyeCount = 0;
    private double clientX, clientY, clientZ;
    private float clientYaw, clientPitch;
    private boolean haveClientState = false;
    private long ticks = 0L;

    private boolean botActive = false;
    private final int[] botId = new int[MAX_BOTS];
    private final UUID[] botUuid = new UUID[MAX_BOTS];
    private long lastPlayerHit = 0L;

    private int lastTouchedBot = -1;
    private long lastTouchedMs = 0L;

    public HoneypotBot(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(@NotNull ConfigManager config) {
        super.onReload(config);
        honeypotEnabled = config.getBooleanElse("honeypot.enabled", true);
        invisible = config.getBooleanElse("honeypot.invisible", true);
        distance = clamp(config.getDoubleElse("honeypot.distance", 3.2), 2.5, 4.5);
        combatMs = Math.max(2000L, (long) (config.getDoubleElse("honeypot.combat-seconds", 6.0) * 1000.0));
        minAngle = clamp(config.getDoubleElse("honeypot.min-angle", 50.0), 35.0, 120.0);
        botTotal = (int) clamp(config.getDoubleElse("honeypot.bots", 3.0), 1.0, MAX_BOTS);
        configLoaded = true;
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

        if (botActive) {
            int index = botIndexOf(target);
            if (index >= 0) {
                onBotTouched(event, index);
                return;
            }
        }

        // a real entity was hit: this is the combat that arms the trap
        PacketEntity entity = player.compensatedEntities.entityMap.get(target);
        if (entity != null && target != player.entityID) {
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
            spawnBots();
        } else if (!wantBot && botActive) {
            removeBots();
        }
        if (botActive) {
            moveBots();
        }
    }

    private boolean wantsBot() {
        boolean active = configLoaded ? honeypotEnabled : true;
        long activeCombatMs = combatMs > 0L ? combatMs : 6000L;
        if (!active || !isEnabled() || ticks < WARMUP_TICKS) return false;
        if (player.disableGrim || player.inVehicle() || player.isFlying || player.isGliding) return false;
        if (player.gamemode == GameMode.SPECTATOR) return false;
        if (player.getSetbackTeleportUtil().shouldBlockMovement()) return false;
        return System.currentTimeMillis() - lastPlayerHit <= activeCombatMs;
    }

    private int activeBotCount() {
        return botTotal > 0 ? botTotal : MAX_BOTS;
    }

    private int botIndexOf(int entityId) {
        int count = activeBotCount();
        for (int i = 0; i < count; i++) {
            if (botId[i] == entityId) return i;
        }
        return -1;
    }

    private boolean idInUse(int id, int below) {
        if (player.compensatedEntities.entityMap.containsKey(id)) return true;
        for (int i = 0; i < below; i++) {
            if (botId[i] == id) return true;
        }
        return false;
    }

    private void spawnBots() {
        int count = activeBotCount();
        boolean hide = configLoaded ? invisible : true;
        layout = HoneypotLayout.random(count, ThreadLocalRandom.current());
        if (!layout.valid()) {
            layout = HoneypotLayout.fixed(count, ThreadLocalRandom.current());
        }
        int spawned = 0;
        try {
            for (int i = 0; i < count; i++) {
                int id;
                do {
                    id = 1_900_000_000 + ThreadLocalRandom.current().nextInt(100_000_000);
                } while (idInUse(id, i));
                botId[i] = id;
                botUuid[i] = UUID.randomUUID();
                botHistCount[i] = 0;
                double[] pos = botPosition(i);
                HoneypotPackets.spawn(player, botId[i], botUuid[i], randomName(), pos[0], pos[1], pos[2], botYaw(), hide);
                spawned++;
                pushBot(i, pos);
            }
            botActive = true;
        } catch (Throwable t) {
            // a PacketEvents mismatch must never break the player's connection: switch the bots off for this session
            honeypotEnabled = false;
            configLoaded = true;
            botActive = false;
            for (int i = 0; i < spawned; i++) {
                try {
                    HoneypotPackets.remove(player, botId[i], botUuid[i]);
                } catch (Throwable ignored) {
                    // connection already closing
                }
            }
        }
    }

    private void moveBots() {
        int count = activeBotCount();
        try {
            for (int i = 0; i < count; i++) {
                double[] pos = botPosition(i);
                HoneypotPackets.move(player, botId[i], pos[0], pos[1], pos[2], botYaw());
                pushBot(i, pos);
            }
        } catch (Throwable t) {
            honeypotEnabled = false;
            configLoaded = true;
            removeBots();
        }
    }

    private void removeBots() {
        int count = activeBotCount();
        botActive = false;
        for (int i = 0; i < count; i++) {
            try {
                if (botId[i] != 0 && botUuid[i] != null) {
                    HoneypotPackets.remove(player, botId[i], botUuid[i]);
                }
            } catch (Throwable ignored) {
                // connection already closing
            }
            botId[i] = 0;
        }
    }

    /** Behind the view direction using randomised HoneypotLayout offsets and sway. */
    private double[] botPosition(int index) {
        double baseDist = distance > 0.0 ? distance : 3.2;
        HoneypotLayout activeLayout = layout;
        double yawOffset = activeLayout != null ? activeLayout.yawAt(index, ticks) : 180.0;
        double distFactor = activeLayout != null ? activeLayout.distFactor[index] : 1.0;
        float yaw = (float) (clientYaw + yawOffset);
        double dist = baseDist * distFactor;
        return new double[]{
                clientX + HoneypotMath.forwardX(yaw) * dist,
                clientY + 0.5 + (activeLayout != null ? activeLayout.height[index] : 0.0),
                clientZ + HoneypotMath.forwardZ(yaw) * dist
        };
    }

    private float botYaw() {
        return clientYaw;
    }

    // ---------------------------------------------------------------- flagging

    private void onBotTouched(PacketReceiveEvent event, int index) {
        // the server does not know this entity: never let the packet through
        event.setCancelled(true);
        player.onPacketCancel();

        int botCount = botHistCount[index];
        if (eyeCount == 0 || botCount == 0) return;
        int lookback = HoneypotLayout.historyTicks(safePing(), HIST);
        int n = Math.min(Math.min(eyeCount, botCount), lookback);

        double[][] eyes = new double[n][];
        float[][] rots = new float[n][];
        double[][] bots = new double[n][];
        for (int age = 0; age < n; age++) {
            eyes[age] = eyeHist[indexOf(eyeCount, age)];
            rots[age] = rotHist[indexOf(eyeCount, age)];
            bots[age] = botHist[index][indexOf(botCount, age)];
        }

        double baseDist = distance > 0.0 ? distance : 3.2;
        double angleLimit = minAngle > 0.0 ? minAngle : 50.0;
        double angle = HoneypotMath.minAngle(eyes, rots, bots);
        if (angle >= angleLimit) {
            long now = System.currentTimeMillis();
            boolean multi = lastTouchedBot >= 0 && lastTouchedBot != index && now - lastTouchedMs <= MULTI_WINDOW_MS;
            lastTouchedBot = index;
            lastTouchedMs = now;
            flag("angle=" + Math.round(angle) + "deg, bot#" + index + "="
                    + Math.round(baseDist * (layout != null ? layout.distFactor[index] : 1.0) * 10.0) / 10.0 + "b"
                    + (invisible || !configLoaded ? ", invis" : "")
                    + (multi ? ", multi-bot" : ""));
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

    private void pushBot(int index, double[] pos) {
        int slot = botHistCount[index] % HIST;
        botHist[index][slot][0] = pos[0];
        botHist[index][slot][1] = pos[1] + 0.9; // centre of the 1.8 tall hitbox
        botHist[index][slot][2] = pos[2];
        botHistCount[index]++;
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

    private int safePing() {
        try {
            return Math.max(0, player.getTransactionPing());
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
