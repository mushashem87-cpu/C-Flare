package ac.grim.grimac.manager.mute;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.utils.anticheat.LogUtil;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * C-Flare built-in mute system. No external mute plugin is needed.
 * Mutes are stored in plugins/&lt;plugin&gt;/mutes.tsv (one mute per line, tab separated).
 */
public final class MuteManager {
    public static final MuteManager INSTANCE = new MuteManager();

    /** Permanent mute marker. */
    public static final long PERMANENT = -1L;
    /** Returned by {@link #parseDuration(String)} for an invalid duration. */
    public static final long INVALID = -2L;

    private static final Pattern DURATION_PART = Pattern.compile("(\\d+)([smhdw])", Pattern.CASE_INSENSITIVE);
    private static final String FILE_NAME = "mutes.tsv";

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

    private final Map<UUID, Entry> mutes = new ConcurrentHashMap<>();
    private volatile boolean loaded = false;

    private MuteManager() {
    }

    // ---------------------------------------------------------------- API

    public void mute(UUID uuid, String name, long durationMillis, String reason, String issuer) {
        ensureLoaded();
        long expires = durationMillis == PERMANENT ? PERMANENT : System.currentTimeMillis() + durationMillis;
        mutes.put(uuid, new Entry(uuid, name, expires, clean(reason), clean(issuer), System.currentTimeMillis()));
        save();
    }

    /** @return true if the player was muted and is now unmuted. */
    public boolean unmute(UUID uuid) {
        ensureLoaded();
        boolean removed = mutes.remove(uuid) != null;
        if (removed) save();
        return removed;
    }

    /** @return the active mute for this player, or null. Expired mutes are removed automatically. */
    public @Nullable Entry getActive(UUID uuid) {
        ensureLoaded();
        Entry entry = mutes.get(uuid);
        if (entry == null) return null;
        if (entry.isExpired()) {
            if (mutes.remove(uuid, entry)) save();
            return null;
        }
        return entry;
    }

    public @Nullable Entry findByName(String name) {
        ensureLoaded();
        for (Entry entry : mutes.values()) {
            if (entry.name().equalsIgnoreCase(name) && !entry.isExpired()) return entry;
        }
        return null;
    }

    public List<Entry> listActive() {
        ensureLoaded();
        List<Entry> result = new ArrayList<>();
        boolean removedAny = false;
        for (Entry entry : mutes.values()) {
            if (entry.isExpired()) {
                mutes.remove(entry.uuid(), entry);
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

    /**
     * Parses durations like 30s, 10m, 2h, 7d, 1w and combinations such as 1d12h.
     * "perm" / "permanent" / "forever" give {@link #PERMANENT}. Anything else gives {@link #INVALID}.
     */
    public static long parseDuration(String input) {
        if (input == null) return INVALID;
        String text = input.trim().toLowerCase(Locale.ROOT);
        if (text.equals("perm") || text.equals("permanent") || text.equals("forever")) return PERMANENT;
        if (text.isEmpty()) return INVALID;

        Matcher matcher = DURATION_PART.matcher(text);
        long total = 0L;
        int consumed = 0;
        while (matcher.find()) {
            if (matcher.start() != consumed) return INVALID;
            consumed = matcher.end();
            long amount;
            try {
                amount = Long.parseLong(matcher.group(1));
            } catch (NumberFormatException e) {
                return INVALID;
            }
            long unit = switch (matcher.group(2).charAt(0)) {
                case 's' -> 1_000L;
                case 'm' -> 60_000L;
                case 'h' -> 3_600_000L;
                case 'd' -> 86_400_000L;
                case 'w' -> 604_800_000L;
                default -> 0L;
            };
            total += amount * unit;
            if (total < 0 || total > 10L * 365L * 86_400_000L) return INVALID; // overflow / absurd (>10 years)
        }
        if (consumed != text.length() || total <= 0) return INVALID;
        return total;
    }

    public static String formatDuration(long millis) {
        if (millis == PERMANENT) return "permanent";
        long seconds = Math.max(1L, millis / 1000L);
        long days = seconds / 86_400L;
        seconds %= 86_400L;
        long hours = seconds / 3_600L;
        seconds %= 3_600L;
        long minutes = seconds / 60L;
        seconds %= 60L;
        StringBuilder sb = new StringBuilder();
        if (days > 0) sb.append(days).append("d ");
        if (hours > 0) sb.append(hours).append("h ");
        if (minutes > 0) sb.append(minutes).append("m ");
        if (seconds > 0 && days == 0) sb.append(seconds).append("s ");
        return sb.toString().trim();
    }

    /** Message shown to a muted player who tries to chat. Uses & colour codes. */
    public static String muteNotice(Entry entry) {
        String time = entry.isPermanent() ? "permanently" : "for another " + formatDuration(entry.remainingMillis());
        return "&4\u2726 &c&lC-Flare &8\u00BB &cYou are muted " + time + ". &7Reason: &f" + entry.reason();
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
            LogUtil.error("C-Flare mute: could not resolve data folder: " + t.getMessage());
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
                    if (!entry.isExpired()) mutes.put(uuid, entry);
                } catch (IllegalArgumentException ignored) {
                    // skip malformed line
                }
            }
        } catch (IOException e) {
            LogUtil.error("C-Flare mute: failed to read " + FILE_NAME + ": " + e.getMessage());
        }
    }

    private synchronized void save() {
        try {
            Path path = file();
            Files.createDirectories(path.getParent());
            List<String> lines = new ArrayList<>();
            lines.add("# uuid\tname\texpiresAt(ms, -1=permanent)\treason\tissuer\tcreatedAt(ms)");
            for (Entry e : mutes.values()) {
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
            LogUtil.error("C-Flare mute: failed to save " + FILE_NAME + ": " + e.getMessage());
        }
    }
}
