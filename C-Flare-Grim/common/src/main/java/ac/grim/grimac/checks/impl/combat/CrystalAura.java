package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketSendListener;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Automated End Crystal PvP check (AutoCrystal / ID-prediction / multi-crystal aura), v2 (update 20).
 * <p>
 * v1 used absolute thresholds (attack within 25 ms / 75 ms of the spawn packet). That is unsafe: a legit player who
 * holds the attack button while placing crystals already has a click queued, so the hit arrives
 * {@code RTT + 0..one click interval} after the spawn - easily 10-80 ms on a 5-20 ms connection.
 * v2 only flags things a human physically cannot do:
 * <ol>
 *   <li><b>impossible</b>: the attack reached the server sooner than the spawn packet could have reached the client
 *       and come back ({@code dt < 0.6 * refPing - 15}), judged against the LOWEST recent ping so ping spikes can never
 *       cause it. Only used when the reference ping is at least 40 ms (below that the margin is meaningless).
 *       This is the only rule that cancels the attack.</li>
 *   <li><b>robotic</b>: the client-side response time {@code dt - ping} of 8 consecutive fast breaks is almost constant
 *       (mean &lt; 60 ms, std-dev &lt; 4.5 ms, range &lt; 16 ms). A bot answers the spawn packet with a fixed delay; human click
 *       spam is spread over the whole click interval. Needs two separate full windows before it flags.</li>
 *   <li><b>multi-crystal</b>: 3 distinct crystals attacked inside 60 ms (needs 2 events; skipped on ping &gt; 150 ms because
 *       TCP can bunch delayed packets).</li>
 * </ol>
 * Rule #6: no onReload and no config-loaded fields in this class.
 */
@CheckData(name = "CrystalAura", stableKey = "cflare.combat.crystalaura",
        description = "Impossible or automated End Crystal attack timing (ID-predict / AutoCrystal)", decay = 0.02)
public class CrystalAura extends Check implements PacketSendListener, PreViaPacketReceiveListener {
    private static final long TRACK_TTL_MS = 5000L;
    private static final int MAX_TRACKED = 64;

    // impossible-vs-ping rule
    private static final int IMPOSSIBLE_MIN_REF_PING_MS = 40;
    private static final double IMPOSSIBLE_PING_FACTOR = 0.6;
    private static final long IMPOSSIBLE_MARGIN_MS = 15L;
    private static final long PING_BUCKET_MS = 3000L;

    // robotic-response statistics
    private static final int WINDOW = 8;
    private static final long SAMPLE_MIN_RESPONSE_MS = -40L;
    private static final long SAMPLE_MAX_RESPONSE_MS = 120L;
    private static final double ROBOT_MAX_MEAN_MS = 60.0;
    private static final double ROBOT_MAX_STD_MS = 4.5;
    private static final double ROBOT_MAX_RANGE_MS = 16.0;
    private static final int ROBOT_MAX_PING_MS = 200;

    // multi-crystal
    private static final int MULTI_COUNT = 3;
    private static final long MULTI_WINDOW_MS = 60L;
    private static final int MULTI_MAX_PING_MS = 150;
    private static final long MULTI_EVENT_TTL_MS = 10_000L;

    private final ConcurrentHashMap<Integer, Long> crystalSpawns = new ConcurrentHashMap<>();

    // all of the state below is only touched from the packet-receive thread
    private final double[] responses = new double[WINDOW];
    private int responseCount = 0;
    private int responseIdx = 0;
    private double robotBuffer = 0.0;
    private double impossibleBuffer = 0.0;
    private final long[] recentAttackTimes = new long[MULTI_COUNT];
    private int recentAttackIdx = 0;
    private int multiEvents = 0;
    private long lastMultiEventMs = 0L;
    private int curMinPing = Integer.MAX_VALUE;
    private int prevMinPing = Integer.MAX_VALUE;
    private long pingBucketStart = 0L;

    public CrystalAura(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (player.disableGrim || event.getPacketType() != PacketType.Play.Server.SPAWN_ENTITY) return;

        WrapperPlayServerSpawnEntity spawn = new WrapperPlayServerSpawnEntity(event);
        if (spawn.getEntityType() != EntityTypes.END_CRYSTAL) return;

        long now = System.currentTimeMillis();
        crystalSpawns.put(spawn.getEntityId(), now);

        if (crystalSpawns.size() > MAX_TRACKED) {
            for (Map.Entry<Integer, Long> e : crystalSpawns.entrySet()) {
                if (now - e.getValue() > TRACK_TTL_MS) {
                    crystalSpawns.remove(e.getKey(), e.getValue());
                }
            }
        }
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (player.disableGrim) return;
        PacketTypeCommon type = event.getPacketType();

        int targetId;
        if (type == PacketType.Play.Client.ATTACK) {
            targetId = new WrapperPlayClientAttack(event).getEntityId();
        } else if (type == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
            if (interact.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) return;
            targetId = interact.getEntityId();
        } else {
            return;
        }

        // remove() => each crystal is counted once, so "distinct crystals" holds by construction
        Long spawnedAt = crystalSpawns.remove(targetId);
        if (spawnedAt == null) return;

        long now = System.currentTimeMillis();
        long dt = now - spawnedAt;
        if (dt < 0L || dt > TRACK_TTL_MS) return;

        int ping = safePing();
        samplePing(now, ping);
        int refPing = referencePing(ping);

        if (checkImpossible(event, dt, ping, refPing)) return;
        checkMultiCrystal(now, ping);
        checkRobotic(dt, ping);
    }

