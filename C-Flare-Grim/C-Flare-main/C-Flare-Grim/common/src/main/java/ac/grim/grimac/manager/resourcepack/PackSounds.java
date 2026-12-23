package ac.grim.grimac.manager.resourcepack;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.platform.api.player.PlatformPlayer;
import ac.grim.grimac.platform.api.sender.Sender;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Automatically plays the C-Flare Maroon Royal custom sounds ({@code cflare:alert} and {@code cflare:ban})
 * bundled inside {@code cflare-pack.zip}.
 * <p>
 * Optional {@code config.yml} keys:
 * <pre>
 * resource-pack:
 *   sounds:
 *     enabled: true
 *     alert-cooldown-ms: 1200
 *     alert-volume: 0.65
 *     ban-volume: 0.85
 * </pre>
 */
public final class PackSounds {
    private static final String ALERT_SOUND = "cflare:alert";
    private static final String BAN_SOUND = "cflare:ban";
    private static final Map<UUID, Long> LAST_ALERT_MS = new ConcurrentHashMap<>();

    private PackSounds() {
    }

    /** Plays {@code cflare:alert} to each staff listener with a per-player cooldown. */
    public static void playAlert(@Nullable Set<PlatformPlayer> recipients) {
        if (recipients == null || recipients.isEmpty()) return;
        try {
            ConfigManager cfg = GrimAPI.INSTANCE.getConfigManager().getConfig();
            if (!cfg.getBooleanElse("resource-pack.sounds.enabled", true)) return;

            long cooldownMs = Math.max(250L, cfg.getIntElse("resource-pack.sounds.alert-cooldown-ms", 1200));
            double volume = clamp(cfg.getDoubleElse("resource-pack.sounds.alert-volume", 0.65), 0.05, 1.5);
            long now = System.currentTimeMillis();
            Sender console = GrimAPI.INSTANCE.getPlatformServer().getConsoleSender();

            for (PlatformPlayer player : recipients) {
                if (player == null) continue;
                UUID id = player.getUniqueId();
                Long last = LAST_ALERT_MS.get(id);
                if (last != null && now - last < cooldownMs) continue;
                LAST_ALERT_MS.put(id, now);
                String name = player.getName();
                if (name == null || name.isBlank()) continue;
                final String cmd = "execute at " + name + " run playsound " + ALERT_SOUND + " master " + name + " ~ ~ ~ " + volume + " 1.0";
                GrimAPI.INSTANCE.getScheduler().getGlobalRegionScheduler().run(GrimAPI.INSTANCE.getGrimPlugin(), () ->
                        GrimAPI.INSTANCE.getPlatformServer().dispatchCommand(console, cmd));
            }
            if (LAST_ALERT_MS.size() > 512) {
                LAST_ALERT_MS.entrySet().removeIf(e -> now - e.getValue() > 60_000L);
            }
        } catch (Throwable ignored) {
            // Audio feedback must never break alerts
        }
    }

    /** Plays {@code cflare:ban} to all online players when a ban executes. */
    public static void playBanAll() {
        try {
            ConfigManager cfg = GrimAPI.INSTANCE.getConfigManager().getConfig();
            if (!cfg.getBooleanElse("resource-pack.sounds.enabled", true)) return;

            double volume = clamp(cfg.getDoubleElse("resource-pack.sounds.ban-volume", 0.85), 0.05, 1.5);
            Sender console = GrimAPI.INSTANCE.getPlatformServer().getConsoleSender();
            for (PlatformPlayer player : GrimAPI.INSTANCE.getPlatformPlayerFactory().getOnlinePlayers()) {
                if (player == null) continue;
                String name = player.getName();
                if (name == null || name.isBlank()) continue;
                final String cmd = "execute at " + name + " run playsound " + BAN_SOUND + " master " + name + " ~ ~ ~ " + volume + " 1.0";
                GrimAPI.INSTANCE.getScheduler().getGlobalRegionScheduler().run(GrimAPI.INSTANCE.getGrimPlugin(), () ->
                        GrimAPI.INSTANCE.getPlatformServer().dispatchCommand(console, cmd));
            }
        } catch (Throwable ignored) {
            // Audio feedback must never break bans
        }
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
