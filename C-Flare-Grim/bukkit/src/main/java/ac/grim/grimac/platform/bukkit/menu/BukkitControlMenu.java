package ac.grim.grimac.platform.bukkit.menu;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.manager.control.ControlMenuService;
import ac.grim.grimac.manager.replay.ReplayRecorder;
import ac.grim.grimac.manager.replay.ReplayLibrary;
import ac.grim.grimac.manager.resourcepack.EmbeddedPackServer;
import ac.grim.grimac.manager.resourcepack.PackIcons;
import ac.grim.grimac.platform.api.sender.Sender;
import io.github.retrooper.packetevents.adventure.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import ac.grim.grimac.platform.api.Platform;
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
import java.util.Map;

/** Paper inventory UI. Every actionable item routes to an existing permission-checked command. */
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
        // The current menu reads Bukkit player snapshots and opens inventories directly.
        // Keep the GUI on the standard Paper/Bukkit scheduler; Folia falls back to the safe chat console.
        if (GrimAPI.INSTANCE.getPlatform() == Platform.FOLIA) return false;
        if (!player.hasPermission("cflare.menu")) {
            player.sendMessage(Component.text("You do not have permission to open this menu.", NamedTextColor.RED));
            return true;
        }
        String requested = section == null ? "home" : section.toLowerCase(java.util.Locale.ROOT);
        if ((requested.equals("replays") || requested.equals("replay")) && !player.hasPermission("cflare.replay")) {
            player.sendMessage(Component.text("Missing permission: cflare.replay", NamedTextColor.RED));
            return true;
        }
        if (requested.equals("shield") && !player.hasPermission("cflare.shield")) {
            player.sendMessage(Component.text("Missing permission: cflare.shield", NamedTextColor.RED));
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
            player.sendMessage(Component.text("Missing permission: cflare.performance", NamedTextColor.RED));
            return;
        }
        if (command.startsWith("cflare replay") && !player.hasPermission("cflare.replay")) {
            player.sendMessage(Component.text("Missing permission: cflare.replay", NamedTextColor.RED));
            return;
        }
        if (command.startsWith("cflare shield") && !player.hasPermission("cflare.shield")) {
            player.sendMessage(Component.text("Missing permission: cflare.shield", NamedTextColor.RED));
            return;
        }
        if (command.equals("cflare reload") && !player.hasPermission("cflare.reload")) {
            player.sendMessage(Component.text("Missing permission: cflare.reload", NamedTextColor.RED));
            return;
        }
        player.closeInventory();
        player.performCommand(command);
    }

    private void openHome(Player player) {
        MenuHolder holder = create(player, Page.HOME, "§0" + PackIcons.WORDMARK + "  C-FLARE NEXUS");
        decorate(holder.inventory);
        button(holder, 10, Material.SHIELD, "§d" + PackIcons.THREATSHIELD + " Threat Shield", List.of("§7Forensic reports and player risk", "§eClick to browse player reports"), "cflare menu shield");
        button(holder, 12, Material.PLAYER_HEAD, "§bPlayer Directory", List.of("§7Online players on this server", "§eClick to browse players"), "cflare menu players");
        button(holder, 14, Material.WRITABLE_BOOK, "§6" + PackIcons.REPLAY + " Replay Vault", List.of("§7Saved ban replay snapshots", "§eClick to browse recordings"), "cflare menu replays");
        button(holder, 16, Material.NOTE_BLOCK, "§a" + PackIcons.OWNER + " Resource Pack", List.of("§7Embedded pack and HTTP status", "§eClick for delivery diagnostics"), "cflare menu pack");
        button(holder, 28, Material.COMPARATOR, "§bPerformance", List.of("§7Prediction timing metrics", "§eClick to view"), "cflare perf");
        button(holder, 30, Material.CLOCK, "§eReload Configuration", List.of("§7Reload C-Flare configuration", "§cRequires cflare.reload"), "cflare reload");
        button(holder, 32, Material.MAP, "§fVersion & Build", List.of("§7Current platform and build", "§eClick to view"), "cflare version");
        button(holder, 34, Material.BOOK, "§dHelp & Commands", List.of("§7Command reference", "§eClick to view"), "cflare help");
        player.openInventory(holder.inventory);
    }

    private void openPlayers(Player player) {
        MenuHolder holder = create(player, Page.PLAYERS, "§0C-FLARE / PLAYER INTELLIGENCE");
        decorate(holder.inventory);
        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        int slot = 10;
        for (Player target : online) {
            if (slot > 43) break;
            ItemStack item = item(Material.PLAYER_HEAD, "§b" + target.getName(), List.of(
                    "§7UUID: §f" + target.getUniqueId(),
                    "§7Ping: §f" + target.getPing() + " ms",
                    "§eClick to open Shield report"));
            holder.inventory.setItem(slot, item);
            holder.commands.put(slot, "cflare shield " + target.getName());
            slot = nextGridSlot(slot);
        }
        if (online.isEmpty()) holder.inventory.setItem(22, item(Material.BARRIER, "§cNo players online", List.of("§7There are no online players.")));
        footer(holder);
        player.openInventory(holder.inventory);
    }

    private void openReplays(Player player) {
        MenuHolder holder = create(player, Page.REPLAYS, "§0C-FLARE / REPLAY VAULT");
        decorate(holder.inventory);
        List<ReplayLibrary.ReplayFileInfo> replays = ReplayRecorder.listSavedReplays(28);
        int slot = 10;
        for (ReplayLibrary.ReplayFileInfo replay : replays) {
            if (slot > 43) break;
            ItemStack item = item(Material.WRITTEN_BOOK, "§6" + replay.fileName(), List.of(
                    "§7Size: §f" + formatBytes(replay.sizeBytes()),
                    "§7Modified: §f" + REPLAY_DATE.format(Instant.ofEpochMilli(replay.modifiedAtMs())),
                    "§eClick to inspect metadata"));
            holder.inventory.setItem(slot, item);
            holder.commands.put(slot, "cflare replay info " + replay.fileName());
            slot = nextGridSlot(slot);
        }
        if (replays.isEmpty()) holder.inventory.setItem(22, item(Material.BARRIER, "§cNo saved replays", List.of("§7Replay files appear after a ban snapshot is saved.")));
        footer(holder);
        player.openInventory(holder.inventory);
    }

    private void openPack(Player player) {
        MenuHolder holder = create(player, Page.PACK, "§0C-FLARE / RESOURCE PACK");
        decorate(holder.inventory);
        boolean resource = EmbeddedPackServer.hasEmbeddedPackResource();
        boolean started = EmbeddedPackServer.isHttpServerStarted();
        button(holder, 20, resource ? Material.LIME_DYE : Material.RED_DYE,
                resource ? "§aEmbedded pack: FOUND" : "§cEmbedded pack: MISSING",
                List.of("§7Resource: common/src/main/resources/cflare-pack.zip", "§7Bundled glyphs and alert sounds"), null);
        String diagnostics = EmbeddedPackServer.diagnosticSummary();
        List<String> diagnosticLore = new ArrayList<>();
        diagnosticLore.add("§7Port: §f" + EmbeddedPackServer.configuredPort());
        for (String part : diagnostics.split("\\|")) {
            diagnosticLore.add("§7" + part.trim());
        }
        diagnosticLore.add("§7HTTP starts automatically at boot (retries on join if needed).");
        diagnosticLore.add("§7Check firewall/NAT if remote clients cannot download.");
        button(holder, 24, started ? Material.LIME_CONCRETE : Material.YELLOW_CONCRETE,
                started ? "§aHTTP server: ONLINE" : "§eHTTP server: NOT STARTED",
                diagnosticLore, null);
        footer(holder);
        player.openInventory(holder.inventory);
    }

    private MenuHolder create(Player player, Page page, String title) {
        MenuHolder holder = new MenuHolder(page);
        holder.inventory = Bukkit.createInventory(holder, 54, title);
        return holder;
    }

    private void decorate(Inventory inventory) {
        ItemStack pane = item(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < 9; i++) {
            inventory.setItem(i, pane);
            inventory.setItem(45 + i, pane);
        }
        for (int row = 1; row < 5; row++) {
            inventory.setItem(row * 9, pane);
            inventory.setItem(row * 9 + 8, pane);
        }
    }

    private void footer(MenuHolder holder) {
        button(holder, 49, Material.ARROW, "§fBack to Nexus", List.of("§7Return to the main control center"), "cflare menu");
    }

    private void button(MenuHolder holder, int slot, Material material, String name, List<String> lore, String command) {
        holder.inventory.setItem(slot, item(material, name, lore));
        if (command != null) holder.commands.put(slot, command);
    }

    private ItemStack item(Material material, String name, List<String> lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(LegacyComponentSerializer.legacySection().deserialize(name));
            meta.lore(lore.stream().map(LegacyComponentSerializer.legacySection()::deserialize).toList());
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
        if (bytes < 1024L * 1024L) return String.format(java.util.Locale.ROOT, "%.1f KB", bytes / 1024.0);
        return String.format(java.util.Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
