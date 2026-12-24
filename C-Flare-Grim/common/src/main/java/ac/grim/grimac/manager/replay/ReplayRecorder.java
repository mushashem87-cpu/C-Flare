package ac.grim.grimac.manager.replay;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.GrimProcessor;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.manager.ban.BanManager;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.LogUtil;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.world.Location;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * C-Flare Ban Replay Recorder (update 21).
 * <p>
 * Keeps a compact, allocation-light per-player ring buffer of the last {@code replay.window-seconds}
 * (default 60s, configurable 15..120s) of movement, rotation, attack/swing actions, nearby target snapshots,
 * and every recorded check flag. When any ban fires via {@link BanManager}, a JSON replay file is written
 * asynchronously to {@code plugins/C-Flare/replays/<BAN_ID>-<player>-<timestamp>.json} for inspection in
 * the standalone C-Flare Replay Viewer.
 * <p>
 * Rule #6 safe: config values are read through a {@code static volatile ConfigManager} holder and never
 * rely on instance field initialisers that could be overwritten after {@code onReload}.
 */
public class ReplayRecorder extends GrimProcessor implements PreViaPacketReceiveListener {
    private static final int DEFAULT_WINDOW_SECONDS = 60;
    private static final int MIN_WINDOW_SECONDS = 15;
    private static final int MAX_WINDOW_SECONDS = 120;
    private static final int DEFAULT_MAX_FILES = 100;
    private static final String DEFAULT_FOLDER = "replays";
    private static final long SAMPLE_INTERVAL_MS = 45L; // ~20 Hz max
    private static final int MAX_FLAGS = 240;
    private static final int MAX_FRAMES = MAX_WINDOW_SECONDS * 25; // ceiling for ring buffer
    private static final int MAX_ENTITIES = 64;

