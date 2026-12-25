package ac.grim.grimac.platform.bukkit.menu;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.checks.impl.inventory.InventoryMoveA;
import ac.grim.grimac.checks.impl.inventory.InventoryMoveB;
import ac.grim.grimac.checks.impl.inventory.MenuGraceRegistry;
import ac.grim.grimac.manager.control.ControlMenuService;
import ac.grim.grimac.manager.replay.ReplayLibrary;
import ac.grim.grimac.manager.replay.ReplayRecorder;
import ac.grim.grimac.manager.resourcepack.EmbeddedPackServer;
import ac.grim.grimac.manager.resourcepack.PackIcons;
import ac.grim.grimac.platform.api.Platform;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.platform.bukkit.esp.CFlareAntiEsp;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Cockpit-style Paper control dashboard using resource-pack PackIcons glyphs
 * and pure Bukkit String API (immune to Adventure relocation).
 * Grants InventoryMoveA/B grace on open, click, and close to eliminate false bans.
 */
public final class BukkitControlMenu implements ControlMenuService, Listener {
    private enum Page { HOME, CHECKS, ANIMATIONS, PLAYERS, REPLAYS, PACK, LOGS }

    private static final long MENU_GRACE_MS = 3000L;

    private static final DateTimeFormatter REPLAY_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private static final class MenuHolder implements InventoryHolder {
        private final Page page;
        private final Map<Integer, String> commands = new HashMap<>();
        private Inventory inventory;

        private MenuHolder(Page page) {
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static void grantGrace(Player player) {
        UUID uuid = player.getUniqueId();
        InventoryMoveA.grantMenuGrace(uuid, MENU_GRACE_MS);
        InventoryMoveB.grantMenuGrace(uuid, MENU_GRACE_MS);
        MenuGraceRegistry.grant(uuid, MENU_GRACE_MS);
    }

    @Override
    public boolean open(Sender sender, String section) {
        if (sender == null || !(sender.getNativeSender() instanceof Player player)) return false;
        if (GrimAPI.INSTANCE.getPlatform() == Platform.FOLIA) return false;
        if (!player.hasPermission("cflare.menu")) {
            player.sendMessage("\u00A7c\u2716 You do not have permission to open C-Flare Nexus.");
            return true;
        }
        String requested = section == null ? "home" : section.toLowerCase(Locale.ROOT);
        if ((requested.equals("replays") || requested.equals("replay")) && !player.hasPermission("cflare.replay")) {
            player.sendMessage("\u00A7c\u2716 Missing permission: cflare.replay");
            return true;
        }
        if (requested.equals("shield") && !player.hasPermission("cflare.shield")) {
            player.sendMessage("\u00A7c\u2716 Missing permission: cflare.shield");
            return true;
        }
        grantGrace(player);
        switch (requested) {
            case "players", "shield" -> openPlayers(player);
            case "checks", "modules" -> openChecks(player);
            case "animations", "punishments", "bans" -> openAnimations(player);
            case "logs", "alerts" -> openLogs(player);
            case "replays", "replay" -> openReplays(player);
            case "pack", "resourcepack" -> openPack(player);
            default -> openHome(player);
        }
        return true;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof MenuHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        grantGrace(player);
        if (event.getClickedInventory() != top) return;
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.55f, 1.25f);

        int slot = event.getRawSlot();
        if (slot == 49) {
            if (holder.page == Page.HOME) {
                player.closeInventory();
            } else {
                openHome(player);
            }
            return;
        }
        String command = holder.commands.get(slot);
        if (command == null) return;
        if (command.startsWith("cflare perf") && !player.hasPermission("cflare.performance")) {
            player.sendMessage("\u00A7c\u2716 Missing permission: cflare.performance");
            return;
        }
        if (command.startsWith("cflare replay") && !player.hasPermission("cflare.replay")) {
            player.sendMessage("\u00A7c\u2716 Missing permission: cflare.replay");
            return;
        }
        if (command.startsWith("cflare shield") && !player.hasPermission("cflare.shield")) {
            player.sendMessage("\u00A7c\u2716 Missing permission: cflare.shield");
            return;
        }
        if (command.equals("cflare reload") && !player.hasPermission("cflare.reload")) {
            player.sendMessage("\u00A7c\u2716 Missing permission: cflare.reload");
            return;
        }
        if (command.startsWith("cflare-toggle-") && !player.hasPermission("cflare.reload")) {
            player.sendMessage("\u00A7c\u2716 Missing permission: cflare.reload");
            return;
        }
        if (command.equals("cflare-toggle-esp")) {
            boolean enabled = !CFlareAntiEsp.getEspEnabled();
            CFlareAntiEsp.setEspEnabled(enabled);
            openChecks(player);
            return;
        }
        if (command.equals("cflare-toggle-freecam")) {
            boolean enabled = !CFlareAntiEsp.getFreecamEnabled();
            CFlareAntiEsp.setFreecamEnabled(enabled);
            openChecks(player);
            return;
        }
        player.closeInventory();
        player.performCommand(command);
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof MenuHolder)) return;
        if (event.getPlayer() instanceof Player player) {
            grantGrace(player);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        MenuGraceRegistry.clear(event.getPlayer().getUniqueId());
    }

