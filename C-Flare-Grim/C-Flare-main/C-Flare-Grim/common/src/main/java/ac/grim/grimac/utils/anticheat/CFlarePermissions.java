package ac.grim.grimac.utils.anticheat;

import org.jetbrains.annotations.Nullable;

/**
 * C-Flare permission namespace.
 * <p>
 * Every permission node of the plugin now lives under {@code cflare.*}
 * (for example {@code cflare.alerts}, {@code cflare.exempt.reach}).
 * Servers that still have the old {@code grim.*} nodes in LuckPerms keep working:
 * a {@code cflare.x} check is also granted when {@code grim.x} is explicitly granted.
 */
public final class CFlarePermissions {
    public static final String NAMESPACE = "cflare.";
    public static final String LEGACY_NAMESPACE = "grim.";

    private CFlarePermissions() {
    }

    /**
     * @return the legacy {@code grim.*} twin of a {@code cflare.*} node, or {@code null} if the node is not in our namespace.
     */
    public static @Nullable String legacyTwin(@Nullable String node) {
        if (node == null || !node.startsWith(NAMESPACE)) return null;
        return LEGACY_NAMESPACE + node.substring(NAMESPACE.length());
    }
}
