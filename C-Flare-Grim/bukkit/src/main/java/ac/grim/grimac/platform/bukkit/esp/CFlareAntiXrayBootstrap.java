package ac.grim.grimac.platform.bukkit.esp;

import ac.grim.grimac.GrimAPI;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;

/**
 * Automatically enables Paper's native Netty Anti-XRay (engine-mode: 2) inside
 * {@code config/paper-world-defaults.yml} on first startup when {@code anti-xray.auto-configure: true}.
 * Zero chunk corruption, zero plugin-side chunk rewrite lag, and creates a one-time .cflare-bak backup.
 */
public final class CFlareAntiXrayBootstrap {
    private static final List<String> HIDDEN_BLOCKS = List.of(
            "copper_ore", "deepslate_copper_ore",
            "iron_ore", "deepslate_iron_ore",
            "gold_ore", "deepslate_gold_ore",
            "diamond_ore", "deepslate_diamond_ore",
            "emerald_ore", "deepslate_emerald_ore",
            "lapis_ore", "deepslate_lapis_ore",
            "redstone_ore", "deepslate_redstone_ore",
            "ancient_debris",
            "chest", "trapped_chest", "barrel", "spawner"
    );

    private CFlareAntiXrayBootstrap() {
    }

    public static void ensureEnabled(Plugin plugin) {
        try {
            boolean auto = GrimAPI.INSTANCE.getConfigManager().getConfig()
                    .getBooleanElse("anti-xray.auto-configure", true);
            if (!auto) return;
        } catch (Throwable ignored) {
            // Default to enabled if config isn't ready yet.
        }

        try {
            File paperFile = new File("config/paper-world-defaults.yml");
            if (!paperFile.exists() || !paperFile.isFile()) {
                plugin.getLogger().info("[C-Flare Anti-XRay] config/paper-world-defaults.yml not found (non-Paper server or first boot).");
                return;
            }
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(paperFile);
            if (yaml.getBoolean("anticheat.anti-xray.enabled", false)) {
                return; // Already enabled!
            }

            File backup = new File("config/paper-world-defaults.yml.cflare-bak");
            if (!backup.exists()) {
                Files.copy(paperFile.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }

            yaml.set("anticheat.anti-xray.enabled", true);
            yaml.set("anticheat.anti-xray.engine-mode", 2);
            yaml.set("anticheat.anti-xray.max-block-height", 64);
            yaml.set("anticheat.anti-xray.update-radius", 2);
            yaml.set("anticheat.anti-xray.lava-obscures", false);
            yaml.set("anticheat.anti-xray.use-permission", false);
            yaml.set("anticheat.anti-xray.hidden-blocks", HIDDEN_BLOCKS);
            yaml.save(paperFile);

            plugin.getLogger().info("[C-Flare Anti-XRay] Automatically enabled Paper native engine-mode: 2 in config/paper-world-defaults.yml (backup saved). Restart once to activate.");
        } catch (Throwable t) {
            plugin.getLogger().warning("[C-Flare Anti-XRay] Auto-configure skipped: " + t.getMessage());
        }
    }
}
