package ac.grim.grimac.platform.bukkit.initables;

import ac.grim.grimac.manager.ban.BanManager;
import ac.grim.grimac.manager.ban.BanScreen;
import ac.grim.grimac.manager.init.start.StartableInitable;
import ac.grim.grimac.platform.bukkit.GrimACBukkitLoaderPlugin;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;

/** Keeps C-Flare built-in bans out of the server on Bukkit/Paper/Folia and shows them the C-Flare ban screen. */
public class BukkitBanListener implements StartableInitable, Listener {
    @Override
    public void start() {
        Bukkit.getPluginManager().registerEvents(this, GrimACBukkitLoaderPlugin.LOADER);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        BanManager.Entry entry = BanManager.INSTANCE.getActive(event.getUniqueId());
        if (entry == null) return;
        event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, BanScreen.banned(entry));
    }
}
