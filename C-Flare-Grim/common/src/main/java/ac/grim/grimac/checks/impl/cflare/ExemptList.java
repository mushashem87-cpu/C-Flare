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
 */
public final class ExemptList {
    public static final String KEY = "cflare-exempt.players";

    private volatile Set<String> entries = Collections.emptySet();

    public void reload(ConfigManager config) {
        List<String> raw = config.getStringListElse(KEY, new ArrayList<>());
        Set<String> set = new HashSet<>();
        if (raw != null) {
            for (String entry : raw) {
                if (entry != null && !entry.trim().isEmpty()) {
                    set.add(entry.trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        entries = set;
    }

    public boolean contains(GrimPlayer player) {
        Set<String> current = entries;
        if (current.isEmpty()) return false;
        String name = player.getName();
        if (name != null && current.contains(name.toLowerCase(Locale.ROOT))) return true;
        UUID id = player.getUniqueId();
        return id != null && current.contains(id.toString().toLowerCase(Locale.ROOT));
    }
}