    /** Attack arrived before the spawn could physically have made the round trip. Returns true when it flagged. */
    private boolean checkImpossible(PacketReceiveEvent event, long dt, int ping, int refPing) {
        if (refPing < IMPOSSIBLE_MIN_REF_PING_MS) {
            impossibleBuffer = Math.max(0.0, impossibleBuffer - 0.05);
            return false;
        }
        long limit = (long) (refPing * IMPOSSIBLE_PING_FACTOR) - IMPOSSIBLE_MARGIN_MS;
        if (dt >= limit) {
            impossibleBuffer = Math.max(0.0, impossibleBuffer - 0.10);
            return false;
        }
        impossibleBuffer += 1.0;
        if (impossibleBuffer >= 2.0) {
            if (flag("id-predict dt=" + dt + "ms ping=" + ping + "ms ref=" + refPing + "ms") && shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
            }
            impossibleBuffer = 0.75;
        }
        return true;
    }

    /** 3+ distinct crystals attacked inside 60 ms - one aim cannot cover that. */
    private void checkMultiCrystal(long now, int ping) {
        recentAttackTimes[recentAttackIdx] = now;
        recentAttackIdx = (recentAttackIdx + 1) % MULTI_COUNT;

        if (multiEvents > 0 && now - lastMultiEventMs > MULTI_EVENT_TTL_MS) multiEvents = 0;
        if (ping > MULTI_MAX_PING_MS) return;

        long oldest = Long.MAX_VALUE;
        for (long t : recentAttackTimes) {
            if (t == 0L) return;
            if (t < oldest) oldest = t;
        }
        if (now - oldest > MULTI_WINDOW_MS) return;

        multiEvents++;
        lastMultiEventMs = now;
        java.util.Arrays.fill(recentAttackTimes, 0L);
        if (multiEvents >= 2) {
            flag("multi-crystal n=" + MULTI_COUNT + " in " + (now - oldest) + "ms ping=" + ping + "ms");
            multiEvents = 1;
        }
    }

    /** Constant client response time over a full window => scripted reaction to the spawn packet. */
    private void checkRobotic(long dt, int ping) {
        if (ping > ROBOT_MAX_PING_MS) return;

        long response = dt - ping;
        if (response < SAMPLE_MIN_RESPONSE_MS || response > SAMPLE_MAX_RESPONSE_MS) {
            // a slow / human response: forget the robot window completely
            responseCount = 0;
            responseIdx = 0;
            robotBuffer = Math.max(0.0, robotBuffer - 0.2);
            return;
        }

        responses[responseIdx] = response;
        responseIdx = (responseIdx + 1) % WINDOW;
        if (responseCount < WINDOW) responseCount++;
        if (responseCount < WINDOW) return;

        double sum = 0.0;
        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        for (double r : responses) {
            sum += r;
            if (r < min) min = r;
            if (r > max) max = r;
        }
        double mean = sum / WINDOW;
        double var = 0.0;
        for (double r : responses) var += (r - mean) * (r - mean);
        double std = Math.sqrt(var / WINDOW);

        if (mean < ROBOT_MAX_MEAN_MS && std < ROBOT_MAX_STD_MS && (max - min) < ROBOT_MAX_RANGE_MS) {
            robotBuffer += 1.0;
            // evidence is used up: the next hit needs 8 brand-new samples
            responseCount = 0;
            responseIdx = 0;
            if (robotBuffer >= 2.0) {
                flag("robotic-response mean=" + Math.round(mean) + "ms std=" + String.format(java.util.Locale.ROOT, "%.1f", std)
                        + "ms n=" + WINDOW + " ping=" + ping + "ms");
                robotBuffer = 0.75;
            }
        } else {
            robotBuffer = Math.max(0.0, robotBuffer - 0.1);
        }
    }

    private void samplePing(long now, int ping) {
        if (pingBucketStart == 0L || now - pingBucketStart >= PING_BUCKET_MS) {
            prevMinPing = curMinPing;
            curMinPing = ping;
            pingBucketStart = now;
        } else if (ping < curMinPing) {
            curMinPing = ping;
        }
    }

    /** Lowest ping seen over the last 3-6 seconds: a spike can only make this smaller, never larger. */
    private int referencePing(int fallback) {
        int ref = Math.min(curMinPing, prevMinPing);
        return ref == Integer.MAX_VALUE ? fallback : ref;
    }

    private int safePing() {
        try {
            return Math.max(0, player.getTransactionPing());
        } catch (Throwable ignored) {
            return 0;
        }
    }
}
