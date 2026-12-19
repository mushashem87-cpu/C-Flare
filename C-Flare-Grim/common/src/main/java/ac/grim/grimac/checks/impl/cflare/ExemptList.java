package ac.grim.grimac.checks.impl.cflare;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.player.GrimPlayer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Player exemption list for the C-Flare custom checks (Mace, SilentSwap, ThreatShield).
 * Config key (list of player names or UUIDs, case-insensitive):
 * <pre>
 * cflare-exempt:
 *   players:
 *     - SomeName
 *     - 123e4567-e89b-12d3-a456-426614174000
 * </pre>
 * Prefer UUIDs on offline-mode servers: a name can be taken by anyone there.
 * <p>
 * The list is STATIC on purpose: Grim calls {@code onReload} from inside the {@code Check} constructor, i.e. before
 * the subclass' own fields are initialised, so an instance field of a check is still {@code null} at that moment
 * (this caused a NullPointerException that disabled every check in update 15). The config is global anyway.
 */
public final class ExemptList {
    public static final String KEY = "cflare-exempt.players";

    private static volatile Set<String> entries = Collections.emptySet();

    private ExemptList() {
    }

    public static void reload(ConfigManager config) {
        Set<String> set = new HashSet<>();
        try {
            List<String> raw = config.getStringListElse(KEY, new ArrayList<>());
            if (raw != null) {
                for (String entry : raw) {
                    if (entry != null && !entry.trim().isEmpty()) {
                        set.add(entry.trim().toLowerCase(Locale.ROOT));
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // a broken list must never disable the checks: keep the list empty
        }
        entries = set;
    }

    public static boolean contains(GrimPlayer player) {
        Set<String> current = entries;
        if (current.isEmpty()) return false;
        String name = player.getName();
        if (name != null && current.contains(name.toLowerCase(Locale.ROOT))) return true;
        UUID id = player.getUniqueId();
        return id != null && current.contains(id.toString().toLowerCase(Locale.ROOT));
    }
}
