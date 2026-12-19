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
 * Automated End Crystal PvP check (AutoCrystal / CrystalAura / ID-Prediction).
 * <p>
 * Tracks outgoing END_CRYSTAL spawn timestamps per player and detects:
 * 1) ID-Prediction: attacking a crystal less than 25 ms after its spawn packet was sent (physically impossible
 *    for a legitimate client to receive, render, and click it in < 25 ms).
 * 2) Fast Place-Break Loop: repeated attacks on freshly spawned crystals within 95 ms (skips ping > 200 ms).
 */
@CheckData(name = "CrystalAura", stableKey = "cflare.combat.crystalaura",
        description = "Impossible or automated End Crystal attack timing (ID-predict / AutoCrystal)", decay = 0.02)
public class CrystalAura extends Check implements PacketSendListener, PreViaPacketReceiveListener {
    private static final long TRACK_TTL_MS = 5000L;
    private static final int MAX_TRACKED = 64;
    private static final long ID_PREDICT_MS = 25L;
    private static final long FAST_BREAK_MS = 95L;
    private static final int MAX_PING_MS = 200;

    private final ConcurrentHashMap<Integer, Long> crystalSpawns = new ConcurrentHashMap<>();
    private double idPredictBuffer = 0.0;
    private double fastBreakBuffer = 0.0;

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

        Long spawnedAt = crystalSpawns.remove(targetId);
        if (spawnedAt == null) return;

        long dt = System.currentTimeMillis() - spawnedAt;
        if (dt < 0L || dt > TRACK_TTL_MS) return;

        int ping = safePing();
        if (dt < ID_PREDICT_MS) {
            idPredictBuffer += 1.0;
            if (idPredictBuffer >= 2.0) {
                if (flag("id-predict dt=" + dt + "ms ping=" + ping + "ms") && shouldModifyPackets()) {
                    event.setCancelled(true);
                    player.onPacketCancel();
                }
                idPredictBuffer = 0.75;
            }
            return;
        }

        if (ping > MAX_PING_MS) return;

        if (dt <= FAST_BREAK_MS) {
            fastBreakBuffer += 1.0;
            if (fastBreakBuffer >= 3.0) {
                flag("fast-break dt=" + dt + "ms ping=" + ping + "ms");
                fastBreakBuffer = 1.0;
            }
        } else {
            fastBreakBuffer = Math.max(0.0, fastBreakBuffer - 0.15);
            idPredictBuffer = Math.max(0.0, idPredictBuffer - 0.10);
        }
    }

    private int safePing() {
        try {
            return Math.max(0, player.getTransactionPing());
        } catch (Throwable ignored) {
            return 0;
        }
    }
}
