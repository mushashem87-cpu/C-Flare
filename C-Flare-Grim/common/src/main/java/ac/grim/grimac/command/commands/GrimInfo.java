package ac.grim.grimac.command.commands;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.manager.exempt.ExemptManager;
import ac.grim.grimac.manager.mute.MuteManager;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.description.Description;
import org.jetbrains.annotations.NotNull;

/**
 * {@code /cflare info}: one-screen status overview of the plugin (version, platform, TPS, tracked players,
 * exempt / muted counts, uptime).
 */
public class GrimInfo implements BuildableCommand {
    private static final TextColor MAROON = TextColor.color(0x800000);
    private static final TextColor LIGHT_MAROON = TextColor.color(0xA02030);
    private static final long STARTED_AT = System.currentTimeMillis();

    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(
                commandManager.commandBuilder("cflare", "cf", "cflareac")
                        .literal("info", Description.of("Plugin status overview"))
                        .permission("cflare.help")
                        .handler(this::handleInfo)
        );
    }

    private void handleInfo(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();

        String version = GrimAPI.INSTANCE.getExternalAPI().getGrimVersion();
        String platform = GrimAPI.INSTANCE.getPlatformServer().getPlatformImplementationString();
        double tps = GrimAPI.INSTANCE.getPlatformServer().getTPS();
        int tracked = GrimAPI.INSTANCE.getPlayerDataManager().getEntries().size();
        int exempt = ExemptManager.INSTANCE.listActive().size();
        int muted = MuteManager.INSTANCE.listActive().size();
        String uptime = MuteManager.formatDuration(System.currentTimeMillis() - STARTED_AT);

        Component line = Component.text("\u2501".repeat(24), MAROON);
        sender.sendMessage(line);
        sender.sendMessage(Component.text()
                .append(MessageUtil.miniMessage("%prefix%"))
                .append(Component.text(" Status", NamedTextColor.GRAY))
                .build());
        sender.sendMessage(line);
        row(sender, "Version", version);
        row(sender, "Platform", platform);
        row(sender, "TPS", String.format("%.2f", tps));
        row(sender, "Tracked players", String.valueOf(tracked));
        row(sender, "Exempt players", String.valueOf(exempt));
        row(sender, "Muted players", String.valueOf(muted));
        row(sender, "Uptime", uptime);
        sender.sendMessage(line);
    }

    private static void row(Sender sender, String label, String value) {
        sender.sendMessage(Component.text()
                .append(Component.text("  " + label + ": ", NamedTextColor.GRAY))
                .append(Component.text(value, LIGHT_MAROON))
                .build());
    }
}
