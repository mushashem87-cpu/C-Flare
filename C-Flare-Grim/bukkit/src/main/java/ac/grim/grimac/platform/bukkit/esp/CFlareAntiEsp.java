package ac.grim.grimac.platform.bukkit.esp;

import ac.grim.grimac.GrimAPI;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.TileState;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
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
import java.util.HashSet;
import java.util.Iterator;
import java.util.concurrent.ThreadLocalRandom;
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
    private final Map<UUID, Set<UUID>> hiddenMobs = new ConcurrentHashMap<>();
    private final Map<UUID, List<Location>> decoys = new ConcurrentHashMap<>();
    private static final double MOB_RANGE = 48.0;
    private static final int MAX_MOBS_PER_VIEWER = 60;
    private static final int[][] NEIGHBOURS = {{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
    private int passes = 0;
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
        return flag(path, true);
    }

    private static boolean flag(String path, boolean fallback) {
        try { return GrimAPI.INSTANCE.getConfigManager().getConfig().getBooleanElse(path, fallback); }
        catch (Throwable ignored) { return fallback; }
    }

    private static int number(String path, int fallback) {
        try { return GrimAPI.INSTANCE.getConfigManager().getConfig().getIntElse(path, fallback); }
        catch (Throwable ignored) { return fallback; }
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
            if (!hiddenMap.isEmpty() || !hiddenMobs.isEmpty() || !decoys.isEmpty()) revealAll();
            return;
        }
        passes++;
        boolean exemptOps = flag("anti-esp.exempt-ops", false);
        boolean hideMobs = flag("anti-esp.hide-mobs", true);
        int decoyCount = flag("anti-esp.decoy-chests", true)
                ? Math.max(0, Math.min(32, number("anti-esp.decoy-chest-count", 8))) : 0;
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (!viewer.isOnline() || (exemptOps && viewer.isOp())
                    || viewer.getGameMode() == GameMode.SPECTATOR
                    || viewer.getGameMode() == GameMode.CREATIVE) {
                revealAllFor(viewer);
                continue;
            }
            if (hideMobs) tickMobs(viewer); else revealMobs(viewer);
            if (passes % 5 == 0) tickDecoys(viewer, decoyCount);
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
                if (distSq <= MIN_HIDE_DISTANCE_SQ || distSq > MAX_CHECK_DISTANCE_SQ || target.isGlowing()) {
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

    /** Mob ESP: the client cannot draw a mob that the server stopped sending. */
    private void tickMobs(Player viewer) {
        Location eye = viewer.getEyeLocation();
        Set<UUID> hidden = hiddenMobs.computeIfAbsent(viewer.getUniqueId(), k -> ConcurrentHashMap.newKeySet());
        Set<UUID> seen = new HashSet<>();
        int checked = 0;
        for (Entity entity : viewer.getNearbyEntities(MOB_RANGE, MOB_RANGE, MOB_RANGE)) {
            if (!(entity instanceof LivingEntity) || entity instanceof Player) continue;
            LivingEntity mob = (LivingEntity) entity;
            boolean wasHidden = hidden.contains(mob.getUniqueId());
            // Over the budget: keep the current state instead of flickering.
            if (checked >= MAX_MOBS_PER_VIEWER) {
                if (wasHidden) seen.add(mob.getUniqueId());
                continue;
            }
            checked++;
            Location base = mob.getLocation();
            if (mob.isGlowing() || eye.distanceSquared(base) <= MIN_HIDE_DISTANCE_SQ
                    || hasMobSightline(eye, base, mob.getHeight())) {
                continue;
            }
            seen.add(mob.getUniqueId());
            if (!wasHidden) {
                hidden.add(mob.getUniqueId());
                viewer.hideEntity(plugin, mob);
            }
        }
        for (Iterator<UUID> it = hidden.iterator(); it.hasNext(); ) {
            UUID id = it.next();
            if (seen.contains(id)) continue;
            Entity entity = Bukkit.getEntity(id);
            if (entity != null) viewer.showEntity(plugin, entity);
            it.remove();
        }
    }

    private static boolean hasMobSightline(Location eye, Location base, double height) {
        World world = eye.getWorld();
        double[] offsets = {height * 0.9, height * 0.5, 0.1};
        for (double yOff : offsets) {
            Vector delta = new Vector(base.getX() - eye.getX(), base.getY() + yOff - eye.getY(), base.getZ() - eye.getZ());
            double dist = delta.length();
            if (dist < 0.5) return true;
            RayTraceResult hit = world.rayTraceBlocks(eye, delta.normalize(), dist - 0.15, FluidCollisionMode.NEVER, true);
            if (hit == null || hit.getHitBlock() == null || !hit.getHitBlock().getType().isOccluding()) return true;
        }
        return false;
    }

    private void revealMobs(Player viewer) {
        Set<UUID> hidden = hiddenMobs.remove(viewer.getUniqueId());
        if (hidden == null) return;
        for (UUID id : hidden) {
            Entity entity = Bukkit.getEntity(id);
            if (entity != null) viewer.showEntity(plugin, entity);
        }
    }

    /**
     * Chest ESP: fake chests sent only to this viewer, only inside fully buried blocks, so a normal
     * client never sees them. The world itself is never changed.
     */
    private void tickDecoys(Player viewer, int wanted) {
        List<Location> list = decoys.computeIfAbsent(viewer.getUniqueId(), k -> new ArrayList<>());
        Location at = viewer.getLocation();
        World world = at.getWorld();
        BlockData chest = Material.CHEST.createBlockData();
        for (Iterator<Location> it = list.iterator(); it.hasNext(); ) {
            Location loc = it.next();
            if (!world.equals(loc.getWorld()) || loc.distanceSquared(at) > MAX_CHECK_DISTANCE_SQ) {
                restore(viewer, loc);
                it.remove();
            } else if (!isBuried(world, loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()) || list.size() > wanted) {
                restore(viewer, loc);
                it.remove();
            } else {
                viewer.sendBlockChange(loc, chest); // chunk resends erase fakes
            }
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int lowest = Math.max(world.getMinHeight() + 1, at.getBlockY() - 24);
        int highest = Math.min(world.getMaxHeight() - 2, at.getBlockY() + 4);
        if (highest <= lowest) return;
        for (int attempt = 0; attempt < 60 && list.size() < wanted; attempt++) {
            int x = at.getBlockX() + random.nextInt(-40, 41);
            int z = at.getBlockZ() + random.nextInt(-40, 41);
            int y = random.nextInt(lowest, highest);
            Location loc = new Location(world, x, y, z);
            if (loc.distanceSquared(at) < 100.0 || list.contains(loc) || !isBuried(world, x, y, z)) continue;
            if (world.getBlockAt(x, y, z).getState() instanceof TileState) continue;
            list.add(loc);
            viewer.sendBlockChange(loc, chest);
        }
    }

    private static boolean isBuried(World world, int x, int y, int z) {
        if (y <= world.getMinHeight() || y >= world.getMaxHeight() - 1) return false;
        if (!isLoaded(world, x, z) || !world.getBlockAt(x, y, z).getType().isOccluding()) return false;
        for (int[] n : NEIGHBOURS) {
            if (!isLoaded(world, x + n[0], z + n[2])) return false;
            if (!world.getBlockAt(x + n[0], y + n[1], z + n[2]).getType().isOccluding()) return false;
        }
        return true;
    }

    private static boolean isLoaded(World world, int x, int z) {
        return world.isChunkLoaded(x >> 4, z >> 4);
    }

    private static void restore(Player viewer, Location loc) {
        if (viewer.getWorld().equals(loc.getWorld()) && isLoaded(loc.getWorld(), loc.getBlockX(), loc.getBlockZ())) {
            viewer.sendBlockChange(loc, loc.getBlock().getBlockData());
        }
    }

    private void revealDecoys(Player viewer) {
        List<Location> list = decoys.remove(viewer.getUniqueId());
        if (list == null) return;
        for (Location loc : list) restore(viewer, loc);
    }

    /** Removes a fake as soon as a neighbouring block is dug, before the player can look at it. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDigNearDecoy(BlockBreakEvent event) {
        Player viewer = event.getPlayer();
        List<Location> list = decoys.get(viewer.getUniqueId());
        if (list == null) return;
        Location broken = event.getBlock().getLocation();
        for (Iterator<Location> it = list.iterator(); it.hasNext(); ) {
            Location loc = it.next();
            if (broken.getWorld().equals(loc.getWorld()) && broken.distanceSquared(loc) <= 4.0) {
                it.remove();
                Bukkit.getScheduler().runTask(plugin, () -> restore(viewer, loc));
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
        revealMobs(viewer);
        revealDecoys(viewer);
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
        hiddenMobs.clear();
        decoys.clear();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uid = event.getPlayer().getUniqueId();
        hiddenMap.remove(uid);
        hiddenMobs.remove(uid);
        decoys.remove(uid);
        for (Set<UUID> set : hiddenMap.values()) set.remove(uid);
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        revealAllFor(event.getPlayer());
        decoys.remove(event.getPlayer().getUniqueId());
    }
}
