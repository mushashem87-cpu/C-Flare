package ac.grim.grimac.manager.exempt;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.manager.mute.MuteManager;
import ac.grim.grimac.utils.anticheat.LogUtil;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * C-Flare built-in exemption list: players listed here are not checked at all
 * (no checks, no alerts, no punishments). Works without any permission plugin.
 * Stored in plugins/&lt;plugin&gt;/exempts.tsv (one entry per line, tab separated).
 *
 * Duration parsing/formatting is shared with {@link MuteManager}.
 */
public final class ExemptManager {
    public static final ExemptManager INSTANCE = new ExemptManager();

    /** Permanent exemption marker (same value as the mute system). */
    public static final long PERMANENT = MuteManager.PERMANENT;

    private static final String FILE_NAME = "exempts.tsv";

    public record Entry(UUID uuid, String name, long expiresAt, String reason, String issuer, long createdAt) {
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

    private final Map<UUID, Entry> entries = new ConcurrentHashMap<>();
    private volatile boolean loaded = false;

    private ExemptManager() {
    }

    // ---------------------------------------------------------------- API

    public void add(UUID uuid, String name, long durationMillis, String reason, String issuer) {
        ensureLoaded();
        long expires = durationMillis == PERMANENT ? PERMANENT : System.currentTimeMillis() + durationMillis;
        entries.put(uuid, new Entry(uuid, name, expires, clean(reason), clean(issuer), System.currentTimeMillis()));
        save();
    }

    /** @return true if the player was exempt and is no longer. */
    public boolean remove(UUID uuid) {
        ensureLoaded();
        boolean removed = entries.remove(uuid) != null;
        if (removed) save();
        return removed;
    }

    /** Fast check used on join. Expired entries are removed automatically. */
    public boolean isExempt(@Nullable UUID uuid) {
        return uuid != null && getActive(uuid) != null;
    }

    public @Nullable Entry getActive(UUID uuid) {
        ensureLoaded();
        Entry entry = entries.get(uuid);
        if (entry == null) return null;
        if (entry.isExpired()) {
            if (entries.remove(uuid, entry)) save();
            return null;
        }
        return entry;
    }

    public @Nullable Entry findByName(String name) {
        ensureLoaded();
        for (Entry entry : entries.values()) {
            if (entry.name().equalsIgnoreCase(name) && !entry.isExpired()) return entry;
        }
        return null;
    }

    public List<Entry> listActive() {
        ensureLoaded();
        List<Entry> result = new ArrayList<>();
        boolean removedAny = false;
        for (Entry entry : entries.values()) {
            if (entry.isExpired()) {
                entries.remove(entry.uuid(), entry);
                removedAny = true;
            } else {
                result.add(entry);
            }
        }
        if (removedAny) save();
        result.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        return result;
    }

    // ------------------------------------------------------------ helpers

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
            LogUtil.error("C-Flare exempt: could not resolve data folder: " + t.getMessage());
            return;
        }
        if (!Files.exists(path)) return;
        try {
            for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] parts = line.split("\t", -1);
                if (parts.length < 6) continue;
                try {
                    UUID uuid = UUID.fromString(parts[0]);
                    Entry entry = new Entry(uuid, parts[1], Long.parseLong(parts[2]), parts[3], parts[4], Long.parseLong(parts[5]));
                    if (!entry.isExpired()) entries.put(uuid, entry);
                } catch (IllegalArgumentException ignored) {
                    // skip malformed line
                }
            }
        } catch (IOException e) {
            LogUtil.error("C-Flare exempt: failed to read " + FILE_NAME + ": " + e.getMessage());
        }
    }

    private synchronized void save() {
        try {
            Path path = file();
            Files.createDirectories(path.getParent());
            List<String> lines = new ArrayList<>();
            lines.add("# uuid\tname\texpiresAt(ms, -1=permanent)\treason\tissuer\tcreatedAt(ms)");
            for (Entry e : entries.values()) {
                if (e.isExpired()) continue;
                lines.add(e.uuid() + "\t" + e.name() + "\t" + e.expiresAt() + "\t" + e.reason() + "\t" + e.issuer() + "\t" + e.createdAt());
            }
            Path tmp = path.resolveSibling(FILE_NAME + ".tmp");
            Files.write(tmp, lines, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LogUtil.error("C-Flare exempt: failed to save " + FILE_NAME + ": " + e.getMessage());
        }
    }
}
