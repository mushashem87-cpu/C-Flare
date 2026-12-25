package ac.grim.grimac.platform.bukkit.ban;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.manager.ban.BanAnimationService;
import ac.grim.grimac.platform.api.Platform;
import ac.grim.grimac.platform.bukkit.GrimACBukkitLoaderPlugin;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.player.Equipment;
import com.github.retrooper.packetevents.protocol.player.EquipmentSlot;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.TextureProperty;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityAnimation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEquipment;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityHeadLook;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoRemove;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import io.github.retrooper.packetevents.util.SpigotConversionUtil;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 10 high-impact, non-destructive cinematic ban animations (~5.8s / 116 ticks):
 * - Realistic player lift & ground-slam physics before climax
 * - Temporary cracked ground-shell crater (18 tilted BlockDisplay plates matching the real ground block)
 *   that erupts outward on impact, pulses on the strike, and disappears cleanly after the ban (ZERO world edits!)
 * - REAL PacketEvents Player NPC (EntityTypes.PLAYER) with signed CloudFlareiq skin
 *   (no EntityData index 17 for Minecraft 1.21.11 protocol compatibility!)
 * - Custom weapons via reflection setItemModel (cflare:royal_greatsword, cflare:flare_scythe)
 * - ZERO ArmorStands, ZERO armor, ZERO ugly title/chat spam
 */
public final class BukkitBanAnimation implements BanAnimationService, Listener {
    public enum Scene {
        MACE_SMASH,
        SWORD_FALL,
        PORTAL_RIFT,
        VOID_RIFT,
        METEOR_CRASH,
        LIGHTNING_STORM,
        CAGE_TRAP,
        FREEZE_SHATTER,
        SNAP_TRAP,
        YIN_YANG
    }

    private static final int TOTAL_TICKS = 128; // ~6.4 seconds APEX cinematic pacing

    private static final Set<UUID> ACTIVE = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, SessionCleanup> ACTIVE_SESSIONS = new ConcurrentHashMap<>();
    private static final AtomicInteger NEXT_ENTITY_ID = new AtomicInteger(1_850_000_000);
    private static final Random RANDOM = new Random();

    private static final Particle.DustOptions GOLD = new Particle.DustOptions(Color.fromRGB(245, 194, 66), 1.45f);
    private static final Particle.DustOptions CRIMSON = new Particle.DustOptions(Color.fromRGB(205, 22, 46), 1.55f);
    private static final Particle.DustOptions VOID = new Particle.DustOptions(Color.fromRGB(48, 12, 82), 1.6f);
    private static final Particle.DustOptions OBSIDIAN = new Particle.DustOptions(Color.fromRGB(18, 16, 26), 1.5f);
    private static final Particle.DustOptions PURPLE = new Particle.DustOptions(Color.fromRGB(142, 60, 228), 1.5f);
    private static final Particle.DustOptions ICE = new Particle.DustOptions(Color.fromRGB(120, 220, 255), 1.45f);
    private static final Particle.DustOptions WHITE = new Particle.DustOptions(Color.fromRGB(245, 245, 255), 1.4f);

    private static final String DEFAULT_SKIN_VALUE = "ewogICJ0aW1lc3RhbXAiIDogMTc5ODEzNjQzNTYyMCwKICAicHJvZmlsZUlkIiA6ICIyYTYyNjUyZjFlOTY0YTMyYjE0YWRjYjM1NzEwZjdkOSIsCiAgInByb2ZpbGVOYW1lIiA6ICJvazFlX19fIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzQwZGNiNjMzOWNmMTRiODMxYzVhOTU2YWQ5YTA0MGI4MjQ2MjBiZjljOGFiMTFiZWQ5N2EzOTdmYjlkYzNkOGYiCiAgICB9CiAgfQp9";
    private static final String DEFAULT_SKIN_SIGNATURE = "kGCEHpCvW3wtG/9kuymvQ1ZCT4zZLXXjvqROWlJKRpEyGDMPnqO7aIRqJucIuvkoepqT5d6UwTn9uD8VzuA+O/n2m25cDay5ki5L/7UMKAN1XMqMw1sIj83kykIMqBKknpy4iak40zmQwpEBdFGchqn93bj7+TP1QyLnGRe9Fnd5QtpdOmEK0kpgu2cvpX9vjSVwU4mhKDe6r3zPT9mPZAuM9zEGGHvBU9awAgG/hzXwax3fmu13L1XbDpHabbTim9+qGck3x3d6GDUgtQgeS1bOAGj/H2Ol0Ci6Z+Vt0SKceI4rz4nyAZ+5aSlZ2IeCFaQ9MX8KSP5Kd/pIvGJPV4kuyI3N0OXU970nOOlebdhqtZnlho9vesfuZYmTfkwFeBjECty8SV2nVb5CAi0+0mCYbZc12ekss5Ks4/dweTloKbRLEP6ZX1emxm6Yyom4d9BMGhqHjaenav2q2lMQByz665H/knwhA7//StOjTk5tEOEX/gn7UIQsmNP3KApzOehicnHI3KvsC9MpSb1Ee4j072VbUcVBschOUxsOkyOYqeUYGwoUtUX5j8ejLRrr2HlwJxpd/ifpfvFpbv6xxmUE+lKmY/kb/rqpE7mqhhF4XH0eJZZZ1vvpiLWa4lhILgXksayZvArlt4OxFjbFAu32Z+N3YFmn4uOfkWs1N4o=";

    private static final class FakeNpc {
        final int entityId;
        final UUID uuid;
        final List<UUID> viewers;
        FakeNpc(int entityId, UUID uuid, List<UUID> viewers) {
            this.entityId = entityId; this.uuid = uuid; this.viewers = viewers;
        }
    }

    private static final class Shard {
        final ItemDisplay display;
        final Vector velocity;
        float spin;
        Shard(ItemDisplay display, Vector velocity, float spin) {
            this.display = display; this.velocity = velocity; this.spin = spin;
        }
    }

    private static final class CraterPlate {
        final BlockDisplay display;
        final Location targetLoc;
        final float angle;
        final float tiltRad;
        final float width;
        final float thickness;
        final float depth;
        CraterPlate(BlockDisplay display, Location targetLoc, float angle, float tiltRad,
                    float width, float thickness, float depth) {
            this.display = display;
            this.targetLoc = targetLoc;
            this.angle = angle;
            this.tiltRad = tiltRad;
            this.width = width;
            this.thickness = thickness;
            this.depth = depth;
        }
    }

    private static final class SessionCleanup {
        BukkitTask task;
        FakeNpc npc;
        final List<Entity> entities = new ArrayList<>();
        void add(Entity e) { if (e != null) entities.add(e); }
        void cleanup() {
            if (task != null && !task.isCancelled()) task.cancel();
            if (npc != null) destroyNpc(npc);
            for (Entity e : entities) {
                if (e != null && !e.isDead()) e.remove();
            }
            entities.clear();
        }
    }

