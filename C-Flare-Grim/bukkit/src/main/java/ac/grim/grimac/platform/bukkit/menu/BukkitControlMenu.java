package ac.grim.grimac.platform.bukkit.menu;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.manager.control.ControlMenuService;
import ac.grim.grimac.manager.replay.ReplayLibrary;
import ac.grim.grimac.manager.replay.ReplayRecorder;
import ac.grim.grimac.manager.resourcepack.EmbeddedPackServer;
import ac.grim.grimac.manager.resourcepack.PackIcons;
import ac.grim.grimac.platform.api.Platform;
import ac.grim.grimac.platform.api.sender.Sender;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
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

/**
 * Modern dashboard-style Paper inventory UI using pure Bukkit String API (immune to Adventure relocation).
 */
public final class BukkitControlMenu implements ControlMenuService, Listener {
    private enum Page { HOME, PLAYERS, REPLAYS, PACK }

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
        switch (requested) {
            case "players", "shield" -> openPlayers(player);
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
        if (event.getClickedInventory() != top) return;

        int slot = event.getRawSlot();
        if (slot == 49 && holder.page != Page.HOME) {
            openHome(player);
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
        player.closeInventory();
        player.performCommand(command);
    }

    private void openHome(Player player) {
        String icon = EmbeddedPackServer.useIcons() ? PackIcons.WORDMARK + " " : "";
        MenuHolder holder = create(Page.HOME, "\u00A78\u2503 \u00A74\u00A7l" + icon + "C-FLARE NEXUS \u00A78\u2022 \u00A76Dashboard");
        decorateDashboard(holder.inventory);

        boolean packOnline = EmbeddedPackServer.isHttpServerStarted();
        int online = Bukkit.getOnlinePlayers().size();
        int replays = ReplayRecorder.listSavedReplays(50).size();

        // Hero status card
        button(holder, 4, Material.NETHER_STAR,
                "\u00A76\u00A7l\u2726 C-FLARE CONTROL CENTER \u00A76\u00A7l\u2726",
                List.of(
                        "\u00A78\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501",
                        "\u00A77Online Players: \u00A7f" + online,
                        "\u00A77Saved Replays: \u00A76" + replays,
                        "\u00A77Resource Pack: " + (packOnline ? "\u00A7a\u25CF ONLINE" : "\u00A7c\u25CF OFFLINE"),
                        "\u00A77Ban Animation: \u00A7a\u25CF 6 CINEMATIC SCENES",
                        "\u00A78\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501\u2501",
                        "\u00A7eClick modules below to navigate"
                ), null);

        // Primary row — Core Intelligence Modules
        button(holder, 19, Material.SHIELD,
                "\u00A7c\u00A7l\u26E8 Threat Shield",
                List.of("\u00A77Live player risk & confidence scores", "\u00A77Active mitigation status", "", "\u00A7e\u25B6 Click to open Shield"),
                "cflare menu shield");
        button(holder, 21, Material.PLAYER_HEAD,
                "\u00A7b\u00A7l\u25C9 Player Intelligence",
                List.of("\u00A77Inspect " + online + " online player(s)", "\u00A77Ping, UUID & forensic reports", "", "\u00A7e\u25B6 Click to browse players"),
                "cflare menu players");
        button(holder, 23, Material.WRITABLE_BOOK,
                "\u00A76\u00A7l\u25A3 Replay Vault",
                List.of("\u00A77" + replays + " ban evidence snapshot(s)", "\u00A77Read-only forensic metadata", "", "\u00A7e\u25B6 Click to open vault"),
                "cflare menu replays");
        button(holder, 25, packOnline ? Material.EMERALD_BLOCK : Material.REDSTONE_BLOCK,
                "\u00A7a\u00A7l\u26A1 Resource Pack Engine",
                List.of("\u00A77HTTP Server: " + (packOnline ? "\u00A7aONLINE" : "\u00A7cOFFLINE"),
                        "\u00A77Port: \u00A7f" + EmbeddedPackServer.configuredPort(),
                        "\u00A77Mandatory enforcement active", "", "\u00A7e\u25B6 Click for diagnostics"),
                "cflare menu pack");

        // Secondary row — System Operations
        button(holder, 29, Material.COMPARATOR,
                "\u00A7b\u00A7l\u2699 Performance",
                List.of("\u00A77Prediction engine timing metrics", "", "\u00A7e\u25B6 Run /cflare perf"),
                "cflare perf");
        button(holder, 31, Material.REDSTONE_TORCH,
                "\u00A76\u00A7l\u2692 Self-Test Suite",
                List.of("\u00A77Run offline regression checks", "\u00A77Checks pack, math & shield classes", "", "\u00A7e\u25B6 Run /cflare test run"),
                "cflare test run");
        button(holder, 33, Material.CLOCK,
                "\u00A7e\u00A7l\u21BB Reload Config",
                List.of("\u00A77Hot-reload C-Flare configuration", "\u00A7cRequires cflare.reload", "", "\u00A7e\u25B6 Run /cflare reload"),
                "cflare reload");
        button(holder, 35, Material.BOOK,
                "\u00A7d\u00A7l\u2753 Commands & Help",
                List.of("\u00A77View all commands & version", "", "\u00A7e\u25B6 Run /cflare help"),
                "cflare help");

        button(holder, 49, Material.BARRIER, "\u00A7c\u2716 Close Dashboard", List.of("\u00A77Exit C-Flare Nexus"), null);
        player.openInventory(holder.inventory);
    }

    private void openPlayers(Player player) {
        MenuHolder holder = create(Page.PLAYERS, "\u00A78\u2503 \u00A7b\u00A7lPLAYERS \u00A78\u2022 \u00A77Shield Reports");
        decorateDashboard(holder.inventory);
        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        int slot = 10;
        for (Player target : online) {
            if (slot > 43) break;
            holder.inventory.setItem(slot, item(Material.PLAYER_HEAD, "\u00A7b\u00A7l" + target.getName(), List.of(
                    "\u00A77UUID: \u00A7f" + target.getUniqueId(),
                    "\u00A77Ping: \u00A7a" + target.getPing() + " ms",
                    "",
                    "\u00A7e\u25B6 Click to open Shield report")));
            holder.commands.put(slot, "cflare shield " + target.getName());
            slot = nextGridSlot(slot);
        }
        if (online.isEmpty()) holder.inventory.setItem(22, item(Material.BARRIER, "\u00A7cNo players online", List.of("\u00A77There are no online players.")));
        footer(holder);
        player.openInventory(holder.inventory);
    }

    private void openReplays(Player player) {
        MenuHolder holder = create(Page.REPLAYS, "\u00A78\u2503 \u00A76\u00A7lREPLAY VAULT \u00A78\u2022 \u00A77Evidence");
        decorateDashboard(holder.inventory);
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
        MenuHolder holder = create(Page.PACK, "\u00A78\u2503 \u00A7a\u00A7lRESOURCE PACK \u00A78\u2022 \u00A77Diagnostics");
        decorateDashboard(holder.inventory);
        boolean resource = EmbeddedPackServer.hasEmbeddedPackResource();
        boolean started = EmbeddedPackServer.isHttpServerStarted();
        button(holder, 20, resource ? Material.LIME_DYE : Material.RED_DYE,
                resource ? "\u00A7a\u00A7lEmbedded Pack: FOUND" : "\u00A7c\u00A7lEmbedded Pack: MISSING",
                List.of("\u00A77Asset: \u00A7fcflare-pack.zip", "\u00A77Includes Maroon Royal icons & sounds"), null);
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

    private void decorateDashboard(Inventory inventory) {
        ItemStack dark = item(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        ItemStack accent = item(Material.RED_STAINED_GLASS_PANE, " ", List.of());
        ItemStack filler = item(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < 54; i++) inventory.setItem(i, filler);
        for (int i = 0; i < 9; i++) {
            inventory.setItem(i, (i % 2 == 0) ? accent : dark);
            inventory.setItem(45 + i, (i % 2 == 0) ? accent : dark);
        }
        for (int row = 1; row < 5; row++) {
            inventory.setItem(row * 9, dark);
            inventory.setItem(row * 9 + 8, dark);
        }
    }

    private void footer(MenuHolder holder) {
        button(holder, 49, Material.ARROW, "\u00A7f\u00A7l\u2190 Back to Dashboard", List.of("\u00A77Return to C-Flare Nexus"), "cflare menu");
    }

    private void button(MenuHolder holder, int slot, Material material, String name, List<String> lore, String command) {
        holder.inventory.setItem(slot, item(material, name, lore));
        if (command != null) holder.commands.put(slot, command);
    }

    private ItemStack item(Material material, String name, List<String> lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            stack.setItemMeta(meta);
        }
        return stack;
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
