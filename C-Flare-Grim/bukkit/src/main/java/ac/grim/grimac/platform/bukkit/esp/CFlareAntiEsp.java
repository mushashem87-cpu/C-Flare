package ac.grim.grimac.platform.bukkit.esp;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.manager.shield.ServerStallGuard;
import org.bukkit.Bukkit;
import io.papermc.paper.event.packet.PlayerChunkLoadEvent;
import io.papermc.paper.event.player.PlayerTrackEntityEvent;
import org.bukkit.Chunk;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.BlockState;
import org.bukkit.block.TileState;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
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
 *       nearby players (&lt;= 4 blocks) and transparent-glass sightlines to avoid combat flicker.</li>
 *   <li><b>Anti-Freecam / GhostHand:</b> cancels container/block interactions and block breaks when
 *       a solid opaque block obstructs the real server eye line-of-sight to the target block.</li>
 * </ul>
 */
public final class CFlareAntiEsp implements Listener {
    private static final double MIN_HIDE_DISTANCE_SQ = 4.0 * 4.0;
    private static final double MAX_CHECK_DISTANCE_SQ = 64.0 * 64.0;
    private static final double MAX_INTERACT_DIST = 6.2;

    private final Plugin plugin;
    private final Map<UUID, Set<UUID>> hiddenMap = new ConcurrentHashMap<>();
    private final Map<UUID, Set<UUID>> hiddenMobs = new ConcurrentHashMap<>();
    private final Map<UUID, List<Location>> decoys = new ConcurrentHashMap<>();
    private static final double MOB_RANGE = 128.0;
    private static final int MAX_MOBS_PER_VIEWER = 120;
    /** Vanilla/Paper track players up to 128 blocks; anything the client receives must be checked. */
    private static final double MAX_PLAYER_CHECK_SQ = 160.0 * 160.0;
    private static final long BLOCKED_CACHE_MS = 200L;
    private final Map<String, Long> blockedTracks = new HashMap<>();
    private Listener paperHooks;
    private static final int[][] NEIGHBOURS = {{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
    private int passes = 0;
    /** Real containers currently faked as stone, per viewer. */
    private final Map<UUID, Set<Location>> hiddenTiles = new ConcurrentHashMap<>();
    /** Container positions per chunk, rebuilt after CHUNK_CACHE_MS. */
    private final Map<ChunkCacheKey, CachedChunk> tileCache = new HashMap<>();
    private static final long CHUNK_CACHE_MS = 5000L;
    private static final int TILE_CHUNK_RADIUS = 4;
    private static final int MAX_CHUNK_SCANS_PER_VIEWER_PASS = 6;
    private static final int MAX_TILE_CHECKS_PER_VIEWER = 48;
    private static final double TILE_ALWAYS_SHOW_SQ = 4.0 * 4.0;
    private final Map<UUID, Integer> tileCursor = new ConcurrentHashMap<>();

    private record ChunkCacheKey(UUID worldId, int chunkX, int chunkZ) { }

    private static final class CachedChunk {
        final long at;
        final List<Location> list;
        CachedChunk(long at, List<Location> list) { this.at = at; this.list = list; }
    }
    private BukkitTask task;
    private BukkitTask heartbeat;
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
        heartbeat = Bukkit.getScheduler().runTaskTimer(plugin,
                () -> ServerStallGuard.beat(System.nanoTime() / 1_000_000L), 1L, 1L);
        try {
            paperHooks = new PaperHooks();
            Bukkit.getPluginManager().registerEvents(paperHooks, plugin);
        } catch (Throwable t) {
            // Plain Spigot has no such events: the periodic pass below still hides, just a moment later.
            paperHooks = null;
            plugin.getLogger().warning("Anti-ESP pre-send hiding unavailable (needs Paper): " + t);
        }
        schedule(20L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        scheduling = false;
        if (heartbeat != null) {
            heartbeat.cancel();
            heartbeat = null;
        }
        ServerStallGuard.reset();
        if (paperHooks != null) {
            HandlerList.unregisterAll(paperHooks);
            paperHooks = null;
        }
        blockedTracks.clear();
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
            if (!hiddenMap.isEmpty() || !hiddenMobs.isEmpty() || !decoys.isEmpty() || !hiddenTiles.isEmpty()) revealAll();
            return;
        }
        passes++;
        boolean exemptOps = flag("anti-esp.exempt-ops", false);
        boolean hideMobs = flag("anti-esp.hide-mobs", true);
        boolean hideChests = flag("anti-esp.hide-chests", true);
        if (passes % 50 == 0) {
            long old = System.currentTimeMillis() - BLOCKED_CACHE_MS;
            blockedTracks.values().removeIf(t -> t < old);
        }
        if (passes % 100 == 0) {
            long expired = System.currentTimeMillis() - CHUNK_CACHE_MS * 6;
            tileCache.values().removeIf(c -> c.at < expired);
        }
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
            if (hideChests) tickTiles(viewer); else revealTiles(viewer);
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
                if (distSq <= MIN_HIDE_DISTANCE_SQ || distSq > MAX_PLAYER_CHECK_SQ || target.isGlowing()) {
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
        int onlinePlayers = Math.max(1, Bukkit.getOnlinePlayers().size());
        int mobBudget = Math.max(4, Math.min(MAX_MOBS_PER_VIEWER, 1200 / onlinePlayers));
        for (Entity entity : viewer.getNearbyEntities(MOB_RANGE, MOB_RANGE, MOB_RANGE)) {
            if (!(entity instanceof LivingEntity) || entity instanceof Player) continue;
            LivingEntity mob = (LivingEntity) entity;
            boolean wasHidden = hidden.contains(mob.getUniqueId());
            // Over the budget: keep the current state instead of flickering.
            if (checked >= mobBudget) {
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
        if (eye.getWorld() == null || !eye.getWorld().equals(base.getWorld())) return false;
        double[] offsets = {height * 0.9, height * 0.5, 0.1};
        for (double yOff : offsets) {
            Location point = new Location(base.getWorld(), base.getX(), base.getY() + yOff, base.getZ());
            if (hasClearSightline(eye, point, null)) return true;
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

    /**
     * Chest ESP on REAL containers: a container the viewer has no line of sight to is sent as stone
     * to that viewer only. The world is never changed. Chunk resends bring the real block back, so
     * hidden ones are re-sent every few passes.
     */
    private void tickTiles(Player viewer) {
        Location eye = viewer.getEyeLocation();
        World world = eye.getWorld();
        Set<Location> hidden = hiddenTiles.computeIfAbsent(viewer.getUniqueId(), k -> new HashSet<>());
        int cx = eye.getBlockX() >> 4;
        int cz = eye.getBlockZ() >> 4;
        List<Location> near = new ArrayList<>();
        int onlinePlayers = Math.max(1, Bukkit.getOnlinePlayers().size());
        int scanLimit = Math.max(1, Math.min(MAX_CHUNK_SCANS_PER_VIEWER_PASS, 48 / onlinePlayers));
        int tileBudget = Math.max(1, Math.min(MAX_TILE_CHECKS_PER_VIEWER, 96 / onlinePlayers));
        int[] scanBudget = {0}; // independent, player-count-scaled budget for each viewer
        for (int dx = -TILE_CHUNK_RADIUS; dx <= TILE_CHUNK_RADIUS; dx++) {
            for (int dz = -TILE_CHUNK_RADIUS; dz <= TILE_CHUNK_RADIUS; dz++) {
                if (!world.isChunkLoaded(cx + dx, cz + dz)) continue;
                near.addAll(containersIn(world, cx + dx, cz + dz, scanBudget, scanLimit));
            }
        }
        BlockData mask = maskFor(world);
        boolean resend = passes % 5 == 0;
        // Anything close is revealed immediately, outside the ray budget.
        for (Iterator<Location> it = hidden.iterator(); it.hasNext(); ) {
            Location loc = it.next();
            if (!world.equals(loc.getWorld()) || eye.distanceSquared(loc) > 256.0 * 256.0) { it.remove(); continue; }
            if (eye.distanceSquared(loc.clone().add(0.5, 0.5, 0.5)) <= TILE_ALWAYS_SHOW_SQ) {
                restore(viewer, loc);
                it.remove();
            } else if (resend && isLoaded(world, loc.getBlockX(), loc.getBlockZ())) {
                viewer.sendBlockChange(loc, mask);
            }
        }
        if (near.isEmpty()) return;
        // Round-robin so large storage rooms are covered over several passes instead of one.
        int size = near.size();
        int start = tileCursor.getOrDefault(viewer.getUniqueId(), 0) % size;
        int budget = Math.min(size, tileBudget);
        for (int i = 0; i < budget; i++) {
            Location loc = near.get((start + i) % size);
            double distSq = eye.distanceSquared(loc.clone().add(0.5, 0.5, 0.5));
            boolean show = distSq <= TILE_ALWAYS_SHOW_SQ
                    || (distSq <= MAX_CHECK_DISTANCE_SQ && hasTileSightline(eye, loc));
            if (show) {
                if (hidden.remove(loc)) restore(viewer, loc);
            } else if (hidden.add(loc)) {
                viewer.sendBlockChange(loc, mask);
            }
        }
        tileCursor.put(viewer.getUniqueId(), (start + budget) % size);
    }

    private boolean isExemptViewer(Player viewer) {
        return viewer.getGameMode() == GameMode.SPECTATOR || viewer.getGameMode() == GameMode.CREATIVE
                || (flag("anti-esp.exempt-ops", false) && viewer.isOp());
    }

    /** Paper only: acts at the moment the server is about to reveal something, not a few ticks later. */
    public final class PaperHooks implements Listener {
        /** Cancelled = the entity is never sent. The server asks again, so it appears once visible. */
        @EventHandler(ignoreCancelled = true)
        public void onTrack(PlayerTrackEntityEvent event) {
            if (!isEspEnabled()) return;
            Player viewer = event.getPlayer();
            Entity entity = event.getEntity();
            if (!(entity instanceof LivingEntity) || isExemptViewer(viewer)) return;
            boolean isPlayer = entity instanceof Player;
            if (!isPlayer && !flag("anti-esp.hide-mobs", true)) return;
            Location eye = viewer.getEyeLocation();
            Location base = entity.getLocation();
            if (!eye.getWorld().equals(base.getWorld()) || entity.isGlowing()
                    || eye.distanceSquared(base) <= MIN_HIDE_DISTANCE_SQ) return;
            String key = viewer.getUniqueId() + ":" + entity.getEntityId();
            long now = System.currentTimeMillis();
            Long blocked = blockedTracks.get(key);
            if (blocked != null && now - blocked < BLOCKED_CACHE_MS) {
                event.setCancelled(true);
                return;
            }
            boolean visible = isPlayer ? hasAnySightline(eye.getWorld(), eye, (Player) entity)
                    : hasMobSightline(eye, base, ((LivingEntity) entity).getHeight());
            if (visible) {
                blockedTracks.remove(key);
            } else {
                if (blockedTracks.size() > 8192) blockedTracks.clear();
                blockedTracks.put(key, now);
                event.setCancelled(true);
            }
        }

        /** Masks containers right behind the chunk packet; the periodic pass reveals the visible ones. */
        @EventHandler
        public void onChunk(PlayerChunkLoadEvent event) {
            Player viewer = event.getPlayer();
            if (!isEspEnabled() || !flag("anti-esp.hide-chests", true) || isExemptViewer(viewer)) return;
            Chunk chunk = event.getChunk();
            World world = chunk.getWorld();
            Location eye = viewer.getEyeLocation();
            if (!world.equals(eye.getWorld())) return;
            Set<Location> hidden = hiddenTiles.computeIfAbsent(viewer.getUniqueId(), k -> new HashSet<>());
            BlockData mask = maskFor(world);
            for (BlockState state : chunk.getTileEntities()) {
                if (!isContainer(state.getType())) continue;
                Location loc = state.getLocation();
                if (eye.distanceSquared(loc.clone().add(0.5, 0.5, 0.5)) <= TILE_ALWAYS_SHOW_SQ
                        || hasTileSightline(eye, loc)) continue;
                hidden.add(loc);
                viewer.sendBlockChange(loc, mask);
            }
        }
    }

    private List<Location> containersIn(World world, int chunkX, int chunkZ, int[] scanBudget, int scanLimit) {
        ChunkCacheKey key = new ChunkCacheKey(world.getUID(), chunkX, chunkZ);
        long now = System.currentTimeMillis();
        CachedChunk cached = tileCache.get(key);
        if (cached != null && now - cached.at < CHUNK_CACHE_MS) return cached.list;
        // Scanning costs main-thread time: a few chunks per pass, stale data meanwhile.
        if (scanBudget[0] >= scanLimit) return cached == null ? Collections.emptyList() : cached.list;
        scanBudget[0]++;
        List<Location> found = new ArrayList<>();
        Chunk chunk = world.getChunkAt(chunkX, chunkZ);
        for (BlockState state : chunk.getTileEntities()) {
            if (isContainer(state.getType())) found.add(state.getLocation());
        }
        tileCache.put(key, new CachedChunk(now, found));
        return found;
    }

    private static boolean isContainer(Material m) {
        String name = m.name();
        return name.endsWith("CHEST") || name.endsWith("SHULKER_BOX") || name.equals("BARREL")
                || name.equals("HOPPER") || name.equals("SPAWNER");
    }

    private static BlockData maskFor(World world) {
        if (world.getEnvironment() == World.Environment.NETHER) return Material.NETHERRACK.createBlockData();
        if (world.getEnvironment() == World.Environment.THE_END) return Material.END_STONE.createBlockData();
        return Material.STONE.createBlockData();
    }

    /** True if any sampled point on the container is visible without an opaque block in between. */
    private static boolean hasTileSightline(Location eye, Location block) {
        World world = eye.getWorld();
        double[][] points = {{0.5, 0.5, 0.5}, {0.5, 0.95, 0.5}, {0.05, 0.5, 0.5}, {0.95, 0.5, 0.5}};
        for (double[] p : points) {
            Location target = new Location(world, block.getX() + p[0], block.getY() + p[1], block.getZ() + p[2]);
            if (hasClearTileRay(eye, target, block)) return true;
        }
        return false;
    }

    /** Walks through transparent collision shapes while continuing to test blocks behind them. */
    private static boolean hasClearTileRay(Location eye, Location target, Location targetBlock) {
        return hasClearSightline(eye, target, targetBlock);
    }

    /**
     * A shared, bounded ray walker for players, mobs, containers, and interaction checks.
     * Non-occluding blocks are traversed instead of being treated as an automatic clear line;
     * opaque blocks still terminate the ray. The cap makes pathological transparent corridors
     * conservative (hidden/blocked) without allowing unbounded work on the server tick thread.
     */
    private static boolean hasClearSightline(Location eye, Location target, Location targetBlock) {
        if (eye == null || target == null || eye.getWorld() == null
                || !eye.getWorld().equals(target.getWorld())) return false;
        World world = eye.getWorld();
        if (targetBlock != null && !world.equals(targetBlock.getWorld())) return false;

        Vector delta = target.toVector().subtract(eye.toVector());
        double distance = delta.length();
        if (!Double.isFinite(distance)) return false;
        if (distance < 0.5) return true;

        double rayDistance = targetBlock == null ? Math.max(0.0, distance - 0.15) : distance;
        if (rayDistance <= 0.05) return true;
        Vector direction = delta.multiply(1.0 / distance);
        Vector advanceBy = direction.clone().multiply(0.05);
        Location from = eye.clone();
        double remaining = rayDistance;

        for (int transparentBlocks = 0; transparentBlocks < 24; transparentBlocks++) {
            RayTraceResult hit = world.rayTraceBlocks(
                    from, direction, remaining, FluidCollisionMode.NEVER, true
            );
            if (hit == null || hit.getHitBlock() == null) return true;

            Block hitBlock = hit.getHitBlock();
            if (targetBlock != null
                    && hitBlock.getX() == targetBlock.getBlockX()
                    && hitBlock.getY() == targetBlock.getBlockY()
                    && hitBlock.getZ() == targetBlock.getBlockZ()) return true;
            if (hitBlock.getType().isOccluding()) return false;

            Vector next = hit.getHitPosition().clone();
            boolean exitedBlock = false;
            for (int advance = 0; advance < 40; advance++) {
                next.add(advanceBy);
                if ((int) Math.floor(next.getX()) != hitBlock.getX()
                        || (int) Math.floor(next.getY()) != hitBlock.getY()
                        || (int) Math.floor(next.getZ()) != hitBlock.getZ()) {
                    exitedBlock = true;
                    break;
                }
            }
            if (!exitedBlock) return false;

            remaining = rayDistance - next.distance(eye.toVector());
            if (remaining <= 0.05) return true;
            from = next.toLocation(world);
        }
        return false;
    }

    private void revealTiles(Player viewer) {
        tileCursor.remove(viewer.getUniqueId());
        Set<Location> set = hiddenTiles.remove(viewer.getUniqueId());
        if (set == null) return;
        for (Location loc : set) restore(viewer, loc);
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

    /** True if ANY of head, chest, or feet has an unobstructed ray from the viewer eye. */
    private static boolean hasAnySightline(World world, Location eye, Player target) {
        if (world == null || eye == null || target == null || !world.equals(eye.getWorld())
                || !world.equals(target.getWorld())) return false;
        Location base = target.getLocation();
        double[] offsets = {1.62, 1.0, 0.25};
        for (double yOff : offsets) {
            Location point = new Location(world, base.getX(), base.getY() + yOff, base.getZ());
            if (hasClearSightline(eye, point, null)) return true;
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

        return !hasClearSightline(eye, center, target.getLocation());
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
        revealTiles(viewer);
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
        hiddenTiles.clear();
        tileCursor.clear();
        tileCache.clear();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uid = event.getPlayer().getUniqueId();
        hiddenMap.remove(uid);
        hiddenMobs.remove(uid);
        decoys.remove(uid);
        hiddenTiles.remove(uid);
        tileCursor.remove(uid);
        for (Set<UUID> set : hiddenMap.values()) set.remove(uid);
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        // Old-world fakes die with the client's world: just forget them.
        hiddenTiles.remove(event.getPlayer().getUniqueId());
        revealAllFor(event.getPlayer());
        decoys.remove(event.getPlayer().getUniqueId());
    }
}