    private String icon(String glyph) {
        return EmbeddedPackServer.useIcons() ? glyph + " " : "";
    }

    private void openHome(Player player) {
        String title = EmbeddedPackServer.useIcons()
                ? "\u00A7f\uE311\uE300\uE316" + PackIcons.OWNER + " " + PackIcons.WORDMARK + " \u00A76COCKPIT"
                : "\u00A78\u2503 \u00A74\u00A7lC-FLARE NEXUS \u00A78\u2022 \u00A76COCKPIT";
        MenuHolder holder = create(Page.HOME, title);
        decorateCockpit(holder.inventory);

        boolean packOnline = EmbeddedPackServer.isHttpServerStarted();
        boolean iconsOn = EmbeddedPackServer.useIcons();
        int online = Bukkit.getOnlinePlayers().size();
        int replays = ReplayRecorder.listSavedReplays(50).size();
        double[] tps = Bukkit.getTPS();
        String tpsStr = String.format(Locale.ROOT, "%.1f", Math.min(20.0, tps.length > 0 ? tps[0] : 20.0));

        // Top telemetry cockpit bar
        button(holder, 2, Material.REDSTONE_TORCH,
                "\u00A7f" + icon(PackIcons.IRAQ) + "\u00A76\u00A7lREGION & TPS",
                List.of("\u00A77Server TPS: \u00A7a" + tpsStr, "\u00A77Owner: \u00A7fCloudFlareiq"), null);

        button(holder, 4, Material.NETHER_STAR,
                "\u00A7f" + icon(PackIcons.CREST) + "\u00A74\u00A7lC-FLARE CONTROL DECK",
                List.of(
                        "\u00A78" + (iconsOn ? PackIcons.DIVIDER.repeat(8) : "\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501"),
                        "\u00A77Active Pilots: \u00A7f" + online,
                        "\u00A77Replay Vault: \u00A76" + replays + " snapshot(s)",
                        "\u00A77Pack Server: " + (packOnline ? "\u00A7a\u25CF ONLINE" : "\u00A7c\u25CF OFFLINE"),
                        "\u00A77Icon Engine: " + (iconsOn ? "\u00A7a\u25CF ACTIVE" : "\u00A7c\u25CF OFF"),
                        "\u00A78" + (iconsOn ? PackIcons.DIVIDER.repeat(8) : "\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501"),
                        "\u00A7eSelect a console module below"
                ), null);

        button(holder, 6, packOnline ? Material.EMERALD : Material.REDSTONE,
                "\u00A7f" + icon(PackIcons.PACKET) + "\u00A7a\u00A7lPACK TELEMETRY",
                List.of("\u00A77HTTP Port: \u00A7f" + EmbeddedPackServer.configuredPort(),
                        "\u00A77Status: " + (packOnline ? "\u00A7aONLINE" : "\u00A7cOFFLINE")), "cflare menu pack");

        // Primary row — Core Intelligence Modules
        button(holder, 19, Material.SHIELD,
                "\u00A7f" + icon(PackIcons.THREATSHIELD) + "\u00A7c\u00A7lTHREAT SHIELD",
                List.of("\u00A77Live player risk & confidence scores", "\u00A77Mitigation & Shadow Mode monitor", "", "\u00A7e\u25B6 Open Threat Shield"),
                "cflare menu shield");
        button(holder, 21, Material.PLAYER_HEAD,
                "\u00A7f" + icon(PackIcons.OWNER) + "\u00A7b\u00A7lPLAYER RADAR",
                List.of("\u00A77Inspect " + online + " online player(s)", "\u00A77Ping, UUID & forensic profiles", "", "\u00A7e\u25B6 Browse Players"),
                "cflare menu players");
        button(holder, 23, Material.WRITABLE_BOOK,
                "\u00A7f" + icon(PackIcons.REPLAY) + "\u00A76\u00A7lREPLAY VAULT",
                List.of("\u00A77" + replays + " ban evidence snapshot(s)", "\u00A77Read-only forensic metadata", "", "\u00A7e\u25B6 Open Replay Vault"),
                "cflare menu replays");
        button(holder, 25, packOnline ? Material.EMERALD_BLOCK : Material.REDSTONE_BLOCK,
                "\u00A7f" + icon(PackIcons.WORDMARK_SMALL) + "\u00A7a\u00A7lPACK ENGINE",
                List.of("\u00A77HTTP Server: " + (packOnline ? "\u00A7aONLINE" : "\u00A7cOFFLINE"),
                        "\u00A77Mandatory enforcement active",
                        "\u00A77Port: \u00A7f" + EmbeddedPackServer.configuredPort(), "", "\u00A7e\u25B6 Open Diagnostics"),
                "cflare menu pack");

        // Secondary row — System Flight Operations
        button(holder, 29, Material.COMPARATOR,
                "\u00A7f" + icon(PackIcons.TIMER) + "\u00A7b\u00A7lPERFORMANCE",
                List.of("\u00A77Prediction engine timing metrics", "", "\u00A7e\u25B6 Run /cflare perf"),
                "cflare perf");
        button(holder, 31, Material.ANVIL,
                "\u00A7f" + icon(PackIcons.BAN) + "\u00A76\u00A7lSELF-TEST SUITE",
                List.of("\u00A77Verify pack, math & shield checks", "", "\u00A7e\u25B6 Run /cflare test run"),
                "cflare test run");
        button(holder, 33, Material.CLOCK,
                "\u00A7f" + icon(PackIcons.MOVE) + "\u00A7e\u00A7lHOT RELOAD",
                List.of("\u00A77Reload config & messages live", "\u00A7cRequires cflare.reload", "", "\u00A7e\u25B6 Run /cflare reload"),
                "cflare reload");
        button(holder, 35, Material.BOOK,
                "\u00A7f" + icon(PackIcons.DISCORD) + "\u00A7d\u00A7lCOMMANDS & HELP",
                List.of("\u00A77View all commands & version", "", "\u00A7e\u25B6 Run /cflare help"),
                "cflare help");

        button(holder, 37, Material.COMPARATOR, "\u00A7eChecks & Modules", List.of("\u00A77Detection module overview", "\u00A7eLeft-Click to open"), "cflare menu checks");
        button(holder, 39, Material.ANVIL, "\u00A7ePunishment Animations", List.of("\u00A77Ban presentation overview", "\u00A7eLeft-Click to open"), "cflare menu animations");
        button(holder, 41, Material.BOOK, "\u00A7eLogs & Alerts", List.of("\u00A77Player intelligence and alert area", "\u00A7eLeft-Click to open"), "cflare menu logs");
        button(holder, 49, Material.BARRIER, "\u00A7c\u2716 Close Cockpit", List.of("\u00A77Exit C-Flare Control Deck"), null);
        player.openInventory(holder.inventory);
    }

