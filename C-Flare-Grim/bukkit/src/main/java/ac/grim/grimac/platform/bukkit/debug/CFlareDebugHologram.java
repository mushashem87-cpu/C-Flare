package ac.grim.grimac.platform.bukkit.debug;

import ac.grim.grimac.manager.shield.LiveTrustRegistry;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Staff-only floating debug readout above flagged players:
 *   AVG: 94% | 88% 92% 95% 97% 99%
 *   Last: AimAssistZeroLag
 *
 * Only visible to online staff with the configured permission (default: cflare.alerts).
 * Uses non-persistent TextDisplay entities with zero world saves and automatic cleanup.
 */
public final class CFlareDebugHologram implements Listener {
    private static final long UPDATE_PERIOD_TICKS = 4L;
    private static final double HEAD_OFFSET_Y = 2.55;

    private final JavaPlugin plugin;
    private final Map<UUID, TextDisplay> displays = new HashMap<>();
    private BukkitTask task;

    private boolean enabled = true;
    private String permission = "cflare.alerts";
    private double maxDistanceSq = 48.0 * 48.0;
    private long expireMs = 12_000L;

    public CFlareDebugHologram(JavaPlugin plugin) {
        this.plugin = plugin;
        reloadConfig();
    }

    public void reloadConfig() {
        try {
            File cfgFile = new File(plugin.getDataFolder(), "config.yml");
            if (!cfgFile.isFile()) return;
            FileConfiguration cfg = YamlConfiguration.loadConfiguration(cfgFile);
            enabled = cfg.getBoolean("debug-hologram.enabled", true);
            String perm = cfg.getString("debug-hologram.permission", "cflare.alerts");
            permission = (perm == null || perm.isBlank()) ? "cflare.alerts" : perm.trim();
            double dist = Math.max(12.0, Math.min(128.0, cfg.getDouble("debug-hologram.max-distance", 48.0)));
            maxDistanceSq = dist * dist;
            long secs = Math.max(4L, Math.min(60L, cfg.getLong("debug-hologram.expire-seconds", 12L)));
            expireMs = secs * 1000L;
        } catch (Throwable ignored) {
            // Keep safe defaults if config.yml cannot be parsed.
        }
    }

    public void start() {
        if (task != null) return;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::safeTick, 20L, UPDATE_PERIOD_TICKS);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        for (TextDisplay d : displays.values()) {
            removeDisplay(d);
        }
        displays.clear();
        LiveTrustRegistry.clearAll();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        LiveTrustRegistry.remove(id);
        TextDisplay removed = displays.remove(id);
        removeDisplay(removed);
    }

    private void safeTick() {
        try {
            tick();
        } catch (Throwable ignored) {
            // Never allow a transient entity error to stop the hologram loop.
        }
    }

    private void tick() {
        if (!enabled) {
            if (!displays.isEmpty()) {
                for (TextDisplay d : displays.values()) removeDisplay(d);
                displays.clear();
            }
            return;
        }

        long now = System.currentTimeMillis();
        Set<Player> staff = new HashSet<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.isOnline() && p.hasPermission(permission)) {
                staff.add(p);
            }
        }

        if (staff.isEmpty()) {
            if (!displays.isEmpty()) {
                for (TextDisplay d : displays.values()) removeDisplay(d);
                displays.clear();
            }
            return;
        }

        Set<UUID> active = new HashSet<>();
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (!target.isOnline() || target.isDead()) continue;
            UUID id = target.getUniqueId();
            LiveTrustRegistry.Snapshot snap = LiveTrustRegistry.snapshot(id, now, expireMs);
            if (snap == null) continue;

            World world = target.getWorld();
            Location loc = target.getLocation();
            boolean anyNearbyStaff = false;
            for (Player viewer : staff) {
                if (viewer.getUniqueId().equals(id)) continue;
                if (viewer.getWorld().equals(world) && viewer.getLocation().distanceSquared(loc) <= maxDistanceSq) {
                    anyNearbyStaff = true;
                    break;
                }
            }
            if (!anyNearbyStaff) continue;

            Location holoLoc = loc.clone().add(0.0, HEAD_OFFSET_Y, 0.0);
            TextDisplay display = displays.get(id);
            if (display == null || !display.isValid() || !display.getWorld().equals(world)) {
                removeDisplay(display);
                display = spawnDisplay(world, holoLoc);
                if (display == null) continue;
                displays.put(id, display);
            } else {
                display.teleport(holoLoc);
            }

            display.setText(formatText(snap));
            for (Player viewer : staff) {
                if (viewer.getUniqueId().equals(id)) {
                    viewer.hideEntity(plugin, display);
                    continue;
                }
                if (viewer.getWorld().equals(world) && viewer.getLocation().distanceSquared(loc) <= maxDistanceSq) {
                    viewer.showEntity(plugin, display);
                } else {
                    viewer.hideEntity(plugin, display);
                }
            }
            active.add(id);
        }

        Iterator<Map.Entry<UUID, TextDisplay>> it = displays.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, TextDisplay> entry = it.next();
            if (!active.contains(entry.getKey())) {
                removeDisplay(entry.getValue());
                it.remove();
            }
        }
    }

    private TextDisplay spawnDisplay(World world, Location loc) {
        try {
            return world.spawn(loc, TextDisplay.class, td -> {
                td.setPersistent(false);
                td.setGravity(false);
                td.setVisibleByDefault(false);
                td.setBillboard(Display.Billboard.CENTER);
                td.setShadowed(true);
                td.setSeeThrough(false);
                td.setLineWidth(300);
                td.setBackgroundColor(Color.fromARGB(165, 16, 18, 28));
                td.setAlignment(TextDisplay.TextAlignment.CENTER);
            });
        } catch (Throwable t) {
            return null;
        }
    }

    private static String formatText(LiveTrustRegistry.Snapshot snap) {
        StringBuilder sb = new StringBuilder(96);
        sb.append("§f§lAVG: ").append(colorFor(snap.average)).append("§l").append(snap.average).append("%");
        sb.append(" §8|");
        for (int s : snap.samples) {
            sb.append(' ').append(colorFor(s)).append(s).append('%');
        }
        sb.append("\n");
        sb.append("§7Last: §f").append(snap.lastCheck);
        if (snap.hard) {
            sb.append(" §c§l[HARD]");
        }
        return sb.toString();
    }

    private static String colorFor(int pct) {
        if (pct >= 90) return "§c";
        if (pct >= 70) return "§6";
        if (pct >= 40) return "§e";
        return "§a";
    }

    private static void removeDisplay(TextDisplay d) {
        if (d == null) return;
        try {
            if (d.isValid()) d.remove();
        } catch (Throwable ignored) {}
    }
}
