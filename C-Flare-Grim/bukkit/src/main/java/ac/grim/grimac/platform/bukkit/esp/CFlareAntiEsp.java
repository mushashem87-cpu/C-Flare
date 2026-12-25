package ac.grim.grimac.platform.bukkit.esp;

import ac.grim.grimac.GrimAPI;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight, NMS-free Anti-ESP & Anti-Freecam / GhostHand shield for Paper/Spigot 1.21.11.
 * Inspired by PrismaAC's VisibilityService, SightModel, and HandNoClipCheck:
 * <ul>
 *   <li><b>Anti-ESP:</b> hides distant players who are strictly behind solid opaque walls across
 *       head/chest/feet ray traces (blocks Player ESP, Tracers, Boxes, Wall Nametags). Always reveals
 *       nearby players (&lt;= 7 blocks) and transparent-glass sightlines to avoid combat flicker.</li>
 *   <li><b>Anti-Freecam / GhostHand:</b> cancels container/block interactions and block breaks when
 *       a solid opaque block obstructs the real server eye line-of-sight to the target block.</li>
 * </ul>
 */
public final class CFlareAntiEsp implements Listener {
    private static final double MIN_HIDE_DISTANCE_SQ = 7.0 * 7.0;
    private static final double MAX_CHECK_DISTANCE_SQ = 64.0 * 64.0;
    private static final double MAX_INTERACT_DIST = 6.2;

    private final Plugin plugin;
    private final Map<UUID, Set<UUID>> hiddenMap = new ConcurrentHashMap<>();
    private BukkitTask task;
    private volatile int checkIntervalTicks = 4;
    private volatile double averageTickMillis = 0.0;
    private volatile boolean scheduling = false;
    private static volatile Boolean espOverride;
    private static volatile Boolean freecamOverride;

    /** Runtime toggles used by the Bukkit control panel. */
    public static void setEspEnabled(boolean enabled) { espOverride = enabled; persistToggle("anti-esp", enabled); }
    public static void setFreecamEnabled(boolean enabled) { freecamOverride = enabled; persistToggle("anti-freecam", enabled); }

    public static boolean getEspEnabled() {
        Boolean override = espOverride;
        boolean configured = configured("anti-esp.enabled");
        if (override == null) return configured;
        if (override == configured) espOverride = null; // reload caught up; the config is authoritative again
        return override;
    }

    public static boolean getFreecamEnabled() {
        Boolean override = freecamOverride;
        boolean configured = configured("anti-freecam.enabled");
        if (override == null) return configured;
        if (override == configured) freecamOverride = null;
        return override;
    }

    private static boolean configured(String path) {
        try { return GrimAPI.INSTANCE.getConfigManager().getConfig().getBooleanElse(path, true); }
        catch (Throwable ignored) { return true; }
    }