    private void openChecks(Player player) {
        MenuHolder holder = create(Page.CHECKS, "\u00A7f\uE311\uE301\uE316\u00A7c\u00A7lCHECKS & MODULES");
        decorateCockpit(holder.inventory);
        button(holder, 20, Material.SHIELD, "\u00A7aShield Core", List.of("\u00A77Threat correlation and mitigation", "\u00A77Risk scoring safeguards"), null);
        button(holder, 22, Material.COMPARATOR, "\u00A7eSimulation", List.of("\u00A77Movement prediction validation", "\u00A77Menu grace protection retained"), null);
        buttonModel(holder, 24, Material.PAPER, "\u00A76TimerLimit", List.of("\u00A77Setback-only safety policy", "\u00A77Excluded from independent auto-ban scoring"), null, "ui_timerlimit");
        buttonModel(holder, 29, Material.PAPER, "\u00A7aShield Active", List.of("\u00A77Protection subsystem status indicator"), null, "ui_status_safe");
        buttonModel(holder, 31, Material.PAPER, "\u00A7dShadow Mode", List.of("\u00A77Observe and correlate before enforcement"), null, "ui_shadow");
        buttonModel(holder, 33, Material.PAPER, "\u00A7eMonitoring", List.of("\u00A77Warning / review status indicator"), null, "ui_status_warning");
        buttonModel(holder, 35, Material.PAPER, "\u00A7cCritical", List.of("\u00A77Critical state indicator"), null, "ui_status_critical");
        boolean espOn = CFlareAntiEsp.getEspEnabled();
        boolean freecamOn = CFlareAntiEsp.getFreecamEnabled();
        buttonModel(holder, 38, Material.PAPER, "\u00A7fAnti-ESP: " + (espOn ? "\u00A7aON" : "\u00A7cOFF"),
                List.of("\u00A77Toggle player occlusion protection", "\u00A78Click to change"), "cflare-toggle-esp", espOn ? "ui_toggle_on" : "ui_toggle_off");
        buttonModel(holder, 40, Material.PAPER, "\u00A7fAnti-Freecam: " + (freecamOn ? "\u00A7aON" : "\u00A7cOFF"),
                List.of("\u00A77Toggle wall interaction protection", "\u00A78Click to change"), "cflare-toggle-freecam", freecamOn ? "ui_toggle_on" : "ui_toggle_off");
        footer(holder);
        player.openInventory(holder.inventory);
    }

