package ac.grim.grimac.manager.ban;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.manager.mute.MuteManager;
import ac.grim.grimac.manager.discord.DiscordLinkStore;
import ac.grim.grimac.manager.replay.ReplayRecorder;
import ac.grim.grimac.utils.anticheat.LogUtil;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * C-Flare built-in ban system (no external ban plugin needed). Bans are stored in plugins/&lt;plugin&gt;/bans.tsv.
 * Every ban gets a short ID (shown on the ban screen) so a player can quote it in an appeal.
 */
public final class BanManager {
    public static final BanManager INSTANCE = new BanManager();

    public static final long PERMANENT = MuteManager.PERMANENT;

    private static final String FILE_NAME = "bans.tsv";
    private static final String ID_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // no 0/O/1/I
    private static final SecureRandom RANDOM = new SecureRandom();

    public record Entry(String id, UUID uuid, String name, long expiresAt, String reason, String issuer, long createdAt) {
        public boolean isPermanent() {
            return expiresAt == PERMANENT;
        }

        public boolean isExpired() {
            return !isPermanent() && System.currentTimeMillis() >= expiresAt;
        }

        public long remainingMillis() {
            return isPermanent() ? PERMANENT : Math.max(0L, expiresAt - System.currentTimeMillis());
        }
    }

    private final Map<UUID, Entry> bans = new ConcurrentHashMap<>();
    private volatile boolean loaded = false;

    private BanManager() {
    }

    // ---------------------------------------------------------------- API

    /** Creates (or replaces) the ban of this player and returns it. Uses StrikeLedger to avoid downgrading or duplicating recent bans. */
    public Entry ban(UUID uuid, String name, long durationMillis, String reason, String issuer) {
        ensureLoaded();
        long now = System.currentTimeMillis();
        long expires = durationMillis == PERMANENT ? PERMANENT : now + durationMillis;
        Entry existing = bans.get(uuid);
        if (existing != null && !existing.isExpired()
                && !StrikeLedger.replaces(existing.expiresAt(), existing.createdAt(), expires, now, StrikeLedger.DEFAULT_DEDUPE_MS)) {
            return existing;
        }
        Entry entry = new Entry(newId(), uuid, clean(name), expires, clean(reason), clean(issuer), now);
        bans.put(uuid, entry);
        save();
        try {
            ReplayRecorder.saveBanReplay(entry);
            DiscordLinkStore.sendBanEmbed(entry);
            ac.grim.grimac.manager.resourcepack.PackSounds.playBanAll();
        } catch (Throwable t) {
            LogUtil.warn("C-Flare Replay: hook skipped for #" + entry.id() + ": " + t.getMessage());
        }
        return entry;
    }

    /** @return true if this player was already banned within the StrikeLedger dedupe window. */
    public boolean hasRecentBan(UUID uuid) {
        Entry entry = getActive(uuid);
        return entry != null && StrikeLedger.isRecent(entry.createdAt(), System.currentTimeMillis(), StrikeLedger.DEFAULT_DEDUPE_MS);
    }

    /** @return true if the player was banned and is now unbanned. */
    public boolean unban(UUID uuid) {
        ensureLoaded();
        boolean removed = bans.remove(uuid) != null;
        if (removed) save();
        return removed;
    }

    /** @return the active ban of this player, or null. Expired bans are removed automatically. */
    public @Nullable Entry getActive(UUID uuid) {
        ensureLoaded();
        Entry entry = bans.get(uuid);
        if (entry == null) return null;
        if (entry.isExpired()) {
            if (bans.remove(uuid, entry)) save();
            return null;
        }
        return entry;
    }

    public @Nullable Entry findByName(String name) {
        ensureLoaded();
        for (Entry entry : bans.values()) {
            if (entry.name().equalsIgnoreCase(name) && !entry.isExpired()) return entry;
        }
        return null;
    }

    public @Nullable Entry findById(String id) {
        ensureLoaded();
        String wanted = id.startsWith("#") ? id.substring(1) : id;
        for (Entry entry : bans.values()) {
            if (entry.id().equalsIgnoreCase(wanted) && !entry.isExpired()) return entry;
        }
        return null;
    }

    public List<Entry> listActive() {
        ensureLoaded();
        List<Entry> result = new ArrayList<>();
        boolean removedAny = false;
        for (Entry entry : bans.values()) {
            if (entry.isExpired()) {
                bans.remove(entry.uuid(), entry);
                removedAny = true;
            } else {
                result.add(entry);
            }
        }
        if (removedAny) save();
        result.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        return result;
    }

    // ------------------------------------------------------------ strikes (escalation ladder)

    private final Map<UUID, Integer> strikes = new ConcurrentHashMap<>();
    private final Map<UUID, Long> strikeLastMs = new ConcurrentHashMap<>();
    private volatile boolean strikesLoaded = false;