    /** Rewrites only the section's "enabled:" line so the rest of config.yml is left untouched. */
    private static void persistToggle(String section, boolean enabled) {
        try {
            Path file = GrimAPI.INSTANCE.getGrimPlugin().getDataFolder().toPath().resolve("config.yml");
            List<String> lines = new ArrayList<>(Files.readAllLines(file, StandardCharsets.UTF_8));
            int start = -1;
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).startsWith(section + ":")) { start = i; break; }
            }
            boolean written = false;
            for (int i = start + 1; start >= 0 && i < lines.size(); i++) {
                String line = lines.get(i);
                if (!line.isEmpty() && !Character.isWhitespace(line.charAt(0)) && line.charAt(0) != '#') break;
                if (line.trim().startsWith("enabled:")) {
                    lines.set(i, line.substring(0, line.indexOf("enabled:")) + "enabled: " + enabled);
                    written = true;
                    break;
                }
            }
            if (!written) {
                if (start >= 0) {
                    lines.add(start + 1, "    enabled: " + enabled);
                } else {
                    lines.add(section + ":");
                    lines.add("    enabled: " + enabled);
                }
            }
            Files.write(file, lines, StandardCharsets.UTF_8);
        } catch (Exception ex) {
            Bukkit.getLogger().warning("[C-Flare] Could not save " + section + " toggle: " + ex.getMessage());
        }
    }

    public CFlareAntiEsp(Plugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        stop();
        checkIntervalTicks = 4;
        schedule(20L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        scheduling = false;
        revealAll();
    }

    private boolean isEspEnabled() { return getEspEnabled(); }
    private boolean isFreecamEnabled() { return getFreecamEnabled(); }

    private void schedule(long delay) {
        if (scheduling) return;
        scheduling = true;
        task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            scheduling = false;
            long start = System.nanoTime();
            try {
                tickVisibility();
            } finally {
                double elapsed = (System.nanoTime() - start) / 1_000_000.0;
                averageTickMillis = averageTickMillis == 0.0 ? elapsed : averageTickMillis * 0.85 + elapsed * 0.15;
                if (averageTickMillis > 4.0 && checkIntervalTicks < 12) checkIntervalTicks++;
                else if (averageTickMillis < 3.0 && checkIntervalTicks > 4) checkIntervalTicks--;
                if (plugin.isEnabled()) schedule(checkIntervalTicks);
            }
        }, delay);
    }

    private void tickVisibility() {
        if (!isEspEnabled()) {
            if (!hiddenMap.isEmpty()) revealAll();
            return;
        }
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (!viewer.isOnline() || viewer.isOp()
                    || viewer.getGameMode() == GameMode.SPECTATOR
                    || viewer.getGameMode() == GameMode.CREATIVE) {
                revealAllFor(viewer);
                continue;
            }
            World world = viewer.getWorld();
            Location eye = viewer.getEyeLocation();
            Set<UUID> hidden = hiddenMap.computeIfAbsent(viewer.getUniqueId(), k -> ConcurrentHashMap.newKeySet());

            for (Player target : world.getPlayers()) {
                if (target == viewer || !target.isOnline()) continue;
                UUID tid = target.getUniqueId();
                if (target.isDead() || target.getGameMode() == GameMode.SPECTATOR) {
                    if (hidden.remove(tid)) viewer.showPlayer(plugin, target);
                    continue;
                }
                double distSq = eye.distanceSquared(target.getLocation());
                // Always visible in close combat or beyond normal tracking range.
                if (distSq <= MIN_HIDE_DISTANCE_SQ || distSq > MAX_CHECK_DISTANCE_SQ) {
                    if (hidden.remove(tid)) viewer.showPlayer(plugin, target);
                    continue;
                }
                boolean visible = hasAnySightline(world, eye, target);
                if (visible) {
                    if (hidden.remove(tid)) viewer.showPlayer(plugin, target);
                } else {
                    if (hidden.add(tid)) viewer.hidePlayer(plugin, target);
                }
            }
        }
    }

    /** True if ANY of head, chest, or feet has an unobstructed non-opaque ray from viewer eye. */
    private static boolean hasAnySightline(World world, Location eye, Player target) {
        Location base = target.getLocation();
        double[] offsets = {1.62, 1.0, 0.25};
        for (double yOff : offsets) {
            Location point = new Location(world, base.getX(), base.getY() + yOff, base.getZ());
            Vector delta = point.toVector().subtract(eye.toVector());
            double dist = delta.length();
            if (dist < 0.5) return true;
            RayTraceResult hit = world.rayTraceBlocks(eye, delta.normalize(), dist - 0.15,
                    FluidCollisionMode.NEVER, true);
            if (hit == null || hit.getHitBlock() == null) return true;
            Material m = hit.getHitBlock().getType();
            if (!m.isOccluding()) return true; // glass, bars, fences, leaves, slabs, etc.
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onWallInteract(PlayerInteractEvent event) {
        if (!isFreecamEnabled()) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block target = event.getClickedBlock();
        if (target == null) return;
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) return;
        if (player.hasPermission("cflare.bypass.freecam")) return;
        if (!isSensitiveInteract(target.getType())) return;
        if (isBlockedByOpaqueWall(player, target)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onWallBreak(BlockBreakEvent event) {
        if (!isFreecamEnabled()) return;
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) return;
        if (player.hasPermission("cflare.bypass.freecam")) return;
        if (isBlockedByOpaqueWall(player, event.getBlock())) {
            event.setCancelled(true);
        }
    }

    private static boolean isBlockedByOpaqueWall(Player player, Block target) {
        Location eye = player.getEyeLocation();
        Location center = target.getLocation().add(0.5, 0.5, 0.5);
        Vector delta = center.toVector().subtract(eye.toVector());
        double dist = delta.length();
        if (dist <= 1.25) return false;
        if (dist > MAX_INTERACT_DIST) return true;

        RayTraceResult hit = player.getWorld().rayTraceBlocks(eye, delta.normalize(), dist - 0.1,
                FluidCollisionMode.NEVER, true);
        if (hit == null || hit.getHitBlock() == null) return false;
        Block hitBlock = hit.getHitBlock();
        if (hitBlock.getX() == target.getX()
                && hitBlock.getY() == target.getY()
                && hitBlock.getZ() == target.getZ()) {
            return false;
        }
        return hitBlock.getType().isOccluding();
    }

    private static boolean isSensitiveInteract(Material m) {
        String name = m.name();
        return name.contains("CHEST") || name.contains("SHULKER_BOX") || name.contains("BARREL")
                || name.contains("FURNACE") || name.contains("HOPPER") || name.contains("DISPENSER")
                || name.contains("DROPPER") || name.contains("BREWING_STAND") || name.contains("ENCHANTING")
                || name.contains("ANVIL") || name.contains("CRAFTING_TABLE") || name.contains("DOOR")
                || name.contains("TRAPDOOR") || name.contains("BUTTON") || name.contains("LEVER");
    }

    private void revealAllFor(Player viewer) {
        Set<UUID> hidden = hiddenMap.remove(viewer.getUniqueId());
        if (hidden == null || hidden.isEmpty()) return;
        for (UUID tid : hidden) {
            Player t = Bukkit.getPlayer(tid);
            if (t != null && t.isOnline()) viewer.showPlayer(plugin, t);
        }
    }

    private void revealAll() {
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            revealAllFor(viewer);
        }
        hiddenMap.clear();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uid = event.getPlayer().getUniqueId();
        hiddenMap.remove(uid);
        for (Set<UUID> set : hiddenMap.values()) set.remove(uid);
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        revealAllFor(event.getPlayer());
    }
}