    private void openAnimations(Player player) {
        MenuHolder holder = create(Page.ANIMATIONS, "\u00A7f\uE311\uE302\uE316\u00A76\u00A7lBAN ANIMATIONS");
        decorateCockpit(holder.inventory);
        button(holder, 20, Material.NETHER_STAR, "\u00A76Cinematic Sequence", List.of("\u00A77Ten supported presentation scenes", "\u00A77Server-side effects remain isolated"), null);
        button(holder, 22, Material.REDSTONE, "\u00A7cImpact Effects", List.of("\u00A77Crater and player-slam routines retained"), null);
        button(holder, 24, Material.SHIELD, "\u00A7aCompatibility Guard", List.of("\u00A77No legacy EntityData index 17 usage"), null);
        footer(holder);
        player.openInventory(holder.inventory);
    }

    private void openLogs(Player player) {
        MenuHolder holder = create(Page.LOGS, "\u00A7f\uE311\uE304\uE316\u00A7d\u00A7lPLAYER LOGS");
        decorateCockpit(holder.inventory);
        button(holder, 20, Material.PLAYER_HEAD, "\u00A7bPlayer Management", List.of("\u00A77Online players and shield reports", "\u00A7eOpen player radar"), "cflare menu players");
        button(holder, 22, Material.WRITABLE_BOOK, "\u00A76Replay Evidence", List.of("\u00A77Read-only saved evidence metadata"), "cflare menu replays");
        button(holder, 24, Material.BELL, "\u00A7eAlerts", List.of("\u00A77Live alert routing is managed by server configuration"), null);
        footer(holder);
        player.openInventory(holder.inventory);
    }

