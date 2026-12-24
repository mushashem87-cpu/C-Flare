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
 * 10 high-impact, non-destructive cinematic ban animations inspired by MCPvP Ban Animation & BanAnimations:
 * - REAL PacketEvents Player NPC (EntityTypes.PLAYER) with signed CloudFlareiq skin & outer layers (0x7F)
 * - Giant falling/spinning ItemDisplay weapons (Mace, custom cflare:royal_greatsword, cflare:flare_scythe)
 * - Flying 3D ItemDisplay bone/shard/crystal bursts
 * - Temporary BlockDisplay structures (obsidian cage, ice prison, magma meteor, snap jaws) — ZERO world block edits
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

        Vector forward = origin.getDirection().setY(0).normalize();
        if (forward.lengthSquared() < 0.01) forward = new Vector(0, 0, 1);
        final Vector dir = forward.clone();
        final Vector right = new Vector(-dir.getZ(), 0, dir.getX()).normalize();

        Location portal = origin.clone().add(dir.clone().multiply(3.2));
        portal.setYaw(origin.getYaw() + 180.0f);

        target.setVelocity(new Vector(0, 0, 0));
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 95, 9, false, false, false));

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
            private boolean finished;

            @Override
            public void run() {
                if (finished) { cancel(); return; }
                if (!target.isOnline() || !target.getWorld().equals(world)) {
                    finish(uuid, banScreen, false); finished = true; cancel(); return;
                }

                // Keep target locked in center during playback (unless void-rift lifts them smoothly)
                if (tick < 56 && tick % 2 == 0 && scene != Scene.VOID_RIFT) {
                    Location lock = origin.clone();
                    lock.setYaw(origin.getYaw());
                    lock.setPitch(scene == Scene.MACE_SMASH || scene == Scene.SWORD_FALL || scene == Scene.METEOR_CRASH ? -55f : 0f);
                    target.teleport(lock);
                    target.setVelocity(new Vector(0, 0, 0));
                }

                // Animate active flying shards (gravity + spin)
                updateShards(shards);

                switch (scene) {
                    case MACE_SMASH -> {
                        if (tick == 2) {
                            fallingProp = spawnItemDisplay(world, origin.clone().add(0, 13.0, 0), new ItemStack(Material.MACE), 3.4f, 180f);
                            session.add(fallingProp);
                            world.playSound(origin, Sound.BLOCK_END_PORTAL_SPAWN, 0.7f, 0.8f);
                        }
                        if (fallingProp != null && tick >= 3 && tick <= 24) {
                            double t = (tick - 3) / 21.0;
                            double y = 13.0 * (1.0 - t * t);
                            Location loc = origin.clone().add(0, Math.max(0.8, y), 0);
                            fallingProp.teleport(loc);
                            setTransform(fallingProp, 3.4f, (float) (t * Math.PI * 1.1), 0f, 0f, 1f);
                            world.spawnParticle(Particle.CLOUD, loc, 4, 0.35, 0.25, 0.35, 0.02);
                            if (tick % 4 == 0) world.playSound(loc, Sound.ENTITY_PHANTOM_FLAP, 0.6f, 0.55f);
                        }
                        if (tick == 25) {
                            impactShockwave(world, origin, GOLD, CRIMSON, 3.2);
                            world.playSound(origin, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.8f, 0.72f);
                            world.playSound(origin, Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 0.8f);
                            spawnShardBurst(world, origin.clone().add(0, 0.8, 0), Material.BONE, 18, 0.65f, shards, session);
                            if (fallingProp != null) fallingProp.remove();
                        }
                    }

                    case SWORD_FALL -> {
                        if (tick == 2) {
                            fallingProp = spawnItemDisplay(world, origin.clone().add(0, 14.0, 0), customWeapon("royal_greatsword"), 4.2f, 225f);
                            session.add(fallingProp);
                            world.playSound(origin, Sound.ITEM_TRIDENT_THROW, 1.1f, 0.5f);
                        }
                        if (fallingProp != null && tick >= 3 && tick <= 22) {
                            double t = (tick - 3) / 19.0;
                            double y = 14.0 * (1.0 - t * t * t);
                            Location loc = origin.clone().add(0, Math.max(1.2, y), 0);
                            fallingProp.teleport(loc);
                            world.spawnParticle(Particle.DUST, loc, 6, 0.25, 0.45, 0.25, 0, GOLD);
                            world.spawnParticle(Particle.DUST, loc, 5, 0.2, 0.35, 0.2, 0, CRIMSON);
                        }
                        if (tick == 23) {
                            impactShockwave(world, origin, CRIMSON, GOLD, 3.6);
                            world.strikeLightningEffect(origin);
                            world.playSound(origin, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.6f, 0.6f);
                            world.playSound(origin, Sound.BLOCK_ANVIL_LAND, 1.4f, 0.6f);
                            spawnShardBurst(world, origin.clone().add(0, 0.9, 0), Material.AMETHYST_SHARD, 16, 0.55f, shards, session);
                            // Keep blade plunged in ground until end!
                        }
                    }

                    case PORTAL_RIFT -> {
                        if (tick >= 2 && tick <= 60) {
                            verticalPortalRing(world, portal.clone().add(0, 1.15, 0), tick, 1.4, GOLD, VOID, 22);
                            world.spawnParticle(Particle.REVERSE_PORTAL, portal.clone().add(0, 1.1, 0), 8, 0.35, 0.85, 0.35, 0.08);
                        }
                        if (tick == 12) {
                            session.npc = spawnOwnerNpc(viewers, ownerName, portal, "royal_greatsword");
                            world.playSound(portal, Sound.ENTITY_WITHER_SPAWN, 0.8f, 0.9f);
                        }
                        if (session.npc != null && tick >= 13 && tick <= 36) {
                            double p = 1.0 - Math.pow(1.0 - (tick - 13) / 23.0, 2.0);
                            Location step = origin.clone().add(dir.clone().multiply(3.2 - p * 2.25));
                            moveNpc(session.npc, step.getX(), step.getY(), step.getZ(), origin.getYaw() + 180f, 0f);
                            if (tick % 2 == 0) world.spawnParticle(Particle.DUST, step.clone().add(0, 1.0, 0), 4, 0.22, 0.45, 0.22, 0, GOLD);
                        }
                        if (tick == 40) {
                            if (session.npc != null) swingNpc(session.npc);
                            impactShockwave(world, origin, CRIMSON, GOLD, 3.0);
                            energyArc(world, origin.clone().add(0, 1.15, 0), dir, right, 0, CRIMSON);
                            world.strikeLightningEffect(origin);
                            spawnShardBurst(world, origin.clone().add(0, 1.0, 0), Material.REDSTONE, 14, 0.45f, shards, session);
                        }
                        if (tick >= 41 && tick <= 49) {
                            energyArc(world, origin.clone().add(0, 1.15, 0), dir, right, tick - 40, CRIMSON);
                        }
                    }

                    case VOID_RIFT -> {
                        ring(world, origin.clone().add(0, 0.1, 0), tick, 1.9, PURPLE, OBSIDIAN, 24);
                        if (tick == 8) {
                            session.npc = spawnOwnerNpc(viewers, ownerName, portal, "flare_scythe");
                            world.playSound(origin, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.9f, 0.55f);
                        }
                        if (tick >= 10 && tick <= 36) {
                            Location lift = origin.clone().add(0, (tick - 10) * 0.085, 0);
                            target.teleport(lift);
                            world.spawnParticle(Particle.REVERSE_PORTAL, lift, 6, 0.45, 0.4, 0.45, 0.06);
                        }
                        if (session.npc != null && tick >= 12 && tick <= 34) {
                            double p = (tick - 12) / 22.0;
                            Location step = origin.clone().add(dir.clone().multiply(3.2 - p * 2.1)).add(0, p * 1.4, 0);
                            moveNpc(session.npc, step.getX(), step.getY(), step.getZ(), origin.getYaw() + 180f, 0f);
                        }
                        if (tick == 38) {
                            if (session.npc != null) swingNpc(session.npc);
                            impactShockwave(world, origin.clone().add(0, 1.8, 0), PURPLE, GOLD, 3.4);
                            energyArc(world, origin.clone().add(0, 1.9, 0), dir, right, 0, PURPLE);
                            world.playSound(origin, Sound.ENTITY_WARDEN_SONIC_BOOM, 1.2f, 0.8f);
                            spawnShardBurst(world, origin.clone().add(0, 1.8, 0), Material.AMETHYST_SHARD, 18, 0.5f, shards, session);
                        }
                    }

                    case METEOR_CRASH -> {
                        if (tick == 2) {
                            meteorProp = spawnBlockDisplay(world, origin.clone().add(5, 16, 5), Material.MAGMA_BLOCK.createBlockData(), 2.2f);
                            session.add(meteorProp);
                            world.playSound(origin, Sound.ENTITY_BLAZE_SHOOT, 1.2f, 0.5f);
                        }
                        if (meteorProp != null && tick >= 3 && tick <= 26) {
                            double t = (tick - 3) / 23.0;
                            Location loc = origin.clone().add(5 * (1 - t), 16 * (1 - t * t), 5 * (1 - t));
                            meteorProp.teleport(loc);
                            world.spawnParticle(Particle.FLAME, loc, 14, 0.6, 0.6, 0.6, 0.05);
                            world.spawnParticle(Particle.LAVA, loc, 4, 0.4, 0.4, 0.4, 0);
                        }
                        if (tick == 27) {
                            if (meteorProp != null) meteorProp.remove();
                            world.spawnParticle(Particle.EXPLOSION_EMITTER, origin, 2, 0.3, 0.3, 0.3, 0);
                            impactShockwave(world, origin, CRIMSON, GOLD, 4.2);
                            world.playSound(origin, Sound.ENTITY_GENERIC_EXPLODE, 1.8f, 0.55f);
                            spawnShardBurst(world, origin.clone().add(0, 0.6, 0), Material.MAGMA_BLOCK, 16, 0.42f, shards, session);
                        }
                    }

                    case LIGHTNING_STORM -> {
                        if (tick >= 4 && tick <= 48 && tick % 6 == 0) {
                            int wave = tick / 6;
                            double r = Math.max(0.4, 3.8 - wave * 0.45);
                            for (int i = 0; i < 3; i++) {
                                double a = tick * 0.7 + i * (Math.PI * 2 / 3.0);
                                Location s = origin.clone().add(Math.cos(a) * r, 0, Math.sin(a) * r);
                                world.strikeLightningEffect(s);
                                world.spawnParticle(Particle.ELECTRIC_SPARK, s.clone().add(0, 1, 0), 18, 0.4, 1.0, 0.4, 0.12);
                            }
                        }
                        if (tick == 50) {
                            world.strikeLightningEffect(origin);
                            impactShockwave(world, origin, WHITE, GOLD, 3.8);
                            spawnShardBurst(world, origin.clone().add(0, 1.0, 0), Material.QUARTZ, 16, 0.4f, shards, session);
                        }
                    }

                    case CAGE_TRAP -> {
                        if (tick == 2) {
                            BlockData iron = Material.IRON_BARS.createBlockData();
                            BlockData obs = Material.OBSIDIAN.createBlockData();
                            for (int i = 0; i < 8; i++) {
                                double a = i * (Math.PI / 4.0);
                                BlockDisplay b = spawnBlockDisplay(world, origin.clone().add(Math.cos(a) * 1.35, 9.0, Math.sin(a) * 1.35),
                                        i % 2 == 0 ? iron : obs, 0.75f);
                                props.add(b); session.add(b);
                            }
                            world.playSound(origin, Sound.BLOCK_IRON_DOOR_CLOSE, 1.2f, 0.55f);
                        }
                        if (tick >= 3 && tick <= 18) {
                            double t = (tick - 3) / 15.0;
                            double y = 9.0 * (1 - t * t);
                            for (int i = 0; i < props.size(); i++) {
                                double a = i * (Math.PI / 4.0);
                                props.get(i).teleport(origin.clone().add(Math.cos(a) * 1.35, y, Math.sin(a) * 1.35));
                            }
                        }
                        if (tick == 19) {
                            world.playSound(origin, Sound.BLOCK_ANVIL_LAND, 1.5f, 0.65f);
                            impactShockwave(world, origin, CRIMSON, OBSIDIAN, 2.5);
                        }
                        if (tick == 40) {
                            world.playSound(origin, Sound.ENTITY_GENERIC_EXPLODE, 1.3f, 0.8f);
                            impactShockwave(world, origin, GOLD, CRIMSON, 3.3);
                            for (BlockDisplay b : props) b.remove();
                            props.clear();
                            spawnShardBurst(world, origin.clone().add(0, 1.0, 0), Material.IRON_INGOT, 16, 0.45f, shards, session);
                        }
                    }

                    case FREEZE_SHATTER -> {
                        if (tick == 4) {
                            BlockData ice = Material.BLUE_ICE.createBlockData();
                            for (int y = 0; y < 3; y++) {
                                BlockDisplay b = spawnBlockDisplay(world, origin.clone().add(-0.6, y * 0.9, -0.6), ice, 1.25f);
                                props.add(b); session.add(b);
                            }
                            world.playSound(origin, Sound.BLOCK_GLASS_PLACE, 1.3f, 0.6f);
                            world.playSound(origin, Sound.ENTITY_PLAYER_HURT_FREEZE, 1.2f, 0.8f);
                        }
                        if (tick >= 6 && tick <= 34 && tick % 3 == 0) {
                            world.spawnParticle(Particle.DUST, origin.clone().add(0, 1.2, 0), 10, 0.75, 0.95, 0.75, 0, ICE);
                        }
                        if (tick == 36) {
                            for (BlockDisplay b : props) b.remove();
                            props.clear();
                            world.playSound(origin, Sound.BLOCK_GLASS_BREAK, 1.8f, 0.75f);
                            impactShockwave(world, origin, ICE, WHITE, 3.4);
                            spawnShardBurst(world, origin.clone().add(0, 1.1, 0), Material.PACKED_ICE, 20, 0.45f, shards, session);
                        }
                    }

                    case SNAP_TRAP -> {
                        if (tick == 2) {
                            BlockData obs = Material.NETHERITE_BLOCK.createBlockData();
                            BlockDisplay left = spawnBlockDisplay(world, origin.clone().add(right.clone().multiply(-3.5)).add(0, 0.4, 0), obs, 1.8f);
                            BlockDisplay rt = spawnBlockDisplay(world, origin.clone().add(right.clone().multiply(3.5)).add(0, 0.4, 0), obs, 1.8f);
                            props.add(left); props.add(rt); session.add(left); session.add(rt);
                            world.playSound(origin, Sound.ENTITY_EVOKER_PREPARE_ATTACK, 1.2f, 0.6f);
                        }
                        if (props.size() == 2 && tick >= 12 && tick <= 26) {
                            double t = (tick - 12) / 14.0;
                            double d = 3.5 * (1.0 - t * t);
                            props.get(0).teleport(origin.clone().add(right.clone().multiply(-Math.max(0.55, d))).add(0, 0.4, 0));
                            props.get(1).teleport(origin.clone().add(right.clone().multiply(Math.max(0.55, d))).add(0, 0.4, 0));
                        }
                        if (tick == 27) {
                            world.playSound(origin, Sound.BLOCK_ANVIL_LAND, 1.8f, 0.5f);
                            world.playSound(origin, Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 0.7f);
                            impactShockwave(world, origin, CRIMSON, GOLD, 3.2);
                            spawnShardBurst(world, origin.clone().add(0, 1.0, 0), Material.GOLD_NUGGET, 16, 0.45f, shards, session);
                        }
                    }

                    case YIN_YANG -> {
                        double radius = Math.max(0.45, 2.8 - tick * 0.055);
                        double a = tick * 0.28;
                        Location p1 = origin.clone().add(Math.cos(a) * radius, 0.25 + Math.sin(a * 2) * 0.6, Math.sin(a) * radius);
                        Location p2 = origin.clone().add(-Math.cos(a) * radius, 0.25 - Math.sin(a * 2) * 0.6, -Math.sin(a) * radius);
                        world.spawnParticle(Particle.DUST, p1, 6, 0.1, 0.1, 0.1, 0, WHITE);
                        world.spawnParticle(Particle.DUST, p2, 6, 0.1, 0.1, 0.1, 0, OBSIDIAN);
                        world.spawnParticle(Particle.END_ROD, p1, 1, 0, 0, 0, 0);
                        world.spawnParticle(Particle.SMOKE, p2, 2, 0.05, 0.05, 0.05, 0.01);
                        if (tick == 40) {
                            impactShockwave(world, origin, WHITE, GOLD, 3.8);
                            world.strikeLightningEffect(origin);
                            world.playSound(origin, Sound.BLOCK_BEACON_POWER_SELECT, 1.6f, 0.55f);
                            spawnShardBurst(world, origin.clone().add(0, 1.0, 0), Material.BONE, 14, 0.55f, shards, session);
                        }
                    }
                }

                if (tick >= 62) {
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

    private static ItemDisplay spawnItemDisplay(World world, Location loc, ItemStack stack, float scale, float zRotDeg) {
        return world.spawn(loc, ItemDisplay.class, d -> {
            d.setItemStack(stack);
            d.setBillboard(Display.Billboard.FIXED);
            d.setBrightness(new Display.Brightness(15, 15));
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
            double speed = 0.22 + RANDOM.nextDouble() * 0.34;
            Vector vel = new Vector(Math.cos(angle) * speed, 0.34 + RANDOM.nextDouble() * 0.38, Math.sin(angle) * speed);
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
        world.spawnParticle(Particle.DUST, mid, 48, 0.9, 0.7, 0.9, 0, c1);
        world.spawnParticle(Particle.DUST, mid, 36, 0.9, 0.6, 0.9, 0, c2);
        world.spawnParticle(Particle.CRIT, mid, 28, 0.8, 0.6, 0.8, 0.25);
        for (int i = 0; i < 28; i++) {
            double a = Math.PI * 2.0 * i / 28.0;
            Location p = center.clone().add(Math.cos(a) * radius, 0.15, Math.sin(a) * radius);
            world.spawnParticle(Particle.DUST, p, 2, 0.05, 0.05, 0.05, 0, i % 2 == 0 ? c1 : c2);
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
            Location p = center.clone().add(Math.cos(a) * radius, 0.05, Math.sin(a) * radius);
            world.spawnParticle(Particle.DUST, p, 1, 0.015, 0.015, 0.015, 0, i % 3 == 0 ? second : first);
        }
    }

    private static void energyArc(World world, Location center, Vector dir, Vector right, int frame, Particle.DustOptions color) {
        double sweep = frame / 9.0;
        double radius = 0.8 + sweep * 1.45;
        for (int i = 0; i < 14; i++) {
            double t = -1.0 + 2.0 * i / 13.0;
            Location p = center.clone()
                    .add(right.clone().multiply(t * radius))
                    .add(0, (1.0 - t * t) * 0.45 - 0.15 + t * 0.35, 0)
                    .add(dir.clone().multiply(0.35 + sweep * 0.6));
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
            List<EntityData<?>> metadata = List.of(
                    new EntityData<>(0, EntityDataTypes.BYTE, (byte) 0x00),
                    new EntityData<>(17, EntityDataTypes.BYTE, (byte) 0x7F)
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