    @Override
    public boolean playAndKick(@NotNull UUID targetUuid, @NotNull String banScreen, @NotNull String reason, @NotNull String banId) {
        if (GrimAPI.INSTANCE.getPlatform() == Platform.FOLIA) return false;
        var config = GrimAPI.INSTANCE.getConfigManager().getConfig();
        if (!config.getBooleanElse("ban-animation.enabled", true)) return false;
        Player target = Bukkit.getPlayer(targetUuid);
        if (target == null || !target.isOnline()) return false;
        if (!ACTIVE.add(targetUuid)) return true;

        String ownerName = config.getStringElse("ban-animation.owner-name", "CloudFlareiq");
        Scene scene = chooseScene(config.getStringElse("ban-animation.mode", "random"),
                config.getStringListElse("ban-animation.allowed-animations", defaultScenes()));
        Bukkit.getScheduler().runTask(GrimACBukkitLoaderPlugin.LOADER, () -> {
            if (!target.isOnline()) { ACTIVE.remove(targetUuid); return; }
            startScene(target, ownerName, scene, banScreen, true);
        });
        return true;
    }

    /** Preview any of the 10 scenes without banning: /cflare animation preview <scene|random> */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPreviewCommand(PlayerCommandPreprocessEvent event) {
        String[] args = event.getMessage().trim().split("\\s+");
        if (args.length != 4 || !args[0].equalsIgnoreCase("/cflare")
                || !args[1].equalsIgnoreCase("animation") || !args[2].equalsIgnoreCase("preview")) return;
        Player viewer = event.getPlayer();
        if (!viewer.isOp() && !viewer.hasPermission("cflare.ban")) return;
        event.setCancelled(true);
        Scene scene;
        if (args[3].equalsIgnoreCase("random")) {
            scene = Scene.values()[RANDOM.nextInt(Scene.values().length)];
        } else {
            try {
                scene = Scene.valueOf(args[3].toUpperCase(Locale.ROOT).replace('-', '_'));
            } catch (IllegalArgumentException ex) {
                viewer.sendMessage("\u00A7cScenes: mace-smash, sword-fall, portal-rift, void-rift, meteor-crash, lightning-storm, cage-trap, freeze-shatter, snap-trap, yin-yang, random");
                return;
            }
        }
        if (!ACTIVE.add(viewer.getUniqueId())) return;
        String owner = GrimAPI.INSTANCE.getConfigManager().getConfig().getStringElse("ban-animation.owner-name", "CloudFlareiq");
        startScene(viewer, owner, scene, "", false);
    }

