package ac.grim.grimac.platform.bukkit.initables;

import ac.grim.grimac.manager.init.start.StartableInitable;
import ac.grim.grimac.manager.mute.MuteManager;
import ac.grim.grimac.platform.bukkit.GrimACBukkitLoaderPlugin;
import ac.grim.grimac.utils.anticheat.LogUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

import java.util.Locale;
import java.util.Set;

/**
 * Enforces the C-Flare built-in mute on Bukkit/Paper/Folia.
 * It cancels the chat EVENT (not the packet), so the signed-chat chain of 1.19+ clients stays valid.
 */
public class BukkitMuteListener implements StartableInitable, Listener {
    /** Commands that would let a muted player talk anyway. */
    private static final Set<String> BLOCKED_COMMANDS = Set.of(
            "msg", "tell", "w", "whisper", "r", "reply", "me", "say", "pm", "m", "t",
            "minecraft:msg", "minecraft:tell", "minecraft:w", "minecraft:me", "minecraft:say",
            "essentials:msg", "essentials:tell", "essentials:w", "essentials:r", "essentials:reply",
            "essentials:me", "essentials:pm", "essentials:m", "essentials:t");

    @Override
    public void start() {
        Bukkit.getPluginManager().registerEvents(this, GrimACBukkitLoaderPlugin.LOADER);
        registerPaperChat();
    }

    /** Paper's modern chat event is registered separately so Spigot servers never load that class. */
    private void registerPaperChat() {
        try {
            Class.forName("io.papermc.paper.event.player.AsyncChatEvent");
            Bukkit.getPluginManager().registerEvents(new PaperChatListener(), GrimACBukkitLoaderPlugin.LOADER);
        } catch (ClassNotFoundException ignored) {
            // Spigot: the legacy AsyncPlayerChatEvent handler below is enough
        } catch (Throwable t) {
            LogUtil.warn("C-Flare mute: could not register Paper chat listener", t);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent event) {
        if (denyIfMuted(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        String message = event.getMessage();
        if (message.length() < 2) return;
        String label = message.substring(1).split(" ", 2)[0].toLowerCase(Locale.ROOT);
        if (!BLOCKED_COMMANDS.contains(label)) return;
        if (denyIfMuted(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    /** @return true if the player is muted (and has been told so). */
    static boolean denyIfMuted(Player player) {
        MuteManager.Entry entry = MuteManager.INSTANCE.getActive(player.getUniqueId());
        if (entry == null) return false;
        player.sendMessage(ChatColor.translateAlternateColorCodes('&', MuteManager.muteNotice(entry)));
        return true;
    }

    private static final class PaperChatListener implements Listener {
        @EventHandler(priority = EventPriority.LOWEST)
        public void onPaperChat(io.papermc.paper.event.player.AsyncChatEvent event) {
            if (denyIfMuted(event.getPlayer())) {
                event.setCancelled(true);
            }
        }
    }
}
