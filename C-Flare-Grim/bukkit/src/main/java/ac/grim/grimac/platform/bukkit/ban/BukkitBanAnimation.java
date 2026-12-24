package ac.grim.grimac.platform.bukkit.ban;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.manager.ban.BanAnimationService;
import ac.grim.grimac.platform.api.Platform;
import ac.grim.grimac.platform.bukkit.GrimACBukkitLoaderPlugin;
import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.EulerAngle;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight, non-destructive cinematic ban sequence. All visuals are particles/entities;
 * no world blocks are changed, so there is nothing to restore after a crash or reload.
 * The default scheduler is intentionally disabled on Folia until a region-safe implementation
 * is available; this avoids cross-region entity/world access.
 */
public final class BukkitBanAnimation implements BanAnimationService, Listener {
    private enum Scene { PORTAL_RIFT, LIGHTNING_STORM, VOID_RIFT, METEOR_CRASH, DARK_REALM, SHADOW_EXECUTION }

    private static final Set<UUID> ACTIVE = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, ArmorStand> ACTIVE_NPCS = new ConcurrentHashMap<>();
    private static final Map<UUID, BukkitTask> ACTIVE_TASKS = new ConcurrentHashMap<>();
    private static final Random RANDOM = new Random();
    private static final Particle.DustOptions GOLD = new Particle.DustOptions(Color.fromRGB(238, 184, 62), 1.35f);
    private static final Particle.DustOptions CRIMSON = new Particle.DustOptions(Color.fromRGB(176, 24, 42), 1.45f);
    private static final Particle.DustOptions VOID = new Particle.DustOptions(Color.fromRGB(42, 12, 70), 1.55f);
    private static final Particle.DustOptions BLACK = new Particle.DustOptions(Color.fromRGB(24, 22, 31), 1.35f);
    private static final Particle.DustOptions PURPLE = new Particle.DustOptions(Color.fromRGB(126, 55, 205), 1.35f);
    private static final String DEFAULT_SKIN_VALUE = "ewogICJ0aW1lc3RhbXAiIDogMTc5ODEzNjQzNTYyMCwKICAicHJvZmlsZUlkIiA6ICIyYTYyNjUyZjFlOTY0YTMyYjE0YWRjYjM1NzEwZjdkOSIsCiAgInByb2ZpbGVOYW1lIiA6ICJvazFlX19fIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzQwZGNiNjMzOWNmMTRiODMxYzVhOTU2YWQ5YTA0MGI4MjQ2MjBiZjljOGFiMTFiZWQ5N2EzOTdmYjlkYzNkOGYiCiAgICB9CiAgfQp9";
    private static final String DEFAULT_SKIN_SIGNATURE = "kGCEHpCvW3wtG/9kuymvQ1ZCT4zZLXXjvqROWlJKRpEyGDMPnqO7aIRqJucIuvkoepqT5d6UwTn9uD8VzuA+O/n2m25cDay5ki5L/7UMKAN1XMqMw1sIj83kykIMqBKknpy4iak40zmQwpEBdFGchqn93bj7+TP1QyLnGRe9Fnd5QtpdOmEK0kpgu2cvpX9vjSVwU4mhKDe6r3zPT9mPZAuM9zEGGHvBU9awAgG/hzXwax3fmu13L1XbDpHabbTim9+qGck3x3d6GDUgtQgeS1bOAGj/H2Ol0Ci6Z+Vt0SKceI4rz4nyAZ+5aSlZ2IeCFaQ9MX8KSP5Kd/pIvGJPV4kuyI3N0OXU970nOOlebdhqtZnlho9vesfuZYmTfkwFeBjECty8SV2nVb5CAi0+0mCYbZc12ekss5Ks4/dweTloKbRLEP6ZX1emxm6Yyom4d9BMGhqHjaenav2q2lMQByz665H/knwhA7//StOjTk5tEOEX/gn7UIQsmNP3KApzOehicnHI3KvsC9MpSb1Ee4j072VbUcVBschOUxsOkyOYqeUYGwoUtUX5j8ejLRrr2HlwJxpd/ifpfvFpbv6xxmUE+lKmY/kb/rqpE7mqhhF4XH0eJZZZ1vvpiLWa4lhILgXksayZvArlt4OxFjbFAu32Z+N3YFmn4uOfkWs1N4o=";