    private static final DateTimeFormatter FILE_TS =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC);

    // Rule #6: static config holder so constructor field init order can never clobber values
    private static volatile ConfigManager CONFIG;
    private static final Map<UUID, WeakReference<ReplayRecorder>> ACTIVE = new ConcurrentHashMap<>();

    // Compact immutable frame snapshot
    private record Frame(
            long t,
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            boolean onGround,
            int action, // 0=move, 1=attack, 2=swing, 3=interact
            int targetId
    ) {}

    private record FlagEvent(long t, String check, int vl, String detail, int ping) {}

    private record Hit(long t, int id, double x, double y, double z) {}

    private record TargetSnapshot(int id, String type, double x, double y, double z, long lastSeen) {}


    private final Object lock = new Object();
    private final Frame[] frames = new Frame[MAX_FRAMES];
    private int frameCursor = 0;
    private int frameCount = 0;

    private final FlagEvent[] flags = new FlagEvent[MAX_FLAGS];
    private int flagCursor = 0;
    private int flagCount = 0;

    private final Map<Integer, TargetSnapshot> targets = new ConcurrentHashMap<>();

    private double lastX, lastY, lastZ;
    private float lastYaw, lastPitch;
    private boolean lastGround = true;
    private boolean hasPosition = false;
    private long lastSampleMs = 0L;
    private int pendingAction = 0;
    private int pendingTargetId = -1;
    private boolean registered = false;
    private boolean packSent = false;
    private long nextPackAttemptMs = 0L;
    private final Hit[] hits = new Hit[MAX_FLAGS];
    private int hitCursor = 0;
    private int hitCount = 0;

    public ReplayRecorder(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(@NotNull ConfigManager config) {
        super.onReload(config);
        CONFIG = config;
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        // The resource pack does not depend on replay recording
        long packNow = System.currentTimeMillis();
        if (!packSent && packNow >= nextPackAttemptMs
                && event.getConnectionState() == com.github.retrooper.packetevents.protocol.ConnectionState.PLAY) {
            packSent = ac.grim.grimac.manager.resourcepack.EmbeddedPackServer.sendIfEnabled(player);
            // Avoid retrying on every movement packet while the global HTTP server is in backoff.
            nextPackAttemptMs = packNow + 60_000L;
        }
        if (!isEnabled()) return;

        if (!registered) {
            registered = true;
            ACTIVE.put(player.getUniqueId(), new WeakReference<>(this));
            pruneStaleRefs();
        }

        PacketTypeCommon type = event.getPacketType();
        if (type == PacketType.Play.Client.ATTACK) {
            int entityId = new WrapperPlayClientAttack(event).getEntityId();
            recordTarget(entityId);
            pendingAction = 1;
            pendingTargetId = entityId;
            return;
        }
        if (type == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
            int entityId = interact.getEntityId();
            recordTarget(entityId);
            pendingAction = interact.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK ? 1 : 3;
            pendingTargetId = entityId;
            return;
        }
        if (type == PacketType.Play.Client.ANIMATION) {
            if (pendingAction == 0) pendingAction = 2;
            return;
        }

        // A standing 1.21.2+ player sends no movement packet: flush the attack at the end of the tick
        if (type == PacketType.Play.Client.CLIENT_TICK_END && player.supportsEndTickPreVia()) {
            if (pendingAction != 0 && hasPosition) pushFrame(System.currentTimeMillis());
            return;
        }

        if (!WrapperPlayClientPlayerFlying.isFlying(type)) return;

        WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
        Location loc = flying.getLocation();
        if (flying.hasPositionChanged()) {
            lastX = loc.getX();
            lastY = loc.getY();
            lastZ = loc.getZ();
            hasPosition = true;
        }
        if (flying.hasRotationChanged()) {
            lastYaw = loc.getYaw();
            lastPitch = loc.getPitch();
        }
        lastGround = flying.isOnGround();

        if (!hasPosition) return;

        long now = System.currentTimeMillis();
        // Always capture action frames immediately; otherwise sample at ~20 Hz
        if (pendingAction == 0 && now - lastSampleMs < SAMPLE_INTERVAL_MS) return;

        pushFrame(now);
    }

    private void pushFrame(long now) {
        lastSampleMs = now;
        int act = pendingAction;
        int tid = pendingTargetId;
        pendingAction = 0;
        pendingTargetId = -1;

        synchronized (lock) {
            frames[frameCursor] = new Frame(now, lastX, lastY, lastZ, lastYaw, lastPitch, lastGround, act, tid);
            frameCursor = (frameCursor + 1) % MAX_FRAMES;
            if (frameCount < MAX_FRAMES) frameCount++;
        }
    }

    private void recordTarget(int entityId) {
        if (entityId == player.entityID || entityId <= 0) return;
        try {
            PacketEntity entity = player.compensatedEntities.entityMap.get(entityId);
            if (entity == null) return;
            String typeName = entity.getType() != null ? entity.getType().getName().getKey() : "entity";
            if (targets.size() >= MAX_ENTITIES && !targets.containsKey(entityId)) {
                // Evict oldest entry
                Integer oldestKey = null;
                long oldestTime = Long.MAX_VALUE;
                for (Map.Entry<Integer, TargetSnapshot> e : targets.entrySet()) {
                    if (e.getValue().lastSeen() < oldestTime) {
                        oldestTime = e.getValue().lastSeen();
                        oldestKey = e.getKey();
                    }
                }
                if (oldestKey != null) targets.remove(oldestKey);
            }
            synchronized (lock) {
                hits[hitCursor] = new Hit(System.currentTimeMillis(), entityId,
                        entity.trackedServerPosition.getPos().getX(),
                        entity.trackedServerPosition.getPos().getY(),
                        entity.trackedServerPosition.getPos().getZ());
                hitCursor = (hitCursor + 1) % MAX_FLAGS;
                if (hitCount < MAX_FLAGS) hitCount++;
            }
            targets.put(entityId, new TargetSnapshot(
                    entityId,
                    typeName,
                    entity.trackedServerPosition.getPos().getX(),
                    entity.trackedServerPosition.getPos().getY(),
                    entity.trackedServerPosition.getPos().getZ(),
                    System.currentTimeMillis()
            ));
        } catch (Throwable ignored) {
            // Never disrupt packet processing for replay metadata
        }
    }

    /** Hook called from {@code Check.recordFlag} whenever any check flags this player. */
    public static void recordFlag(@NotNull GrimPlayer player, @NotNull Check check, int vl, @Nullable String detail) {
        if (!isEnabled()) return;
        try {
            ReplayRecorder recorder = player.checkManager.get(ReplayRecorder.class);
            if (recorder == null) return;
            long now = System.currentTimeMillis();
            String safeDetail = detail == null ? "" : detail;
            synchronized (recorder.lock) {
                recorder.flags[recorder.flagCursor] = new FlagEvent(now, check.getCheckName(), vl, safeDetail,
                        player.getTransactionPing());
                recorder.flagCursor = (recorder.flagCursor + 1) % MAX_FLAGS;
                if (recorder.flagCount < MAX_FLAGS) recorder.flagCount++;
            }
        } catch (Throwable ignored) {
            // Replay capture must never break check execution
        }
    }

    /** Called by {@link BanManager#ban} to persist the pre-ban replay window asynchronously. */
    public static void saveBanReplay(@NotNull BanManager.Entry entry) {
        if (!isEnabled()) return;
        WeakReference<ReplayRecorder> ref = ACTIVE.get(entry.uuid());
        ReplayRecorder recorder = ref != null ? ref.get() : null;
        if (recorder == null) return;

        final int windowSec = windowSeconds();
        final long cutoff = entry.createdAt() - (windowSec * 1000L);
        final List<Frame> frameSnap = new ArrayList<>();
        final List<FlagEvent> flagSnap = new ArrayList<>();
        final List<TargetSnapshot> targetSnap = new ArrayList<>(recorder.targets.values());
        targetSnap.sort(Comparator.comparingInt(TargetSnapshot::id));

        final List<Hit> hitSnap = new ArrayList<>();
        final String brand = recorder.player.getBrand();
        final int pingAtBan = recorder.player.getTransactionPing();

        synchronized (recorder.lock) {
            for (int i = 0; i < recorder.hitCount; i++) {
                Hit h = recorder.hits[Math.floorMod(recorder.hitCursor - recorder.hitCount + i, MAX_FLAGS)];
                if (h != null && h.t() >= cutoff) hitSnap.add(h);
            }
            for (int i = 0; i < recorder.frameCount; i++) {
                int idx = Math.floorMod(recorder.frameCursor - recorder.frameCount + i, MAX_FRAMES);
                Frame f = recorder.frames[idx];
                if (f != null && f.t() >= cutoff) frameSnap.add(f);
            }
            for (int i = 0; i < recorder.flagCount; i++) {
                int idx = Math.floorMod(recorder.flagCursor - recorder.flagCount + i, MAX_FLAGS);
                FlagEvent fl = recorder.flags[idx];
                if (fl != null && fl.t() >= cutoff) flagSnap.add(fl);
            }
        }

        if (frameSnap.isEmpty() && flagSnap.isEmpty()) return;

        Thread writer = new Thread(() -> writeJson(entry, windowSec, frameSnap, flagSnap, targetSnap, hitSnap, brand, pingAtBan),
                "C-Flare-Replay-" + entry.id());
        writer.setDaemon(true);
        writer.start();
    }

    private static void writeJson(BanManager.Entry entry, int windowSec,
                                  List<Frame> frames, List<FlagEvent> flags,
                                  List<TargetSnapshot> targets, List<Hit> hits, String brand, int pingAtBan) {
        try {
            Path dir = replayDir();
            Files.createDirectories(dir);
            Path dataRoot = GrimAPI.INSTANCE.getGrimPlugin().getDataFolder().toPath().toRealPath();
            Path realReplayDir = dir.toRealPath();
            if (!realReplayDir.startsWith(dataRoot)) {
                throw new IOException("Replay directory resolves outside the C-Flare data folder");
            }

            String safeName = entry.name().replaceAll("[^a-zA-Z0-9_\\-]", "_");
            String ts = FILE_TS.format(Instant.ofEpochMilli(entry.createdAt()));
            String fileName = entry.id() + "-" + safeName + "-" + ts + ".json";
            Path out = dir.resolve(fileName);

            long t0 = !frames.isEmpty() ? frames.get(0).t()
                    : (!flags.isEmpty() ? flags.get(0).t() : entry.createdAt());

            StringBuilder sb = new StringBuilder(Math.max(4096, frames.size() * 72));
            sb.append("{\n");
            sb.append("  \"format\": \"cflare-replay-v1\",\n");
            sb.append("  \"banId\": ").append(q(entry.id())).append(",\n");
            sb.append("  \"player\": ").append(q(entry.name())).append(",\n");
            sb.append("  \"uuid\": ").append(q(entry.uuid().toString())).append(",\n");
            sb.append("  \"reason\": ").append(q(entry.reason())).append(",\n");
            sb.append("  \"issuer\": ").append(q(entry.issuer())).append(",\n");
            sb.append("  \"createdAt\": ").append(entry.createdAt()).append(",\n");
            sb.append("  \"createdIso\": ").append(q(Instant.ofEpochMilli(entry.createdAt()).toString())).append(",\n");
            sb.append("  \"windowSeconds\": ").append(windowSec).append(",\n");
            sb.append("  \"baseTimeMs\": ").append(t0).append(",\n");
            sb.append("  \"durationMs\": ").append(Math.max(0L, entry.createdAt() - t0)).append(",\n");
            sb.append("  \"frameCount\": ").append(frames.size()).append(",\n");
            sb.append("  \"flagCount\": ").append(flags.size()).append(",\n");

            sb.append("  \"brand\": ").append(q(brand)).append(",\n");
            sb.append("  \"pingAtBan\": ").append(Math.max(0, pingAtBan)).append(",\n");
            sb.append("  \"frameSchema\": ").append(q("dtMs,x,y,z,yaw,pitch,onGround,action,targetId")).append(",\n");
            sb.append("  \"actionLegend\": {\"0\":\"move\",\"1\":\"attack\",\"2\":\"swing\",\"3\":\"interact\"},\n");

            // [dtMs, targetId, x, y, z] at the moment of each attack / interact
            sb.append("  \"hits\": [");
            for (int i = 0; i < hits.size(); i++) {
                Hit h = hits.get(i);
                if (i > 0) sb.append(',');
                sb.append('[').append(Math.max(0L, h.t() - t0)).append(',').append(h.id())
                        .append(',').append(r3(h.x())).append(',').append(r3(h.y())).append(',').append(r3(h.z())).append(']');
            }
            sb.append("],\n");

            sb.append("  \"entities\": [\n");
            for (int i = 0; i < targets.size(); i++) {
                TargetSnapshot e = targets.get(i);
                sb.append("    {\"id\":").append(e.id())
                        .append(",\"type\":").append(q(e.type()))
                        .append(",\"x\":").append(r3(e.x()))
                        .append(",\"y\":").append(r3(e.y()))
                        .append(",\"z\":").append(r3(e.z()))
                        .append("}");
                if (i + 1 < targets.size()) sb.append(',');
                sb.append('\n');
            }
            sb.append("  ],\n");

            sb.append("  \"flags\": [\n");
            for (int i = 0; i < flags.size(); i++) {
                FlagEvent fl = flags.get(i);
                sb.append("    {\"t\":").append(Math.max(0L, fl.t() - t0))
                        .append(",\"check\":").append(q(fl.check()))
                        .append(",\"vl\":").append(fl.vl())
                        .append(",\"detail\":").append(q(fl.detail()))
                        .append(",\"ping\":").append(fl.ping())
                        .append("}");
                if (i + 1 < flags.size()) sb.append(',');
                sb.append('\n');
            }
            sb.append("  ],\n");

            // Compact numeric arrays per frame: [dtMs, x, y, z, yaw, pitch, onGround(0/1), action, targetId]
            sb.append("  \"frames\": [\n");
            for (int i = 0; i < frames.size(); i++) {
                Frame f = frames.get(i);
                sb.append("    [").append(Math.max(0L, f.t() - t0))
                        .append(',').append(r3(f.x()))
                        .append(',').append(r3(f.y()))
                        .append(',').append(r3(f.z()))
                        .append(',').append(r2(f.yaw()))
                        .append(',').append(r2(f.pitch()))
                        .append(',').append(f.onGround() ? 1 : 0)
                        .append(',').append(f.action())
                        .append(',').append(f.targetId())
                        .append(']');
                if (i + 1 < frames.size()) sb.append(',');
                sb.append('\n');
            }
            sb.append("  ]\n");
            sb.append("}\n");

            writeAtomically(out, sb.toString());
            LogUtil.info("C-Flare Replay: saved #" + entry.id() + " -> " + dir.getFileName() + "/" + fileName
                    + " (" + frames.size() + " frames, " + flags.size() + " flags)");
            pruneOldFiles(dir, maxFiles());
        } catch (IOException | RuntimeException e) {
            LogUtil.error("C-Flare Replay: failed to save replay for #" + entry.id() + ": " + e.getMessage());
        }
    }

    /** Writes a complete replay snapshot before making the final JSON filename visible. */
    private static void writeAtomically(Path destination, String content) throws IOException {
        Path directory = destination.getParent();
        Path temporary = Files.createTempFile(directory, destination.getFileName().toString() + ".", ".tmp");
        boolean moved = false;
        try {
            Files.writeString(temporary, content, StandardCharsets.UTF_8);
            try {
                Files.move(temporary, destination, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, destination, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            moved = true;
        } finally {
            if (!moved) Files.deleteIfExists(temporary);
        }
    }

    private static void pruneOldFiles(Path dir, int maxFiles) {
        try (Stream<Path> stream = Files.list(dir)) {
            List<Path> jsonFiles = stream
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .sorted(Comparator.comparingLong(p -> {
                        try {
                            return Files.getLastModifiedTime(p).toMillis();
                        } catch (IOException e) {
                            return 0L;
                        }
                    }))
                    .toList();
            int excess = jsonFiles.size() - maxFiles;
            for (int i = 0; i < excess; i++) {
                Files.deleteIfExists(jsonFiles.get(i));
            }
        } catch (IOException | RuntimeException ignored) {
            // Non-critical housekeeping
        }
    }

    private static void pruneStaleRefs() {
        ACTIVE.entrySet().removeIf(e -> e.getValue().get() == null);
    }

    /** Returns a bounded, read-only view of recent replay files. */
    public static List<ReplayLibrary.ReplayFileInfo> listSavedReplays(int limit) {
        return ReplayLibrary.list(replayDir(), limit);
    }

    /** Looks up a direct-child replay filename without accepting arbitrary filesystem paths. */
    public static ReplayLibrary.ReplayFileInfo findSavedReplay(String fileName) {
        return ReplayLibrary.find(replayDir(), fileName);
    }

    private static Path replayDir() {
        String folder = DEFAULT_FOLDER;
        try {
            ConfigManager cfg = CONFIG != null ? CONFIG : GrimAPI.INSTANCE.getConfigManager().getConfig();
            folder = cfg.getStringElse("replay.folder", DEFAULT_FOLDER);
            if (folder == null || folder.isBlank()) folder = DEFAULT_FOLDER;
        } catch (Throwable ignored) {
            folder = DEFAULT_FOLDER;
        }
        Path dataFolder = GrimAPI.INSTANCE.getGrimPlugin().getDataFolder().toPath().toAbsolutePath().normalize();
        Path resolved = dataFolder.resolve(folder).normalize();
        return resolved.startsWith(dataFolder) ? resolved : dataFolder.resolve(DEFAULT_FOLDER);
    }

    private static boolean isEnabled() {
        try {
            ConfigManager cfg = CONFIG != null ? CONFIG : GrimAPI.INSTANCE.getConfigManager().getConfig();
            return cfg.getBooleanElse("replay.enabled", true);
        } catch (Throwable t) {
            return true;
        }
    }

    private static int windowSeconds() {
        try {
            ConfigManager cfg = CONFIG != null ? CONFIG : GrimAPI.INSTANCE.getConfigManager().getConfig();
            int val = cfg.getIntElse("replay.window-seconds", DEFAULT_WINDOW_SECONDS);
            return Math.max(MIN_WINDOW_SECONDS, Math.min(MAX_WINDOW_SECONDS, val));
        } catch (Throwable t) {
            return DEFAULT_WINDOW_SECONDS;
        }
    }

    private static int maxFiles() {
        try {
            ConfigManager cfg = CONFIG != null ? CONFIG : GrimAPI.INSTANCE.getConfigManager().getConfig();
            return Math.max(10, Math.min(1000, cfg.getIntElse("replay.max-files", DEFAULT_MAX_FILES)));
        } catch (Throwable t) {
            return DEFAULT_MAX_FILES;
        }
    }

    private static String r2(float v) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return "0";
        return String.valueOf(Math.round(v * 100.0f) / 100.0f);
    }

    private static String r3(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "0";
        return String.valueOf(Math.round(v * 1000.0) / 1000.0);
    }

    private static String q(String s) {
        if (s == null) return "\"\"";
        StringBuilder out = new StringBuilder(s.length() + 4);
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) out.append(' ');
                    else out.append(c);
                }
            }
        }
        out.append('"');
        return out.toString();
    }
}