    private void openPlayers(Player player) {
        String title = "\u00A7f\uE311\uE305\uE316\u00A7b\u00A7lPLAYER RADAR";
        MenuHolder holder = create(Page.PLAYERS, title);
        decorateCockpit(holder.inventory);
        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        int slot = 10;
        for (Player target : online) {
            if (slot > 43) break;
            holder.inventory.setItem(slot, item(Material.PLAYER_HEAD, "\u00A7b\u00A7l" + target.getName(), List.of(
                    "\u00A77UUID: \u00A7f" + target.getUniqueId(),
                    "\u00A77Ping: \u00A7a" + target.getPing() + " ms",
                    "",
                    "\u00A7e\u25B6 Click for Shield report")));
            holder.commands.put(slot, "cflare shield " + target.getName());
            slot = nextGridSlot(slot);
        }
        if (online.isEmpty()) holder.inventory.setItem(22, item(Material.BARRIER, "\u00A7cNo players online", List.of("\u00A77There are no online players.")));
        footer(holder);
        player.openInventory(holder.inventory);
    }

    private void openReplays(Player player) {
        String title = "\u00A7f\uE311\uE300\uE316\u00A76\u00A7lREPLAY VAULT";
        MenuHolder holder = create(Page.REPLAYS, title);
        decorateCockpit(holder.inventory);
        List<ReplayLibrary.ReplayFileInfo> replays = ReplayRecorder.listSavedReplays(28);
        int slot = 10;
        for (ReplayLibrary.ReplayFileInfo replay : replays) {
            if (slot > 43) break;
            holder.inventory.setItem(slot, item(Material.WRITTEN_BOOK, "\u00A76\u00A7l" + replay.fileName(), List.of(
                    "\u00A77Size: \u00A7f" + formatBytes(replay.sizeBytes()),
                    "\u00A77Saved: \u00A7f" + REPLAY_DATE.format(Instant.ofEpochMilli(replay.modifiedAtMs())),
                    "",
                    "\u00A7e\u25B6 Click to inspect metadata")));
            holder.commands.put(slot, "cflare replay info " + replay.fileName());
            slot = nextGridSlot(slot);
        }
        if (replays.isEmpty()) holder.inventory.setItem(22, item(Material.BARRIER, "\u00A7cNo saved replays", List.of("\u00A77Replays are saved automatically on ban.")));
        footer(holder);
        player.openInventory(holder.inventory);
    }