    /** Adds one strike to this player (decaying old strikes via StrikeLedger) and returns the new total. */
    public synchronized int addStrike(UUID uuid) {
        loadStrikes();
        long now = System.currentTimeMillis();
        int prev = strikes.getOrDefault(uuid, 0);
        long last = strikeLastMs.getOrDefault(uuid, now);
        int effective = StrikeLedger.effective(prev, last, now, StrikeLedger.DEFAULT_DECAY_MS);
        int total = effective + 1;
        strikes.put(uuid, total);
        strikeLastMs.put(uuid, now);
        saveStrikes();
        return total;
    }

    private synchronized void loadStrikes() {
        if (strikesLoaded) return;
        strikesLoaded = true;
        long now = System.currentTimeMillis();
        try {
            Path path = file().resolveSibling("strikes.tsv");
            if (!Files.exists(path)) return;
            for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                String[] parts = line.split("\t");
                if (parts.length < 2 || line.startsWith("#")) continue;
                try {
                    UUID uuid = UUID.fromString(parts[0]);
                    strikes.put(uuid, Integer.parseInt(parts[1].trim()));
                    long ts = parts.length >= 3 ? Long.parseLong(parts[2].trim()) : now;
                    strikeLastMs.put(uuid, ts);
                } catch (IllegalArgumentException ignored) {
                    // skip malformed line
                }
            }
        } catch (IOException | RuntimeException e) {
            LogUtil.error("C-Flare shield: failed to read strikes.tsv: " + e.getMessage());
        }
    }

    private synchronized void saveStrikes() {
        try {
            Path path = file().resolveSibling("strikes.tsv");
            Files.createDirectories(path.getParent());
            List<String> lines = new ArrayList<>();
            lines.add("# uuid\tstrikes\tlastStrikeMs");
            for (Map.Entry<UUID, Integer> e : strikes.entrySet()) {
                long ts = strikeLastMs.getOrDefault(e.getKey(), System.currentTimeMillis());
                lines.add(e.getKey() + "\t" + e.getValue() + "\t" + ts);
            }
            Files.write(path, lines, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            LogUtil.error("C-Flare shield: failed to save strikes.tsv: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------ helpers

    private String newId() {
        for (int attempt = 0; attempt < 50; attempt++) {
            StringBuilder sb = new StringBuilder(6);
            for (int i = 0; i < 6; i++) sb.append(ID_ALPHABET.charAt(RANDOM.nextInt(ID_ALPHABET.length())));
            String id = sb.toString();
            boolean taken = false;
            for (Entry entry : bans.values()) {
                if (entry.id().equals(id)) {
                    taken = true;
                    break;
                }
            }
            if (!taken) return id;
        }
        return Long.toString(System.currentTimeMillis(), 36).toUpperCase(java.util.Locale.ROOT);
    }

    private static String clean(String text) {
        if (text == null || text.isBlank()) return "No reason";
        return text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim();
    }

    // ------------------------------------------------------------ storage

    private Path file() {
        return GrimAPI.INSTANCE.getGrimPlugin().getDataFolder().toPath().resolve(FILE_NAME);
    }

    private synchronized void ensureLoaded() {
        if (loaded) return;
        loaded = true; // set first so a failing load can't loop
        Path path;
        try {
            path = file();
        } catch (Throwable t) {
            LogUtil.error("C-Flare ban: could not resolve data folder: " + t.getMessage());
            return;
        }
        if (!Files.exists(path)) return;
        try {
            for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] parts = line.split("\t", -1);
                if (parts.length < 7) continue;
                try {
                    UUID uuid = UUID.fromString(parts[1]);
                    Entry entry = new Entry(parts[0], uuid, parts[2], Long.parseLong(parts[3]), parts[4], parts[5], Long.parseLong(parts[6]));
                    if (!entry.isExpired()) bans.put(uuid, entry);
                } catch (IllegalArgumentException ignored) {
                    // skip malformed line
                }
            }
        } catch (IOException e) {
            LogUtil.error("C-Flare ban: failed to read " + FILE_NAME + ": " + e.getMessage());
        }
    }

    private synchronized void save() {
        try {
            Path path = file();
            Files.createDirectories(path.getParent());
            List<String> lines = new ArrayList<>();
            lines.add("# id\tuuid\tname\texpiresAt(ms, -1=permanent)\treason\tissuer\tcreatedAt(ms)");
            for (Entry e : bans.values()) {
                if (e.isExpired()) continue;
                lines.add(e.id() + "\t" + e.uuid() + "\t" + e.name() + "\t" + e.expiresAt() + "\t" + e.reason() + "\t" + e.issuer() + "\t" + e.createdAt());
            }
            Path tmp = path.resolveSibling(FILE_NAME + ".tmp");
            Files.write(tmp, lines, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LogUtil.error("C-Flare ban: failed to save " + FILE_NAME + ": " + e.getMessage());
        }
    }
}
