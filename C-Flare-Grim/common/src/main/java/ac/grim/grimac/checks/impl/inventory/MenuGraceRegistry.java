package ac.grim.grimac.checks.impl.inventory;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Shared, bounded-lifetime grace registry for server-owned control inventories. */
public final class MenuGraceRegistry {
    private static final ConcurrentHashMap<UUID, Long> UNTIL = new ConcurrentHashMap<>();
    private static final AtomicInteger GRANTS = new AtomicInteger();

    private MenuGraceRegistry() { }

    public static void grant(UUID uuid, long durationMs) {
        if (uuid == null) return;
        long now = System.currentTimeMillis();
        UNTIL.put(uuid, now + Math.max(0L, durationMs));
        // Opportunistic pruning avoids retaining disconnected users indefinitely.
        if ((GRANTS.incrementAndGet() & 31) == 0 || UNTIL.size() > 512) {
            UNTIL.entrySet().removeIf(entry -> entry.getValue() <= now);
        }
    }

    public static boolean isActive(UUID uuid) {
        if (uuid == null) return false;
        Long until = UNTIL.get(uuid);
        if (until == null) return false;
        if (System.currentTimeMillis() >= until) {
            UNTIL.remove(uuid, until);
            return false;
        }
        return true;
    }

    public static void clear(UUID uuid) {
        if (uuid != null) UNTIL.remove(uuid);
    }

    public static void clearAll() {
        UNTIL.clear();
    }
}