    private void openPack(Player player) {
        String title = "\u00A7f\uE311\uE303\uE316\u00A7a\u00A7lPACK ENGINE";
        MenuHolder holder = create(Page.PACK, title);
        decorateCockpit(holder.inventory);
        boolean resource = EmbeddedPackServer.hasEmbeddedPackResource();
        boolean started = EmbeddedPackServer.isHttpServerStarted();
        button(holder, 20, resource ? Material.LIME_DYE : Material.RED_DYE,
                resource ? "\u00A7a\u00A7lEmbedded Pack: FOUND" : "\u00A7c\u00A7lEmbedded Pack: MISSING",
                List.of("\u00A77Asset: \u00A7fcflare-pack.zip", "\u00A77Maroon Royal icons & sounds"), null);
        String diagnostics = EmbeddedPackServer.diagnosticSummary();
        List<String> diagnosticLore = new ArrayList<>();
        diagnosticLore.add("\u00A77Port: \u00A7f" + EmbeddedPackServer.configuredPort());
        for (String part : diagnostics.split("\\|")) {
            diagnosticLore.add("\u00A77" + part.trim());
        }
        diagnosticLore.add("");
        diagnosticLore.add("\u00A76\u26A0 Mandatory mode kicks clients that decline/fail.");
        button(holder, 24, started ? Material.LIME_CONCRETE : Material.RED_CONCRETE,
                started ? "\u00A7a\u00A7lHTTP Server: ONLINE" : "\u00A7c\u00A7lHTTP Server: OFFLINE",
                diagnosticLore, null);
        footer(holder);
        player.openInventory(holder.inventory);
    }

    private MenuHolder create(Page page, String title) {
        MenuHolder holder = new MenuHolder(page);
        holder.inventory = Bukkit.createInventory(holder, 54, title);
        return holder;
    }

    private void decorateCockpit(Inventory inventory) {
        // Leave empty slots clean AIR so the full 176x222 Maroon Royal recessed wells show through (no white paper!).
        inventory.clear();
    }

    private void footer(MenuHolder holder) {
        button(holder, 49, Material.ARROW, "\u00A7f\u00A7l\u2190 Back to Cockpit", List.of("\u00A77Return to C-Flare Control Deck"), "cflare menu");
    }

    private void button(MenuHolder holder, int slot, Material material, String name, List<String> lore, String command) {
        holder.inventory.setItem(slot, item(material, name, lore));
        if (command != null) holder.commands.put(slot, command);
    }

    private void buttonModel(MenuHolder holder, int slot, Material material, String name, List<String> lore,
                             String command, String model) {
        holder.inventory.setItem(slot, item(material, name, lore, model));
        if (command != null) holder.commands.put(slot, command);
    }

    private ItemStack item(Material material, String name, List<String> lore) {
        return item(material, name, lore, modelFor(material));
    }

    private ItemStack item(Material material, String name, List<String> lore, String requestedModel) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            String model = requestedModel;
            if (model != null) {
                try {
                    meta.getClass().getMethod("setItemModel", NamespacedKey.class)
                            .invoke(meta, new NamespacedKey("cflare", model));
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // Older Spigot/Paper 1.21 builds retain the vanilla fallback icon.
                }
            }
            if (material == Material.PAPER && (name == null || name.isBlank() || " ".equals(name))) {
                try {
                    meta.getClass().getMethod("setHideTooltip", boolean.class).invoke(meta, true);
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // Tooltip hiding is optional on older APIs.
                }
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static String modelFor(Material material) {
        return switch (material) {
            case PAPER, BLACK_STAINED_GLASS_PANE, RED_STAINED_GLASS_PANE,
                    YELLOW_STAINED_GLASS_PANE, GRAY_STAINED_GLASS_PANE -> "ui_blank";
            case NETHER_STAR -> "ui_dashboard";
            case SHIELD -> "ui_shield";
            case PLAYER_HEAD -> "ui_players";
            case WRITABLE_BOOK, WRITTEN_BOOK -> "ui_replays";
            case EMERALD, REDSTONE, EMERALD_BLOCK, REDSTONE_BLOCK, LIME_DYE, RED_DYE,
                    LIME_CONCRETE, RED_CONCRETE -> "ui_pack";
            case COMPARATOR -> "ui_checks";
            case ANVIL -> "ui_animations";
            case BOOK, BELL -> "ui_logs";
            case CLOCK -> "ui_reload";
            case BARRIER -> "ui_close";
            case ARROW -> "ui_back";
            default -> null;
        };
    }

    private static int nextGridSlot(int slot) {
        int next = slot + 1;
        if (next % 9 == 8) next += 2;
        return next;
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