    @Override
    public boolean playAndKick(@NotNull UUID targetUuid, @NotNull String banScreen, @NotNull String reason, @NotNull String banId) {
        if (GrimAPI.INSTANCE.getPlatform() == Platform.FOLIA) return false;
        var config = GrimAPI.INSTANCE.getConfigManager().getConfig();
        if (!config.getBooleanElse("ban-animation.enabled", true)) return false;
        Player target = Bukkit.getPlayer(targetUuid);
        if (target == null || !target.isOnline()) return false;
        if (!ACTIVE.add(targetUuid)) return true;

        String ownerName = config.getStringElse("ban-animation.owner-name", "CloudFlareiq");
        Scene scene = chooseScene(config.getStringElse("ban-animation.mode", "random"), config.getStringListElse(
                "ban-animation.allowed-animations", defaultScenes()));
        Bukkit.getScheduler().runTask(GrimACBukkitLoaderPlugin.LOADER, () -> {
            if (!target.isOnline()) { ACTIVE.remove(targetUuid); return; }
            startScene(target, ownerName, scene, banScreen, reason, banId, true);
        });
        return true;
    }

    /** Admin-only local preview; it runs the visual sequence but never applies a ban or kick. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPreviewCommand(PlayerCommandPreprocessEvent event) {
        String[] args = event.getMessage().trim().split("\\s+");
        if (args.length != 4 || !args[0].equalsIgnoreCase("/cflare")
                || !args[1].equalsIgnoreCase("animation") || !args[2].equalsIgnoreCase("preview")) return;
        Player viewer = event.getPlayer();
        if (!viewer.isOp() && !viewer.hasPermission("cflare.ban")) return;
        Scene scene;
        try { scene = Scene.valueOf(args[3].toUpperCase(Locale.ROOT).replace('-', '_')); }
        catch (IllegalArgumentException ex) {
            viewer.sendMessage("§cUnknown animation. Use: portal-rift, lightning-storm, void-rift, meteor-crash, dark-realm, shadow-execution.");
            event.setCancelled(true);
            return;
        }
        event.setCancelled(true);
        if (!ACTIVE.add(viewer.getUniqueId())) {
            viewer.sendMessage("§eAn animation is already running for you.");
            return;
        }
        String owner = GrimAPI.INSTANCE.getConfigManager().getConfig().getStringElse("ban-animation.owner-name", "CloudFlareiq");
        viewer.sendMessage("§6C-Flare §8» §fPreviewing §e" + scene.name().toLowerCase(Locale.ROOT).replace('_', '-') + "§f. No ban will be applied.");
        startScene(viewer, owner, scene, "", "Animation preview", "PREVIEW", false);
    }

    private void startScene(Player target, String ownerName, Scene scene, String banScreen, String reason, String banId, boolean kickAfter) {
        UUID uuid = target.getUniqueId();
        World world = target.getWorld();
        Location origin = target.getLocation().getBlock().getLocation().add(0.5, 0.05, 0.5);
        origin.setYaw(target.getLocation().getYaw());
        Location portal = origin.clone().add(0, 0.2, 3.0);
        target.setVelocity(new Vector());
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 110, 8, false, false, false));
        target.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 45, 0, false, false, false));
        target.sendTitle("§4§lC-FLARE SECURITY", "§7Case #" + trim(banId, 24) + "  §8•  §6" + scene.name().replace('_', ' '), 2, 28, 8);

        BukkitTask task = new BukkitRunnable() {
            private int tick;
            private ArmorStand owner;
            private boolean finished;

            @Override public void run() {
                if (finished) { cancel(); return; }
                if (!target.isOnline() || !target.getWorld().equals(world)) {
                    finish(uuid, banScreen, false); finished = true; cancel(); return;
                }
                // Keep the target in the small cinematic area without changing any world blocks.
                if (tick < 72 && tick % 2 == 0) {
                    Location lock = origin.clone();
                    lock.setYaw(origin.getYaw()); lock.setPitch(0);
                    target.teleport(lock);
                    target.setVelocity(new Vector());
                }

                renderScene(scene, world, origin, portal, tick);

                if (tick == 23) {
                    owner = spawnOwner(world, portal, ownerName);
                    ACTIVE_NPCS.put(uuid, owner);
                    world.playSound(portal, Sound.ENTITY_WITHER_SPAWN, 0.75f, 0.85f);
                }
                if (owner != null && !owner.isDead() && tick >= 24 && tick <= 53) {
                    double progress = (tick - 24) / 29.0;
                    Location step = origin.clone().add(0, 0, 3.0 - progress * 2.25);
                    step.setYaw(origin.getYaw() + 180); owner.teleport(step);
                    owner.setRightArmPose(new EulerAngle(Math.toRadians(-105 + progress * 75), Math.toRadians(-25), Math.toRadians(12)));
                    if (tick % 3 == 0) world.spawnParticle(Particle.DUST, step.clone().add(0, 1.15, 0), 3, .22, .35, .22, 0, GOLD);
                }
                if (tick == 57) {
                    Location impact = origin.clone().add(0, 1.0, 0);
                    world.playSound(impact, Sound.ENTITY_WARDEN_HEARTBEAT, 1.0f, 0.8f);
                    world.spawnParticle(Particle.FLASH, impact, 1, 0, 0, 0, 0, Color.WHITE);
                }
                if (tick == 63) {
                    if (owner != null && !owner.isDead()) owner.setRightArmPose(new EulerAngle(Math.toRadians(-12), Math.toRadians(55), Math.toRadians(-24)));
                    finalImpact(scene, world, origin);
                    target.sendTitle("§4§lEXECUTED", "§c" + trim(reason, 48), 0, 34, 10);
                }
                if (tick >= 78) {
                    finish(uuid, banScreen, kickAfter); finished = true; cancel(); return;
                }
                tick++;
            }
        }.runTaskTimer(GrimACBukkitLoaderPlugin.LOADER, 0L, 1L);
        ACTIVE_TASKS.put(uuid, task);
    }

    private static void renderScene(Scene scene, World world, Location origin, Location portal, int tick) {
        switch (scene) {
            case PORTAL_RIFT -> {
                if (tick >= 10 && tick <= 65) {
                    ring(world, portal, tick, 1.25, GOLD, VOID, 16);
                    world.spawnParticle(Particle.REVERSE_PORTAL, portal, 7, .35, .8, .25, .08);
                    if (tick % 5 == 0) world.playSound(portal, Sound.BLOCK_PORTAL_AMBIENT, .45f, .65f + tick * .004f);
                }
                if (tick >= 56 && tick <= 68) energyArc(world, origin.clone().add(0, 1.1, 0), tick - 56, CRIMSON);
            }
            case LIGHTNING_STORM -> {
                if (tick >= 8 && tick <= 60 && tick % 8 == 0) {
                    double angle = tick * .71;
                    Location strike = origin.clone().add(Math.cos(angle) * (2.0 + (tick % 3) * .35), 0, Math.sin(angle) * (2.0 + (tick % 3) * .35));
                    world.strikeLightningEffect(strike);
                    world.spawnParticle(Particle.ELECTRIC_SPARK, strike.clone().add(0, 1, 0), 22, .55, 1.0, .55, .08);
                    world.playSound(strike, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, .65f, .75f + (tick % 4) * .12f);
                }
                if (tick % 3 == 0 && tick < 66) world.spawnParticle(Particle.CLOUD, origin.clone().add(0, .7, 0), 8, 1.2, .4, 1.2, .015);
            }
            case VOID_RIFT -> {
                if (tick >= 5 && tick <= 70) {
                    ring(world, origin.clone().add(0, .08, 0), tick, 1.35, PURPLE, BLACK, 20);
                    world.spawnParticle(Particle.REVERSE_PORTAL, origin.clone().add(0, .2, 0), 12, .7, .15, .7, .08);
                    world.spawnParticle(Particle.DRAGON_BREATH, origin.clone().add(0, .3, 0), 5, .45, .15, .45, .015, 1.0f);
                    if (tick % 10 == 0) world.playSound(origin, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, .55f, .55f + tick * .008f);
                }
            }
            case METEOR_CRASH -> {
                if (tick >= 5 && tick <= 48) {
                    Location meteor = origin.clone().add(0, 13.0 - (tick - 5) * .27, 0);
                    world.spawnParticle(Particle.FLAME, meteor, 9, .28, .35, .28, .025);
                    world.spawnParticle(Particle.LAVA, meteor, 2, .2, .2, .2, 0);
                    world.spawnParticle(Particle.SMOKE, meteor, 5, .35, .35, .35, .015);
                    if (tick % 8 == 0) world.playSound(meteor, Sound.ENTITY_BLAZE_SHOOT, .55f, .65f);
                }
                if (tick == 49) {
                    world.spawnParticle(Particle.EXPLOSION_EMITTER, origin, 1, 0, 0, 0, 0);
                    world.spawnParticle(Particle.FLAME, origin.clone().add(0, .4, 0), 35, 1.0, .5, 1.0, .07);
                    world.spawnParticle(Particle.CLOUD, origin, 28, 1.3, .5, 1.3, .06);
                    world.playSound(origin, Sound.ENTITY_GENERIC_EXPLODE, 1.1f, .65f);
                }
                if (tick >= 50 && tick <= 66) ring(world, origin, tick, .6 + (tick - 50) * .075, GOLD, CRIMSON, 14);
            }
            case DARK_REALM -> {
                if (tick >= 4 && tick <= 70) {
                    world.spawnParticle(Particle.SMOKE, origin.clone().add(0, 1, 0), 7, .8, 1.0, .8, .015);
                    world.spawnParticle(Particle.DUST, origin.clone().add(0, 1, 0), 8, .75, .9, .75, 0, BLACK);
                    for (int i = 0; i < 4; i++) {
                        double angle = tick * .16 + i * Math.PI / 2;
                        Location chain = origin.clone().add(Math.cos(angle) * 1.15, .25 + (tick % 18) * .075, Math.sin(angle) * 1.15);
                        world.spawnParticle(Particle.DUST, chain, 2, .03, .08, .03, 0, GOLD);
                    }
                    if (tick == 8) world.playSound(origin, Sound.BLOCK_BEACON_ACTIVATE, .8f, .55f);
                }
            }
            case SHADOW_EXECUTION -> {
                if (tick >= 6 && tick <= 70) {
                    ring(world, origin.clone().add(0, 1.0, 0), tick, 1.1, BLACK, PURPLE, 18);
                    world.spawnParticle(Particle.SQUID_INK, origin.clone().add(0, 1, 0), 5, .6, .9, .6, .02);
                    world.spawnParticle(Particle.END_ROD, origin.clone().add(0, 1.6, 0), 2, .4, .6, .4, .015);
                    if (tick == 16) world.playSound(origin, Sound.ENTITY_ENDER_DRAGON_GROWL, .55f, .7f);
                }
                if (tick >= 56 && tick <= 68) energyArc(world, origin.clone().add(0, 1.1, 0), tick - 56, PURPLE);
            }
        }
        if (tick % 4 == 0 && tick < 72) {
            world.spawnParticle(Particle.DUST, origin.clone().add(0, 1.1, 0), 4, .35, .5, .35, 0, GOLD);
        }
    }

    private static void finalImpact(Scene scene, World world, Location origin) {
        Location center = origin.clone().add(0, 1.0, 0);
        world.playSound(center, Sound.BLOCK_BEACON_POWER_SELECT, 1.4f, .55f);
        world.playSound(center, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.1f, .7f);
        world.playSound(center, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, .9f, .8f);
        world.strikeLightningEffect(center);
        world.spawnParticle(Particle.FLASH, center, 1, 0, 0, 0, 0, Color.WHITE);
        world.spawnParticle(Particle.EXPLOSION, center, 1, 0, 0, 0, 0);
        world.spawnParticle(Particle.DUST, center, 48, .9, .7, .9, 0, scene == Scene.VOID_RIFT || scene == Scene.SHADOW_EXECUTION ? PURPLE : CRIMSON);
        world.spawnParticle(Particle.DUST, center, 36, .9, .65, .9, 0, GOLD);
        world.spawnParticle(Particle.CRIT, center, 28, .7, .55, .7, .22);
        for (int i = 0; i < 14; i++) {
            double angle = i * (Math.PI * 2 / 14.0);
            Location point = center.clone().add(Math.cos(angle) * 1.65, Math.sin(angle * 2) * .25, Math.sin(angle) * 1.65);
            world.spawnParticle(Particle.END_ROD, point, 1, 0, 0, 0, 0);
        }
    }

    private static void ring(World world, Location center, int tick, double radius, Particle.DustOptions first, Particle.DustOptions second, int count) {
        double rotation = tick * .13;
        for (int i = 0; i < count; i++) {
            double angle = rotation + (Math.PI * 2 * i / count);
            Location point = center.clone().add(Math.cos(angle) * radius, Math.sin(angle * 2 + rotation) * .65, Math.sin(angle) * radius);
            world.spawnParticle(Particle.DUST, point, 1, .015, .015, .015, 0, i % 4 == 0 ? second : first);
        }
    }

    private static void energyArc(World world, Location center, int frame, Particle.DustOptions color) {
        double sweep = frame / 12.0;
        for (int i = 0; i < 11; i++) {
            double angle = Math.PI * (.08 + .84 * i / 10.0);
            double radius = .45 + sweep * 1.25;
            Location point = center.clone().add(Math.cos(angle) * radius, Math.sin(angle) * .55, Math.sin(angle) * .45);
            world.spawnParticle(Particle.DUST, point, 2, .025, .025, .025, 0, color);
            if (i % 2 == 0) world.spawnParticle(Particle.END_ROD, point, 1, 0, 0, 0, 0);
        }
    }

    private static ArmorStand spawnOwner(World world, Location location, String ownerName) {
        ArmorStand stand = (ArmorStand) world.spawnEntity(location, EntityType.ARMOR_STAND);
        stand.setGravity(false); stand.setInvulnerable(true); stand.setSilent(true);
        stand.setBasePlate(false); stand.setArms(true); stand.setCanPickupItems(false);
        stand.setCustomName("§6§l✦ " + ownerName + " §8[§cC-FLARE§8]");
        stand.setCustomNameVisible(true);
        stand.setRightArmPose(new EulerAngle(Math.toRadians(-105), Math.toRadians(-25), Math.toRadians(12)));
        EntityEquipment equipment = stand.getEquipment();
        if (equipment != null) {
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            if (head.getItemMeta() instanceof SkullMeta skullMeta) {
                try {
                    var config = GrimAPI.INSTANCE.getConfigManager().getConfig();
                    String value = config.getStringElse("ban-animation.skin-value", DEFAULT_SKIN_VALUE);
                    String signature = config.getStringElse("ban-animation.skin-signature", DEFAULT_SKIN_SIGNATURE);
                    PlayerProfile profile = Bukkit.createProfile(UUID.randomUUID(), "CFlareOwner");
                    profile.setProperty(new ProfileProperty("textures", value, signature));
                    skullMeta.setPlayerProfile(profile);
                    head.setItemMeta(skullMeta);
                } catch (Throwable ignored) { }
            }
            equipment.setHelmet(head);
            equipment.setChestplate(royalArmor(Material.NETHERITE_CHESTPLATE));
            equipment.setLeggings(royalArmor(Material.NETHERITE_LEGGINGS));
            equipment.setBoots(royalArmor(Material.NETHERITE_BOOTS));
            equipment.setItemInMainHand(relic());
        }
        return stand;
    }

    private static ItemStack relic() {
        ItemStack item = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§6§lC-FLARE RELIC");
            meta.addEnchant(Enchantment.UNBREAKING, 3, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        return item;
    }

    private static ItemStack royalArmor(Material material) {
        ItemStack item = new ItemStack(material);
        if (item.getItemMeta() instanceof ArmorMeta meta) {
            try { meta.setTrim(new ArmorTrim(TrimMaterial.GOLD, TrimPattern.SILENCE)); }
            catch (IllegalArgumentException ignored) { }
            item.setItemMeta(meta);
        }
        return item;
    }

    private static void finish(UUID uuid, String banScreen, boolean kick) {
        BukkitTask task = ACTIVE_TASKS.remove(uuid);
        if (task != null && !task.isCancelled()) task.cancel();
        ArmorStand npc = ACTIVE_NPCS.remove(uuid);
        if (npc != null && !npc.isDead()) npc.remove();
        ACTIVE.remove(uuid);
        if (kick) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) player.kickPlayer(banScreen);
        }
    }

    public static void restoreAll() {
        for (UUID uuid : Set.copyOf(ACTIVE_TASKS.keySet())) {
            BukkitTask task = ACTIVE_TASKS.remove(uuid);
            if (task != null) task.cancel();
        }
        for (UUID uuid : Set.copyOf(ACTIVE_NPCS.keySet())) {
            ArmorStand npc = ACTIVE_NPCS.remove(uuid);
            if (npc != null && !npc.isDead()) npc.remove();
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
        return List.of("portal-rift", "lightning-storm", "void-rift", "meteor-crash", "dark-realm", "shadow-execution");
    }

    private static String trim(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, Math.max(0, max - 3)) + "...";
    }
}