    private void startScene(Player target, String ownerName, Scene scene, String banScreen, boolean kickAfter) {
        UUID uuid = target.getUniqueId();
        World world = target.getWorld();
        Location base = target.getLocation().clone();
        Location origin = new Location(world, base.getBlockX() + 0.5, base.getY(), base.getBlockZ() + 0.5, base.getYaw(), 0.0f);

        BlockData groundData = resolveGroundBlock(world, origin);
        Vector forward = origin.getDirection().setY(0).normalize();
        if (forward.lengthSquared() < 0.01) forward = new Vector(0, 0, 1);
        final Vector dir = forward.clone();
        final Vector right = new Vector(-dir.getZ(), 0, dir.getX()).normalize();

        Location portal = origin.clone().add(dir.clone().multiply(3.8));
        portal.setYaw(origin.getYaw() + 180.0f);

        target.setVelocity(new Vector(0, 0, 0));
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, TOTAL_TICKS + 40, 9, false, false, false));

        SessionCleanup session = new SessionCleanup();
        ACTIVE_SESSIONS.put(uuid, session);
        List<Player> viewers = collectViewers(world, origin);

        // Zero titles, zero chat spam, zero nametag clutter — pure visual & audio power.
        BukkitTask task = new BukkitRunnable() {
            private int tick;
            private ItemDisplay fallingProp;
            private BlockDisplay meteorProp;
            private final List<BlockDisplay> props = new ArrayList<>();
            private final List<Shard> shards = new ArrayList<>();
            private final List<CraterPlate> crater = new ArrayList<>();
            private boolean craterSpawned;
            private boolean finished;

            private void triggerCrater(double power, BlockData dataOverride) {
                if (!craterSpawned) {
                    craterSpawned = true;
                    BlockData useData = dataOverride != null ? dataOverride : groundData;
                    spawnCrater(world, origin, useData, crater, session);
                    groundCrackParticles(world, origin, useData, 36, power);
                } else {
                    pulseCrater(crater, (float) power);
                    groundCrackParticles(world, origin, dataOverride != null ? dataOverride : groundData, 24, power);
                }
            }

            @Override
            public void run() {
                if (finished) { cancel(); return; }
                if (!target.isOnline() || !target.getWorld().equals(world)) {
                    finish(uuid, banScreen, false); finished = true; cancel(); return;
                }

                // Animate active flying shards (gravity + spin)
                updateShards(shards);

                switch (scene) {
                    case MACE_SMASH -> {
                        // Grounded dread: player looks straight up as a colossal vertical Mace plunges down on them!
                        if (tick < 56) {
                            lockPlayer(target, origin, origin.getYaw(), -68f);
                            if (tick % 4 == 0) ring(world, origin.clone().add(0, 0.08, 0), tick, 1.85, GOLD, CRIMSON, 18);
                        } else if (tick <= 65) {
                            double fade = 1.0 - (tick - 56) / 10.0;
                            lockPlayer(target, origin.clone().add(Math.sin(tick * 2.5) * 0.04 * fade, 0, Math.cos(tick * 2.1) * 0.04 * fade), origin.getYaw(), 42f);
                        } else if (tick % 2 == 0) {
                            lockPlayer(target, origin, origin.getYaw(), 30f);
                        }
                        if (tick == 8) {
                            fallingProp = spawnVerticalWeaponDisplay(world, origin.clone().add(0, 17.0, 0), new ItemStack(Material.MACE), 4.2f, 225f);
                            session.add(fallingProp);
                            world.playSound(origin, Sound.BLOCK_END_PORTAL_SPAWN, 0.85f, 0.7f);
                        }
                        if (fallingProp != null && tick >= 9 && tick <= 55) {
                            double t = (tick - 9) / 46.0;
                            double y = 17.0 * (1.0 - t * t * t);
                            Location loc = origin.clone().add(0, Math.max(1.2, y), 0);
                            fallingProp.teleport(loc);
                            world.spawnParticle(Particle.CLOUD, loc, 5, 0.35, 0.25, 0.35, 0.02);
                            world.spawnParticle(Particle.DUST, loc, 4, 0.25, 0.35, 0.25, 0, GOLD);
                            if (tick % 5 == 0) world.playSound(loc, Sound.ENTITY_PHANTOM_FLAP, 0.7f, 0.45f);
                        }
                        if (tick == 56) {
                            triggerCrater(1.55, null);
                            impactShockwave(world, origin, GOLD, CRIMSON, 4.2);
                            world.playSound(origin, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 2.0f, 0.65f);
                            world.playSound(origin, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 0.68f);
                            spawnShardBurst(world, origin.clone().add(0, 0.8, 0), Material.BONE, 24, 0.68f, shards, session);
                        }
                        if (tick > 56 && tick % 6 == 0) {
                            ring(world, origin.clone().add(0, 0.12, 0), tick, 2.9, GOLD, CRIMSON, 20);
                        }
                    }

                    case SWORD_FALL -> {
                        // Grounded execution: giant Royal Greatsword hangs above then plunges vertically blade-tip DOWN!
                        if (tick < 50) {
                            lockPlayer(target, origin, origin.getYaw(), -72f);
                            if (tick % 4 == 0) ring(world, origin.clone().add(0, 0.1, 0), tick, 2.0, CRIMSON, GOLD, 20);
                        } else if (tick <= 60) {
                            double fade = 1.0 - (tick - 50) / 11.0;
                            lockPlayer(target, origin.clone().add(Math.sin(tick * 2.4) * 0.035 * fade, 0, Math.cos(tick * 2.0) * 0.035 * fade), origin.getYaw(), 36f);
                        } else if (tick % 2 == 0) {
                            lockPlayer(target, origin, origin.getYaw(), 28f);
                        }
                        if (tick == 6) {
                            fallingProp = spawnVerticalWeaponDisplay(world, origin.clone().add(0, 18.0, 0), customWeapon("royal_greatsword"), 5.0f, 225f);
                            session.add(fallingProp);
                            world.playSound(origin, Sound.ITEM_TRIDENT_THROW, 1.25f, 0.42f);
                        }
                        if (fallingProp != null && tick >= 7 && tick <= 49) {
                            double t = (tick - 7) / 42.0;
                            double y = 18.0 * (1.0 - t * t * t);
                            Location loc = origin.clone().add(0, Math.max(1.5, y), 0);
                            fallingProp.teleport(loc);
                            world.spawnParticle(Particle.DUST, loc, 6, 0.25, 0.5, 0.25, 0, GOLD);
                            world.spawnParticle(Particle.DUST, loc, 5, 0.2, 0.4, 0.2, 0, CRIMSON);
                        }
                        if (tick == 50) {
                            triggerCrater(1.55, null);
                            impactShockwave(world, origin, CRIMSON, GOLD, 4.3);
                            world.strikeLightningEffect(origin);
                            world.playSound(origin, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.9f, 0.52f);
                            world.playSound(origin, Sound.BLOCK_ANVIL_LAND, 1.7f, 0.52f);
                            spawnShardBurst(world, origin.clone().add(0, 0.9, 0), Material.AMETHYST_SHARD, 22, 0.58f, shards, session);
                        }
                        if (tick > 50 && tick % 5 == 0) {
                            world.spawnParticle(Particle.DUST, origin.clone().add(0, 1.6, 0), 8, 0.45, 0.9, 0.45, 0, GOLD);
                            world.spawnParticle(Particle.END_ROD, origin.clone().add(0, 1.3, 0), 2, 0.3, 0.6, 0.3, 0.02);
                        }
                    }

                    case PORTAL_RIFT -> {
                        applyPlayerSlam(target, origin, tick, 4, 18, 22, 32, 2.5, -30f, 18f);
                        if (tick == 32) {
                            triggerCrater(1.15, null);
                            world.playSound(origin, Sound.ENTITY_PLAYER_BIG_FALL, 1.4f, 0.65f);
                            world.playSound(origin, Sound.BLOCK_STONE_BREAK, 1.6f, 0.5f);
                        }
                        if (tick >= 2 && tick <= 106) {
                            verticalPortalRing(world, portal.clone().add(0, 1.2, 0), tick, 1.55, GOLD, VOID, 24);
                            world.spawnParticle(Particle.REVERSE_PORTAL, portal.clone().add(0, 1.15, 0), 9, 0.38, 0.9, 0.38, 0.08);
                        }
                        if (tick == 24) {
                            session.npc = spawnOwnerNpc(viewers, ownerName, portal, "royal_greatsword");
                            world.playSound(portal, Sound.ENTITY_WITHER_SPAWN, 0.85f, 0.85f);
                        }
                        if (session.npc != null && tick >= 25 && tick <= 62) {
                            double p = 1.0 - Math.pow(1.0 - (tick - 25) / 37.0, 2.2);
                            Location step = origin.clone().add(dir.clone().multiply(3.8 - p * 2.65));
                            moveNpc(session.npc, step.getX(), step.getY(), step.getZ(), origin.getYaw() + 180f, 0f);
                            if (tick % 2 == 0) world.spawnParticle(Particle.DUST, step.clone().add(0, 1.0, 0), 4, 0.22, 0.45, 0.22, 0, GOLD);
                        }
                        if (tick == 74) {
                            if (session.npc != null) swingNpc(session.npc);
                            triggerCrater(1.45, null);
                            impactShockwave(world, origin, CRIMSON, GOLD, 3.6);
                            energyArc(world, origin.clone().add(0, 1.15, 0), dir, right, 0, CRIMSON);
                            world.strikeLightningEffect(origin);
                            world.playSound(origin, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.8f, 0.5f);
                            spawnShardBurst(world, origin.clone().add(0, 1.0, 0), Material.REDSTONE, 18, 0.48f, shards, session);
                        }
                        if (tick >= 75 && tick <= 86) {
                            energyArc(world, origin.clone().add(0, 1.15, 0), dir, right, tick - 74, CRIMSON);
                        }
                    }

                    case VOID_RIFT -> {
                        ring(world, origin.clone().add(0, 0.1, 0), tick, 2.1, PURPLE, OBSIDIAN, 24);
                        if (tick == 10) {
                            session.npc = spawnOwnerNpc(viewers, ownerName, portal, "flare_scythe");
                            world.playSound(origin, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 1.0f, 0.5f);
                        }
                        if (tick >= 12 && tick <= 56) {
                            double p = (tick - 12) / 44.0;
                            Location lift = origin.clone().add(0, Math.sin(p * Math.PI * 0.5) * 3.1, 0);
                            lockPlayer(target, lift, origin.getYaw(), -25f);
                            world.spawnParticle(Particle.REVERSE_PORTAL, lift, 6, 0.45, 0.4, 0.45, 0.06);
                        } else if (tick >= 57 && tick <= 68) {
                            // Suspend menacingly at peak
                            Location peak = origin.clone().add(0, 3.1, 0);
                            lockPlayer(target, peak, origin.getYaw(), 10f);
                        } else if (tick >= 69 && tick <= 78) {
                            // Slam straight down into the earth!
                            double t = (tick - 69) / 9.0;
                            Location drop = origin.clone().add(0, 3.1 * (1.0 - t * t), 0);
                            lockPlayer(target, drop, origin.getYaw(), 45f);
                        } else {
                            lockPlayer(target, origin, origin.getYaw(), 25f);
                        }
                        if (session.npc != null && tick >= 14 && tick <= 58) {
                            double p = (tick - 14) / 44.0;
                            Location step = origin.clone().add(dir.clone().multiply(3.8 - p * 2.5)).add(0, Math.sin(p * Math.PI * 0.5) * 1.9, 0);
                            moveNpc(session.npc, step.getX(), step.getY(), step.getZ(), origin.getYaw() + 180f, 0f);
                        }
                        if (tick == 68) {
                            if (session.npc != null) swingNpc(session.npc);
                            energyArc(world, origin.clone().add(0, 2.8, 0), dir, right, 0, PURPLE);
                            world.playSound(origin, Sound.ENTITY_WARDEN_SONIC_BOOM, 1.3f, 0.78f);
                        }
                        if (tick == 78) {
                            triggerCrater(1.55, null);
                            impactShockwave(world, origin, PURPLE, GOLD, 4.1);
                            world.playSound(origin, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 0.6f);
                            world.playSound(origin, Sound.BLOCK_STONE_BREAK, 1.6f, 0.45f);
                            spawnShardBurst(world, origin.clone().add(0, 1.0, 0), Material.AMETHYST_SHARD, 22, 0.52f, shards, session);
                        }
                    }

                    case METEOR_CRASH -> {
                        applyPlayerSlam(target, origin, tick, 2, 16, 20, 28, 2.4, -45f, 35f);
                        if (tick == 28) {
                            triggerCrater(0.95, null);
                            world.playSound(origin, Sound.BLOCK_STONE_BREAK, 1.3f, 0.6f);
                        }
                        if (tick == 12) {
                            meteorProp = spawnBlockDisplay(world, origin.clone().add(7, 20, 7), Material.MAGMA_BLOCK.createBlockData(), 2.5f);
                            session.add(meteorProp);
                            world.playSound(origin, Sound.ENTITY_BLAZE_SHOOT, 1.3f, 0.45f);
                        }
                        if (meteorProp != null && tick >= 13 && tick <= 56) {
                            double t = (tick - 13) / 43.0;
                            Location loc = origin.clone().add(7 * (1 - t), 20 * (1 - t * t), 7 * (1 - t));
                            meteorProp.teleport(loc);
                            world.spawnParticle(Particle.FLAME, loc, 14, 0.65, 0.65, 0.65, 0.05);
                            world.spawnParticle(Particle.LAVA, loc, 4, 0.4, 0.4, 0.4, 0);
                        }
                        if (tick == 57) {
                            if (meteorProp != null) meteorProp.remove();
                            triggerCrater(1.6, Material.MAGMA_BLOCK.createBlockData());
                            world.spawnParticle(Particle.EXPLOSION_EMITTER, origin, 2, 0.3, 0.3, 0.3, 0);
                            impactShockwave(world, origin, CRIMSON, GOLD, 4.5);
                            world.playSound(origin, Sound.ENTITY_GENERIC_EXPLODE, 2.0f, 0.5f);
                            spawnShardBurst(world, origin.clone().add(0, 0.6, 0), Material.MAGMA_BLOCK, 20, 0.44f, shards, session);
                        }
                        if (tick > 57 && tick % 5 == 0) {
                            world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, origin.clone().add(0, 0.3, 0), 6, 1.2, 0.3, 1.2, 0.02);
                            world.spawnParticle(Particle.FLAME, origin.clone().add(0, 0.4, 0), 5, 1.0, 0.2, 1.0, 0.02);
                        }
                    }

                    case LIGHTNING_STORM -> {
                        applyPlayerSlam(target, origin, tick, 4, 18, 22, 30, 2.3, -25f, 30f);
                        if (tick == 30) triggerCrater(1.0, null);
                        if (tick >= 8 && tick <= 78 && tick % 7 == 0) {
                            int wave = tick / 7;
                            double r = Math.max(0.45, 4.2 - wave * 0.36);
                            for (int i = 0; i < 3; i++) {
                                double a = tick * 0.7 + i * (Math.PI * 2 / 3.0);
                                Location s = origin.clone().add(Math.cos(a) * r, 0, Math.sin(a) * r);
                                world.strikeLightningEffect(s);
                                world.spawnParticle(Particle.ELECTRIC_SPARK, s.clone().add(0, 1, 0), 18, 0.4, 1.0, 0.4, 0.12);
                            }
                        }
                        if (tick == 82) {
                            triggerCrater(1.5, null);
                            world.strikeLightningEffect(origin);
                            impactShockwave(world, origin, WHITE, GOLD, 4.2);
                            world.playSound(origin, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 2.0f, 0.65f);
                            spawnShardBurst(world, origin.clone().add(0, 1.0, 0), Material.QUARTZ, 20, 0.42f, shards, session);
                        }
                    }

                    case CAGE_TRAP -> {
                        // REAL 3D enclosed prison cage: 4 obsidian corner pillars + full-height iron bars + roof cap!
                        if (tick % 2 == 0) lockPlayer(target, origin, origin.getYaw(), tick < 42 ? -25f : 12f);
                        if (tick == 6) {
                            BlockData iron = Material.IRON_BARS.createBlockData();
                            BlockData obs = Material.OBSIDIAN.createBlockData();
                            int[] coords = {-1, 0, 1};
                            // 3-block-tall walls around player
                            for (int ly = 0; ly < 3; ly++) {
                                for (int dx : coords) {
                                    for (int dz : coords) {
                                        if (dx == 0 && dz == 0) continue;
                                        boolean corner = (dx != 0 && dz != 0);
                                        BlockData mat = corner ? obs : iron;
                                        float sc = corner ? 0.52f : 0.92f;
                                        BlockDisplay b = spawnBlockDisplay(world, origin.clone().add(dx * 1.15, ly * 0.96 + 9.5, dz * 1.15), mat, sc);
                                        props.add(b); session.add(b);
                                    }
                                }
                            }
                            // Solid roof cap sealing the cell
                            BlockDisplay roof = spawnBlockDisplay(world, origin.clone().add(0, 2.88 + 9.5, 0), obs, 2.15f);
                            props.add(roof); session.add(roof);
                            world.playSound(origin, Sound.BLOCK_IRON_DOOR_CLOSE, 1.4f, 0.48f);
                        }
                        if (tick >= 7 && tick <= 36) {
                            double t = (tick - 7) / 29.0;
                            double dropY = 9.5 * (1.0 - t * t);
                            int[] coords = {-1, 0, 1};
                            int idx = 0;
                            for (int ly = 0; ly < 3; ly++) {
                                for (int dx : coords) {
                                    for (int dz : coords) {
                                        if (dx == 0 && dz == 0) continue;
                                        if (idx < props.size()) props.get(idx).teleport(origin.clone().add(dx * 1.15, ly * 0.96 + dropY, dz * 1.15));
                                        idx++;
                                    }
                                }
                            }
                            if (idx < props.size()) props.get(idx).teleport(origin.clone().add(0, 2.88 + dropY, 0));
                        }
                        if (tick == 37) {
                            world.playSound(origin, Sound.BLOCK_ANVIL_LAND, 1.9f, 0.52f);
                            impactShockwave(world, origin, CRIMSON, OBSIDIAN, 3.0);
                            triggerCrater(1.3, null);
                        }
                        if (tick >= 38 && tick < 84 && tick % 4 == 0) {
                            ring(world, origin.clone().add(0, 1.35, 0), tick, 1.65, CRIMSON, GOLD, 16);
                        }
                        if (tick == 84) {
                            world.playSound(origin, Sound.ENTITY_GENERIC_EXPLODE, 1.6f, 0.7f);
                            impactShockwave(world, origin, GOLD, CRIMSON, 4.0);
                            triggerCrater(1.5, null);
                            for (BlockDisplay b : props) b.remove();
                            props.clear();
                            spawnShardBurst(world, origin.clone().add(0, 1.2, 0), Material.IRON_INGOT, 24, 0.45f, shards, session);
                        }
                    }

                    case FREEZE_SHATTER -> {
                        applyPlayerSlam(target, origin, tick, 2, 12, 15, 22, 1.9, -15f, 20f);
                        if (tick == 22) {
                            triggerCrater(1.05, Material.BLUE_ICE.createBlockData());
                            world.playSound(origin, Sound.BLOCK_GLASS_PLACE, 1.5f, 0.55f);
                        }
                        if (tick == 24) {
                            BlockData ice = Material.BLUE_ICE.createBlockData();
                            for (int y = 0; y < 3; y++) {
                                BlockDisplay b = spawnBlockDisplay(world, origin.clone().add(0.0, y * 0.92, 0.0), ice, 1.32f);
                                props.add(b); session.add(b);
                            }
                            world.playSound(origin, Sound.ENTITY_PLAYER_HURT_FREEZE, 1.4f, 0.7f);
                        }
                        if (tick >= 26 && tick <= 74 && tick % 3 == 0) {
                            world.spawnParticle(Particle.DUST, origin.clone().add(0, 1.2, 0), 10, 0.75, 0.95, 0.75, 0, ICE);
                        }
                        if (tick == 76) {
                            for (BlockDisplay b : props) b.remove();
                            props.clear();
                            triggerCrater(1.5, Material.BLUE_ICE.createBlockData());
                            world.playSound(origin, Sound.BLOCK_GLASS_BREAK, 2.0f, 0.7f);
                            impactShockwave(world, origin, ICE, WHITE, 3.8);
                            spawnShardBurst(world, origin.clone().add(0, 1.1, 0), Material.PACKED_ICE, 24, 0.46f, shards, session);
                        }
                    }

                    case SNAP_TRAP -> {
                        applyPlayerSlam(target, origin, tick, 2, 14, 18, 26, 2.3, -25f, 28f);
                        if (tick == 26) {
                            triggerCrater(1.1, null);
                            world.playSound(origin, Sound.BLOCK_STONE_BREAK, 1.4f, 0.55f);
                        }
                        if (tick == 30) {
                            BlockData obs = Material.NETHERITE_BLOCK.createBlockData();
                            BlockDisplay left = spawnBlockDisplay(world, origin.clone().add(right.clone().multiply(-4.2)).add(0, 0.4, 0), obs, 1.9f);
                            BlockDisplay rt = spawnBlockDisplay(world, origin.clone().add(right.clone().multiply(4.2)).add(0, 0.4, 0), obs, 1.9f);
                            props.add(left); props.add(rt); session.add(left); session.add(rt);
                            world.playSound(origin, Sound.ENTITY_EVOKER_PREPARE_ATTACK, 1.3f, 0.55f);
                        }
                        if (props.size() == 2 && tick >= 44 && tick <= 66) {
                            double t = (tick - 44) / 22.0;
                            double d = 4.2 * (1.0 - t * t);
                            props.get(0).teleport(origin.clone().add(right.clone().multiply(-Math.max(0.55, d))).add(0, 0.4, 0));
                            props.get(1).teleport(origin.clone().add(right.clone().multiply(Math.max(0.55, d))).add(0, 0.4, 0));
                        }
                        if (tick == 67) {
                            triggerCrater(1.5, null);
                            world.playSound(origin, Sound.BLOCK_ANVIL_LAND, 2.0f, 0.48f);
                            world.playSound(origin, Sound.ENTITY_GENERIC_EXPLODE, 1.4f, 0.65f);
                            impactShockwave(world, origin, CRIMSON, GOLD, 3.8);
                            spawnShardBurst(world, origin.clone().add(0, 1.0, 0), Material.GOLD_NUGGET, 20, 0.45f, shards, session);
                        }
                    }

                    case YIN_YANG -> {
                        applyPlayerSlam(target, origin, tick, 4, 20, 24, 34, 2.5, -20f, 25f);
                        if (tick == 34) triggerCrater(1.05, null);
                        double radius = Math.max(0.45, 3.2 - tick * 0.035);
                        double a = tick * 0.25;
                        Location p1 = origin.clone().add(Math.cos(a) * radius, 0.3 + Math.sin(a * 2) * 0.65, Math.sin(a) * radius);
                        Location p2 = origin.clone().add(-Math.cos(a) * radius, 0.3 - Math.sin(a * 2) * 0.65, -Math.sin(a) * radius);
                        world.spawnParticle(Particle.DUST, p1, 6, 0.1, 0.1, 0.1, 0, WHITE);
                        world.spawnParticle(Particle.DUST, p2, 6, 0.1, 0.1, 0.1, 0, OBSIDIAN);
                        world.spawnParticle(Particle.END_ROD, p1, 1, 0, 0, 0, 0);
                        world.spawnParticle(Particle.SMOKE, p2, 2, 0.05, 0.05, 0.05, 0.01);
                        if (tick == 78) {
                            triggerCrater(1.5, null);
                            impactShockwave(world, origin, WHITE, GOLD, 4.2);
                            world.strikeLightningEffect(origin);
                            world.playSound(origin, Sound.BLOCK_BEACON_POWER_SELECT, 1.8f, 0.5f);
                            spawnShardBurst(world, origin.clone().add(0, 1.0, 0), Material.BONE, 18, 0.55f, shards, session);
                        }
                    }
                }

                if (tick >= TOTAL_TICKS) {
                    finish(uuid, banScreen, kickAfter);
                    finished = true;
                    cancel();
                    return;
                }
                tick++;
            }
        }.runTaskTimer(GrimACBukkitLoaderPlugin.LOADER, 0L, 1L);
        session.task = task;
    }

    /** Realistic lift -> brief hang-time -> fast slam down to ground. */
    private static void applyPlayerSlam(Player target, Location origin, int tick,
                                        int liftStart, int liftEnd, int hangEnd, int slamEnd,
                                        double height, float liftPitch, float slamPitch) {
        if (tick < liftStart) {
            lockPlayer(target, origin, origin.getYaw(), 0f);
        } else if (tick <= liftEnd) {
            double p = (tick - liftStart) / (double) Math.max(1, liftEnd - liftStart);
            double ease = 1.0 - Math.pow(1.0 - p, 2.2);
            float yaw = origin.getYaw() + (float) (Math.sin(p * Math.PI) * 3.0);
            lockPlayer(target, origin.clone().add(0, height * ease, 0), yaw, liftPitch);
        } else if (tick <= hangEnd) {
            float yaw = origin.getYaw() + (float) Math.sin((tick - liftEnd) * 0.42) * 1.1f;
            Location peak = origin.clone().add(0, height, 0);
            lockPlayer(target, peak, yaw, liftPitch * 0.4f);
            double a = tick * 0.65;
            Location orbit = peak.clone().add(Math.cos(a) * 1.15, 0.25, Math.sin(a) * 1.15);
            target.getWorld().spawnParticle(Particle.DUST, orbit, 4, 0.06, 0.08, 0.06, 0, GOLD);
            target.getWorld().spawnParticle(Particle.END_ROD, orbit, 1, 0, 0, 0, 0);
        } else if (tick <= slamEnd) {
            double t = (tick - hangEnd) / (double) Math.max(1, slamEnd - hangEnd);
            double y = height * (1.0 - t * t);
            float yaw = origin.getYaw() + (float) (Math.sin(t * Math.PI) * 5.0);
            float pitch = slamPitch + (float) (Math.sin(t * Math.PI) * 4.0);
            lockPlayer(target, origin.clone().add(0, Math.max(0.0, y), 0), yaw, pitch);
        } else {
            // A short, damped impact recoil sells the landing without ever releasing control.
            // The player is then held exactly at the crater centre for the remaining climax.
            int recoilTick = tick - slamEnd;
            if (recoilTick <= 8) {
                double fade = 1.0 - recoilTick / 9.0;
                double shakeX = Math.sin(recoilTick * 2.35) * 0.028 * fade;
                double shakeZ = Math.cos(recoilTick * 1.85) * 0.022 * fade;
                float yaw = origin.getYaw() + (float) (Math.sin(recoilTick * 1.7) * 1.6 * fade);
                float pitch = (float) (slamPitch * fade + 5.0 * Math.sin(recoilTick * 1.3) * fade);
                lockPlayer(target, origin.clone().add(shakeX, 0, shakeZ), yaw, pitch);
            } else {
                lockPlayer(target, origin, origin.getYaw(), 0f);
            }
        }
    }

    private static void lockPlayer(Player target, Location loc, float yaw, float pitch) {
        Location copy = loc.clone();
        copy.setYaw(yaw);
        copy.setPitch(pitch);
        target.teleport(copy);
        target.setVelocity(new Vector(0, 0, 0));
    }

    private static BlockData resolveGroundBlock(World world, Location origin) {
        Block below = world.getBlockAt(origin.getBlockX(), origin.getBlockY() - 1, origin.getBlockZ());
        if (below.getType().isSolid() && !below.isLiquid()) {
            return below.getBlockData();
        }
        Block twoBelow = world.getBlockAt(origin.getBlockX(), origin.getBlockY() - 2, origin.getBlockZ());
        if (twoBelow.getType().isSolid() && !twoBelow.isLiquid()) {
            return twoBelow.getBlockData();
        }
        return Material.STONE.createBlockData();
    }

    /** Spawns 18 temporary cracked ground-shell plates in two radial rings — zero world block edits. */
    private static void spawnCrater(World world, Location origin, BlockData data,
                                    List<CraterPlate> plates, SessionCleanup session) {
        int[] counts = {10, 12};
        double[] radii = {1.30, 2.58};
        float[] tilts = {32f, 20f};
        float[] widths = {0.92f, 1.08f};
        float[] thicknesses = {0.22f, 0.18f};
        float[] depths = {0.82f, 0.96f};
        for (int r = 0; r < counts.length; r++) {
            int n = counts[r];
            for (int i = 0; i < n; i++) {
                float angle = (float) (Math.PI * 2.0 * i / n + r * 0.25 + (RANDOM.nextDouble() - 0.5) * 0.16);
                double rad = radii[r] + (RANDOM.nextDouble() - 0.5) * 0.2;
                float tiltRad = (float) Math.toRadians(tilts[r] + (RANDOM.nextFloat() - 0.5f) * 14f);
                float yOffset = r == 0 ? 0.08f : -0.02f;
                Location start = origin.clone().add(Math.cos(angle) * rad, -0.55, Math.sin(angle) * rad);
                Location target = origin.clone().add(Math.cos(angle) * rad, yOffset, Math.sin(angle) * rad);
                float w = widths[r];
                float th = thicknesses[r];
                float d = depths[r];

                BlockDisplay bd = world.spawn(start, BlockDisplay.class, disp -> {
                    disp.setBlock(data);
                    disp.setBrightness(new Display.Brightness(15, 15));
                    disp.setTeleportDuration(3);
                    disp.setInterpolationDuration(4);
                    disp.setInterpolationDelay(0);
                    disp.setTransformation(plateTransform(angle, tiltRad * 0.2f, w, th, d));
                });
                bd.teleport(target);
                bd.setTransformation(plateTransform(angle, tiltRad, w, th, d));
                plates.add(new CraterPlate(bd, target, angle, tiltRad, w, th, d));
                session.add(bd);
            }
        }
    }

    /** Secondary shockwave pulse making the cracked shell plates jump slightly outward. */
    private static void pulseCrater(List<CraterPlate> plates, float boost) {
        for (CraterPlate p : plates) {
            if (p.display.isDead()) continue;
            p.display.setInterpolationDuration(3);
            p.display.setInterpolationDelay(0);
            Location popped = p.targetLoc.clone().add(0, 0.18 * boost, 0);
            p.display.teleport(popped);
            p.display.setTransformation(plateTransform(p.angle, Math.min(1.1f, p.tiltRad * 1.25f), p.width, p.thickness, p.depth));
        }
    }

    private static Transformation plateTransform(float yawAngle, float tiltOutRad, float w, float th, float d) {
        AxisAngle4f yaw = new AxisAngle4f(-yawAngle, 0f, 1f, 0f);
        AxisAngle4f tilt = new AxisAngle4f(-tiltOutRad, 1f, 0f, 0f);
        return new Transformation(
                new Vector3f(-w * 0.5f, 0f, -d * 0.5f),
                yaw,
                new Vector3f(w, th, d),
                tilt
        );
    }

    private static void groundCrackParticles(World world, Location origin, BlockData data, int count, double power) {
        Location low = origin.clone().add(0, 0.15, 0);
        world.spawnParticle(Particle.BLOCK, low, count, 1.4 * power, 0.25, 1.4 * power, 0.18, data);
        world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, low, (int) (10 * power), 1.3, 0.15, 1.3, 0.03);
        world.spawnParticle(Particle.END_ROD, low, Math.max(4, (int) (count * 0.22)), 1.15 * power, 0.12, 1.15 * power, 0.025);
    }

    private static ItemDisplay spawnVerticalWeaponDisplay(World world, Location loc, ItemStack stack, float scale, float zRotDeg) {
        return world.spawn(loc, ItemDisplay.class, d -> {
            d.setItemStack(stack);
            d.setBillboard(Display.Billboard.VERTICAL);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTeleportDuration(2);
            d.setInterpolationDuration(2);
            d.setInterpolationDelay(0);
            d.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new AxisAngle4f((float) Math.toRadians(zRotDeg), 0f, 0f, 1f),
                    new Vector3f(scale, scale, scale),
                    new AxisAngle4f(0f, 0f, 0f, 1f)
            ));
        });
    }

    private static ItemDisplay spawnItemDisplay(World world, Location loc, ItemStack stack, float scale, float zRotDeg) {
        return world.spawn(loc, ItemDisplay.class, d -> {
            d.setItemStack(stack);
            d.setBillboard(Display.Billboard.FIXED);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTeleportDuration(2);
            d.setInterpolationDuration(2);
            d.setInterpolationDelay(0);
            d.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new AxisAngle4f((float) Math.toRadians(zRotDeg), 0f, 0f, 1f),
                    new Vector3f(scale, scale, scale),
                    new AxisAngle4f(0f, 0f, 0f, 1f)
            ));
        });
    }

    private static BlockDisplay spawnBlockDisplay(World world, Location loc, BlockData data, float scale) {
        return world.spawn(loc, BlockDisplay.class, d -> {
            d.setBlock(data);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTeleportDuration(2);
            d.setInterpolationDuration(2);
            d.setInterpolationDelay(0);
            d.setTransformation(new Transformation(
                    new Vector3f(-scale * 0.5f, 0f, -scale * 0.5f),
                    new AxisAngle4f(0f, 0f, 1f, 0f),
                    new Vector3f(scale, scale, scale),
                    new AxisAngle4f(0f, 0f, 1f, 0f)
            ));
        });
    }

    private static void setTransform(Display d, float scale, float angle, float ax, float ay, float az) {
        d.setTransformation(new Transformation(
                new Vector3f(0f, 0f, 0f),
                new AxisAngle4f(angle, ax, ay, az),
                new Vector3f(scale, scale, scale),
                new AxisAngle4f(0f, 0f, 0f, 1f)
        ));
    }

    private static void spawnShardBurst(World world, Location center, Material mat, int count, float scale,
                                        List<Shard> shards, SessionCleanup session) {
        ItemStack stack = new ItemStack(mat);
        for (int i = 0; i < count; i++) {
            double angle = (Math.PI * 2.0 * i / count) + (RANDOM.nextDouble() - 0.5) * 0.4;
            double speed = 0.24 + RANDOM.nextDouble() * 0.36;
            Vector vel = new Vector(Math.cos(angle) * speed, 0.38 + RANDOM.nextDouble() * 0.42, Math.sin(angle) * speed);
            ItemDisplay d = spawnItemDisplay(world, center, stack, scale, RANDOM.nextFloat() * 360f);
            shards.add(new Shard(d, vel, (RANDOM.nextFloat() - 0.5f) * 0.65f));
            session.add(d);
        }
    }

    private static void updateShards(List<Shard> shards) {
        for (Shard s : shards) {
            if (s.display.isDead()) continue;
            s.velocity.setY(s.velocity.getY() - 0.048);
            Location next = s.display.getLocation().add(s.velocity);
            s.display.teleport(next);
            setTransform(s.display, 0.5f, next.getPitch() + s.spin, 1f, 0.4f, 0.2f);
        }
    }

    private static void impactShockwave(World world, Location center, Particle.DustOptions c1, Particle.DustOptions c2, double radius) {
        Location mid = center.clone().add(0, 0.9, 0);
        world.spawnParticle(Particle.FLASH, mid, 1, 0, 0, 0, 0, Color.WHITE);
        world.spawnParticle(Particle.EXPLOSION, mid, 1, 0, 0, 0, 0);
        world.spawnParticle(Particle.DUST, mid, 52, 0.95, 0.7, 0.95, 0, c1);
        world.spawnParticle(Particle.DUST, mid, 38, 0.9, 0.6, 0.9, 0, c2);
        world.spawnParticle(Particle.CRIT, mid, 30, 0.85, 0.6, 0.85, 0.25);
        for (int i = 0; i < 36; i++) {
            double a = Math.PI * 2.0 * i / 36.0;
            Location p1 = center.clone().add(Math.cos(a) * radius, 0.16, Math.sin(a) * radius);
            Location p2 = center.clone().add(Math.cos(a) * (radius * 0.58), 0.26, Math.sin(a) * (radius * 0.58));
            world.spawnParticle(Particle.DUST, p1, 2, 0.05, 0.05, 0.05, 0, i % 2 == 0 ? c1 : c2);
            world.spawnParticle(Particle.DUST, p2, 1, 0.03, 0.03, 0.03, 0, i % 2 == 0 ? c2 : c1);
            if (i % 4 == 0) world.spawnParticle(Particle.END_ROD, p1, 1, 0, 0.08, 0, 0.04);
        }
        // APEX expanding outer pressure wave + vertical climax sky pillar
        for (int i = 0; i < 40; i++) {
            double a = Math.PI * 2.0 * i / 40.0;
            Location outer = center.clone().add(Math.cos(a) * (radius * 1.28), 0.12, Math.sin(a) * (radius * 1.28));
            world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, outer, 1, 0.08, 0.06, 0.08, 0.02);
            if (i % 5 == 0) world.spawnParticle(Particle.DUST, outer, 2, 0.04, 0.08, 0.04, 0, c1);
        }
        for (double y = 0.4; y <= 9.2; y += 0.65) {
            Location beam = center.clone().add(0, y, 0);
            world.spawnParticle(Particle.DUST, beam, 3, 0.18, 0.12, 0.18, 0, y < 4.5 ? c1 : c2);
            if (((int) (y * 2)) % 2 == 0) world.spawnParticle(Particle.END_ROD, beam, 1, 0.06, 0.06, 0.06, 0.01);
        }
    }

    private static void verticalPortalRing(World world, Location center, int tick, double radius,
                                           Particle.DustOptions first, Particle.DustOptions second, int count) {
        double rot = tick * 0.16;
        for (int i = 0; i < count; i++) {
            double a = rot + (Math.PI * 2.0 * i / count);
            Location p = center.clone().add(Math.cos(a) * radius * 0.8, Math.sin(a) * radius * 1.15, Math.sin(a) * radius * 0.35);
            world.spawnParticle(Particle.DUST, p, 1, 0.02, 0.02, 0.02, 0, i % 3 == 0 ? second : first);
        }
    }

    private static void ring(World world, Location center, int tick, double radius,
                             Particle.DustOptions first, Particle.DustOptions second, int count) {
        double rot = tick * 0.14;
        for (int i = 0; i < count; i++) {
            double a = rot + (Math.PI * 2.0 * i / count);
            Location p = center.clone().add(Math.cos(a) * radius, 0.06, Math.sin(a) * radius);
            world.spawnParticle(Particle.DUST, p, 1, 0.015, 0.015, 0.015, 0, i % 3 == 0 ? second : first);
        }
    }

    private static void energyArc(World world, Location center, Vector dir, Vector right, int frame, Particle.DustOptions color) {
        double sweep = frame / 12.0;
        double radius = 0.85 + sweep * 1.55;
        for (int i = 0; i < 16; i++) {
            double t = -1.0 + 2.0 * i / 15.0;
            Location p = center.clone()
                    .add(right.clone().multiply(t * radius))
                    .add(0, (1.0 - t * t) * 0.48 - 0.15 + t * 0.38, 0)
                    .add(dir.clone().multiply(0.35 + sweep * 0.65));
            world.spawnParticle(Particle.DUST, p, 2, 0.025, 0.025, 0.025, 0, i % 2 == 0 ? GOLD : color);
            if (i % 3 == 0) world.spawnParticle(Particle.END_ROD, p, 1, 0, 0, 0, 0);
        }
    }

    private static FakeNpc spawnOwnerNpc(List<Player> viewers, String ownerName, Location loc, String weaponKey) {
        if (viewers.isEmpty()) return null;
        try {
            var config = GrimAPI.INSTANCE.getConfigManager().getConfig();
            String value = config.getStringElse("ban-animation.skin-value", DEFAULT_SKIN_VALUE);
            String signature = config.getStringElse("ban-animation.skin-signature", DEFAULT_SKIN_SIGNATURE);

            int entityId = NEXT_ENTITY_ID.getAndIncrement();
            UUID npcUuid = UUID.randomUUID();
            UserProfile profile = new UserProfile(npcUuid, trim(ownerName, 16));
            profile.setTextureProperties(List.of(new TextureProperty("textures", value, signature)));

            WrapperPlayServerPlayerInfoUpdate.PlayerInfo info = new WrapperPlayServerPlayerInfoUpdate.PlayerInfo(
                    profile, false, 0, GameMode.SURVIVAL, null, null);
            WrapperPlayServerPlayerInfoUpdate addInfo = new WrapperPlayServerPlayerInfoUpdate(
                    WrapperPlayServerPlayerInfoUpdate.Action.ADD_PLAYER, info);
            WrapperPlayServerSpawnEntity spawn = new WrapperPlayServerSpawnEntity(
                    entityId, Optional.of(uuidOr(npcUuid)), EntityTypes.PLAYER,
                    new Vector3d(loc.getX(), loc.getY(), loc.getZ()), 0f, loc.getYaw(), loc.getYaw(), 0, Optional.empty());
            // Minecraft 1.21.11 shifted player metadata indices (index 17 is now Float, NOT Byte).
            // Sending only index 0 (entity flags) prevents Network Protocol Error disconnects on 1.21.11.
            List<EntityData<?>> metadata = List.of(
                    new EntityData<>(0, EntityDataTypes.BYTE, (byte) 0x00)
            );
            WrapperPlayServerEntityMetadata metaPacket = new WrapperPlayServerEntityMetadata(entityId, metadata);
            WrapperPlayServerEntityEquipment equip = new WrapperPlayServerEntityEquipment(
                    entityId, List.of(new Equipment(EquipmentSlot.MAIN_HAND, SpigotConversionUtil.fromBukkitItemStack(customWeapon(weaponKey)))));
            WrapperPlayServerEntityHeadLook headLook = new WrapperPlayServerEntityHeadLook(entityId, loc.getYaw());

            List<UUID> viewerIds = new ArrayList<>();
            for (Player viewer : viewers) {
                if (!viewer.isOnline()) continue;
                sendPacket(viewer, addInfo);
                sendPacket(viewer, spawn);
                sendPacket(viewer, metaPacket);
                sendPacket(viewer, equip);
                sendPacket(viewer, headLook);
                viewerIds.add(viewer.getUniqueId());
            }
            return new FakeNpc(entityId, npcUuid, viewerIds);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static UUID uuidOr(UUID id) { return id; }

    private static void moveNpc(FakeNpc npc, double x, double y, double z, float yaw, float pitch) {
        WrapperPlayServerEntityTeleport tp = new WrapperPlayServerEntityTeleport(npc.entityId, new Vector3d(x, y, z), yaw, pitch, true);
        WrapperPlayServerEntityHeadLook head = new WrapperPlayServerEntityHeadLook(npc.entityId, yaw);
        for (UUID viewerId : npc.viewers) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer != null && viewer.isOnline()) { sendPacket(viewer, tp); sendPacket(viewer, head); }
        }
    }

    private static void swingNpc(FakeNpc npc) {
        WrapperPlayServerEntityAnimation swing = new WrapperPlayServerEntityAnimation(
                npc.entityId, WrapperPlayServerEntityAnimation.EntityAnimationType.SWING_MAIN_ARM);
        for (UUID viewerId : npc.viewers) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer != null && viewer.isOnline()) sendPacket(viewer, swing);
        }
    }

    private static void destroyNpc(FakeNpc npc) {
        WrapperPlayServerDestroyEntities destroy = new WrapperPlayServerDestroyEntities(npc.entityId);
        WrapperPlayServerPlayerInfoRemove remove = new WrapperPlayServerPlayerInfoRemove(npc.uuid);
        for (UUID viewerId : npc.viewers) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer != null && viewer.isOnline()) { sendPacket(viewer, destroy); sendPacket(viewer, remove); }
        }
    }

    private static void sendPacket(Player player, PacketWrapper<?> wrapper) {
        Object channel = PacketEvents.getAPI().getProtocolManager().getChannel(player.getUniqueId());
        if (channel != null) PacketEvents.getAPI().getProtocolManager().sendPacketSilently(channel, wrapper);
    }

    private static ItemStack customWeapon(String key) {
        ItemStack item = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            try { meta.getClass().getMethod("setItemModel", NamespacedKey.class).invoke(meta, new NamespacedKey("cflare", key)); } catch (Throwable ignored) { }
            meta.setUnbreakable(true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_UNBREAKABLE);
            item.setItemMeta(meta);
        }
        return item;
    }

    private static List<Player> collectViewers(World world, Location origin) {
        List<Player> out = new ArrayList<>();
        for (Player p : world.getPlayers()) {
            if (p.isOnline() && p.getLocation().distanceSquared(origin) <= 48.0 * 48.0) out.add(p);
        }
        return out;
    }

    private static void finish(UUID uuid, String banScreen, boolean kick) {
        SessionCleanup s = ACTIVE_SESSIONS.remove(uuid);
        if (s != null) s.cleanup();
        ACTIVE.remove(uuid);
        if (kick) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) player.kickPlayer(banScreen);
        }
    }

    public static void restoreAll() {
        for (UUID uuid : Set.copyOf(ACTIVE_SESSIONS.keySet())) {
            SessionCleanup s = ACTIVE_SESSIONS.remove(uuid);
            if (s != null) s.cleanup();
        }
        ACTIVE.clear();
    }

    private static Scene chooseScene(String configured, List<String> allowed) {
        String value = configured == null ? "random" : configured.trim().toLowerCase(Locale.ROOT);
        if (!value.equals("random")) {
            try { return Scene.valueOf(value.toUpperCase(Locale.ROOT).replace('-', '_')); }
            catch (IllegalArgumentException ignored) { }
        }
        List<Scene> choices = new ArrayList<>();
        if (allowed != null) for (String entry : allowed) {
            try { choices.add(Scene.valueOf(entry.trim().toUpperCase(Locale.ROOT).replace('-', '_'))); }
            catch (RuntimeException ignored) { }
        }
        if (choices.isEmpty()) choices = List.of(Scene.values());
        return choices.get(RANDOM.nextInt(choices.size()));
    }

    private static List<String> defaultScenes() {
        return List.of("mace-smash", "sword-fall", "portal-rift", "void-rift", "meteor-crash",
                "lightning-storm", "cage-trap", "freeze-shatter", "snap-trap", "yin-yang");
    }

    private static String trim(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max);
    }
}
